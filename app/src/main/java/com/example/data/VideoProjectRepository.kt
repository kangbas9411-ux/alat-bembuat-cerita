package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.AdminConfig
import com.example.model.AppStudioConfig
import com.example.model.MemberAccessRecord
import com.example.model.UserPreferences
import com.example.model.VideoProject
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class VideoProjectRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Pengguna harus masuk dengan Google terlebih dahulu.")
        if (expectedUserId != null) {
            check(uid == expectedUserId) { "Sesi akun berubah; menolak akses lintas pengguna." }
        }
        return uid
    }

    private fun requireSuperAdminEmail(): String {
        val email = AdminConfig.normalizeEmail(auth.currentUser?.email)
        check(AdminConfig.isSuperAdminEmail(email)) {
            "Akses ditolak: hanya admin khusus yang diizinkan."
        }
        return email
    }

    fun observeVideos(userId: String): Flow<List<VideoProject>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/videos"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("videos")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VideoProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createVideoProject(userId: String, project: VideoProject): Result<String> {
        var docPath = "users/$userId/videos"
        return try {
            val uid = requireUserId(userId)
            val docRef = if (project.id.isNotBlank() && project.id.matches(Regex("^[a-zA-Z0-9_\\-]+$"))) {
                db.collection("users").document(uid).collection("videos").document(project.id)
            } else {
                db.collection("users").document(uid).collection("videos").document()
            }
            docPath = docRef.path
            docRef.set(project.toCreatePayload(uid)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateVideoProject(userId: String, videoId: String, project: VideoProject): Result<Unit> {
        val docPath = "users/$userId/videos/$videoId"
        return try {
            val uid = requireUserId(userId)
            require(videoId.isNotBlank()) { "ID video tidak boleh kosong saat memperbarui." }
            val docRef = db.collection("users").document(uid).collection("videos").document(videoId)
            docRef.update(project.toUpdatePayload()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteVideoProject(userId: String, videoId: String): Result<Unit> {
        val docPath = "users/$userId/videos/$videoId"
        return try {
            val uid = requireUserId(userId)
            require(videoId.isNotBlank()) { "ID video tidak boleh kosong saat menghapus." }
            db.collection("users").document(uid).collection("videos").document(videoId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observePreferences(userId: String): Flow<UserPreferences?> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/settings/preferences"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("settings")
                .document("preferences")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserPreferences::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun savePreferences(userId: String, prefs: UserPreferences): Result<Unit> {
        val docPath = "users/$userId/settings/preferences"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
                .collection("settings").document("preferences")
            val exists = docRef.get().await().exists()
            if (exists) {
                docRef.update(prefs.toUpdatePayload()).await()
            } else {
                docRef.set(prefs.toCreatePayload(uid)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeAppConfig(): Flow<AppStudioConfig> = flow {
        requireUserId()
        val path = "app_config/studio"
        emitAll(
            db.collection("app_config")
                .document("studio")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            AppStudioConfig::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: AppStudioConfig()
                    } else {
                        AppStudioConfig()
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser != null) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    emit(AppStudioConfig())
                }
        )
    }

    suspend fun saveAppConfig(config: AppStudioConfig): Result<Unit> {
        val docPath = "app_config/studio"
        return try {
            val adminEmail = requireSuperAdminEmail()
            val docRef = db.collection("app_config").document("studio")
            val exists = docRef.get().await().exists()
            if (exists) {
                docRef.update(config.toUpdatePayload(adminEmail)).await()
            } else {
                docRef.set(config.toCreatePayload(adminEmail)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun resetAppConfig(): Result<Unit> {
        val docPath = "app_config/studio"
        return try {
            requireSuperAdminEmail()
            db.collection("app_config").document("studio").delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun ensureCurrentMemberRegistered(
        userId: String,
        email: String,
        displayName: String,
    ) {
        val normEmail = AdminConfig.normalizeEmail(email)
        if (normEmail.isBlank()) return
        val docPath = "members/$userId"
        try {
            val uid = requireUserId(userId)
            val docRef = db.collection("members").document(uid)
            val snap = docRef.get().await()
            val safeName = displayName.trim().ifBlank { normEmail.substringBefore('@') }
            if (!snap.exists()) {
                val isAdmin = AdminConfig.isSuperAdminEmail(normEmail)
                val record = MemberAccessRecord(
                    userId = uid,
                    email = normEmail,
                    displayName = safeName,
                    proActive = isAdmin,
                    accountEnabled = true,
                    note = if (isAdmin) "Super Admin" else "",
                )
                val payload = if (isAdmin) {
                    record.toAdminCreatePayload()
                } else {
                    record.toSelfCreatePayload(uid, normEmail, safeName)
                }
                docRef.set(payload).await()
            } else {
                val existingName = snap.getString("displayName").orEmpty()
                if (safeName.isNotBlank() && existingName != safeName) {
                    docRef.update(MemberAccessRecord().toSelfUpdatePayload(safeName)).await()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
        }
    }

    fun observeCurrentMemberRecords(userId: String, email: String): Flow<List<MemberAccessRecord>> = flow {
        val uid = requireUserId(userId)
        val normEmail = AdminConfig.normalizeEmail(email)
        if (normEmail.isBlank()) {
            val path = "members/$uid"
            emitAll(
                db.collection("members").document(uid).snapshots()
                    .map { snap ->
                        listOfNotNull(
                            if (snap.exists()) {
                                snap.toObject(
                                    MemberAccessRecord::class.java,
                                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                                )
                            } else {
                                null
                            }
                        )
                    }
                    .catch { emit(emptyList()) }
            )
            return@flow
        }

        val path = "members"
        emitAll(
            db.collection("members")
                .whereEqualTo("email", normEmail)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MemberAccessRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    emit(emptyList())
                }
        )
    }

    fun observeAllMembersForAdmin(): Flow<List<MemberAccessRecord>> = flow {
        requireUserId()
        requireSuperAdminEmail()
        val path = "members"
        emitAll(
            db.collection("members")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MemberAccessRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    emit(emptyList())
                }
        )
    }

    suspend fun adminUpsertMember(record: MemberAccessRecord): Result<Unit> {
        val normEmail = AdminConfig.normalizeEmail(record.email)
        val docId = record.id.takeIf { it.isNotBlank() && it.matches(Regex("^[a-zA-Z0-9_\\-]+$")) }
            ?: AdminConfig.inviteDocIdForEmail(normEmail)
        val docPath = "members/$docId"
        return try {
            requireSuperAdminEmail()
            require(normEmail.contains("@")) { "Email anggota tidak valid." }
            val docRef = db.collection("members").document(docId)
            val exists = docRef.get().await().exists()
            val cleaned = record.copy(id = docId, email = normEmail)
            if (exists) {
                docRef.update(cleaned.toAdminUpdatePayload()).await()
            } else {
                docRef.set(cleaned.toAdminCreatePayload()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun adminDeleteMember(memberId: String): Result<Unit> {
        val docPath = "members/$memberId"
        return try {
            requireSuperAdminEmail()
            require(memberId.isNotBlank()) { "ID anggota kosong." }
            db.collection("members").document(memberId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
