package com.example.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

class VideoFileStorage(private val context: Context) {

    fun getVideosDir(): File {
        val dir = File(context.filesDir, "videos")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getAudioCacheDir(): File {
        val dir = File(context.cacheDir, "audio")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getWorkDir(jobId: String): File {
        val dir = File(context.cacheDir, "work/$jobId")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun resolveVideoFile(fileName: String): File? {
        if (fileName.isBlank()) return null
        val file = File(getVideosDir(), fileName)
        return if (file.exists() && file.length() > 0L) file else null
    }

    fun deleteLocalVideo(fileName: String) {
        if (fileName.isBlank()) return
        val file = File(getVideosDir(), fileName)
        if (file.exists()) {
            file.delete()
        }
        val gifFile = File(getGifsDir(), gifNameForMp4(fileName))
        if (gifFile.exists()) {
            gifFile.delete()
        }
    }

    fun getGifsDir(): File {
        val dir = File(context.filesDir, "gifs")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun gifNameForMp4(mp4FileName: String): String {
        val base = mp4FileName.substringBeforeLast('.').ifBlank { "kisah" }
        return "$base.gif"
    }

    fun gifFileForMp4(mp4FileName: String): File =
        File(getGifsDir(), gifNameForMp4(mp4FileName))

    fun resolveGifForMp4(mp4FileName: String): File? {
        if (mp4FileName.isBlank()) return null
        val f = gifFileForMp4(mp4FileName)
        return if (f.exists() && f.length() > 64L) f else null
    }

    suspend fun exportGifToDeviceGallery(mp4FileName: String, title: String): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val sourceGif = resolveGifForMp4(mp4FileName)
                    ?: return@withContext Result.failure(IllegalStateException("File GIF animasi tidak ditemukan."))

                val cleanName = title.lowercase()
                    .replace(Regex("[^a-z0-9]+"), "_")
                    .trim('_')
                    .take(36)
                    .ifBlank { "kisah_gif" }
                val displayName = "${cleanName}_${System.currentTimeMillis() % 10000}.gif"

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/gif")
                        put(
                            MediaStore.Images.Media.RELATIVE_PATH,
                            "${Environment.DIRECTORY_PICTURES}/KisahLayar"
                        )
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return@withContext Result.failure(IllegalStateException("Gagal membuat entri GIF di MediaStore."))

                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(sourceGif).use { input ->
                            input.copyTo(out)
                        }
                    } ?: return@withContext Result.failure(IllegalStateException("Gagal membuka stream tujuan GIF."))

                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    Result.success("GIF tersimpan di Pictures/KisahLayar/$displayName")
                } else {
                    val outDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: getGifsDir()
                    if (!outDir.exists()) outDir.mkdirs()
                    val dest = File(outDir, displayName)
                    sourceGif.copyTo(dest, overwrite = true)
                    Result.success("GIF tersimpan di ${dest.absolutePath}")
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun buildGifShareIntent(mp4FileName: String, title: String): Intent? {
        val file = resolveGifForMp4(mp4FileName) ?: return null
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "image/gif"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "$title (GIF)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    suspend fun exportToDeviceGallery(localFileName: String, title: String): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val sourceFile = resolveVideoFile(localFileName)
                    ?: return@withContext Result.failure(IllegalStateException("File MP4 lokal tidak ditemukan."))

                val cleanName = title.lowercase()
                    .replace(Regex("[^a-z0-9]+"), "_")
                    .trim('_')
                    .take(36)
                    .ifBlank { "kisah_sejarah" }
                val displayName = "${cleanName}_${System.currentTimeMillis() % 10000}.mp4"

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        put(
                            MediaStore.Video.Media.RELATIVE_PATH,
                            "${Environment.DIRECTORY_MOVIES}/KisahLayar"
                        )
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return@withContext Result.failure(IllegalStateException("Gagal membuat entri MediaStore."))

                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(sourceFile).use { input ->
                            input.copyTo(out)
                        }
                    } ?: return@withContext Result.failure(IllegalStateException("Gagal membuka stream tujuan."))

                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    Result.success("Tersimpan di Movies/KisahLayar/$displayName")
                } else {
                    val outDir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                        ?: getVideosDir()
                    if (!outDir.exists()) outDir.mkdirs()
                    val dest = File(outDir, displayName)
                    sourceFile.copyTo(dest, overwrite = true)
                    Result.success("Tersimpan di ${dest.absolutePath}")
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun getImportedMediaDir(): File {
        val dir = File(context.cacheDir, "imported_media")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getCustomVoicesDir(): File {
        val dir = File(context.filesDir, "custom_voices")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    data class StagedCustomVoiceFile(
        val id: String,
        val label: String,
        val rawTempFile: File,
        val normalizedWavFile: File,
    )

    data class BundledVoiceAssetSpec(
        val assetFileName: String,
        val stableId: String,
        val label: String,
        val preferMaleDefault: Boolean,
    )

    val bundledVoiceSpecs: List<BundledVoiceAssetSpec> = listOf(
        BundledVoiceAssetSpec("suaraku_utama.mp3", "bundled_suaraku_utama", "Suara Kang Bas (Utama)", true),
        BundledVoiceAssetSpec("suaramu_hangat.mp3", "bundled_suaramu_hangat", "Suara Kang Bas (Hangat)", true),
        BundledVoiceAssetSpec("suarami_mantap.mp3", "bundled_suarami_mantap", "Suara Kang Bas (Mantap)", true),
        BundledVoiceAssetSpec("susrasu_wibawa.mp3", "bundled_susrasu_wibawa", "Suara Kang Bas (Wibawa)", true),
        BundledVoiceAssetSpec("suara_sambutan.mp3", "bundled_suara_sambutan", "Suara Sambutan Kang Bas", false),
        BundledVoiceAssetSpec("perawi_griyo.mp3", "bundled_perawi_griyo", "Perawi Griyo Kang Bas", false),
        BundledVoiceAssetSpec("salma_1.mp3", "bundled_salma_1", "Salma 1 (Ramah)", false),
        BundledVoiceAssetSpec("salma_2.mp3", "bundled_salma_2", "Salma 2 (Ceria)", false),
        BundledVoiceAssetSpec("salma_3.mp3", "bundled_salma_3", "Salma 3 (Lembut)", false),
        BundledVoiceAssetSpec("suaraku_studio_1.wav", "bundled_suaraku_studio_1", "Suaraku Studio 1", true),
        BundledVoiceAssetSpec("suaraku_studio_2.wav", "bundled_suaraku_studio_2", "Suaraku Studio 2", true),
        BundledVoiceAssetSpec("suaraku_studio_3.wav", "bundled_suaraku_studio_3", "Suaraku Studio 3", true),
    )

    suspend fun stageBundledVoiceAssets(existingIds: Set<String>): List<StagedCustomVoiceFile> =
        withContext(Dispatchers.IO) {
            val staged = mutableListOf<StagedCustomVoiceFile>()
            bundledVoiceSpecs.forEach { spec ->
                val targetWav = File(getCustomVoicesDir(), "${spec.stableId}.wav")
                if (spec.stableId in existingIds && targetWav.exists() && targetWav.length() > 44L) {
                    return@forEach
                }
                runCatching {
                    val ext = spec.assetFileName.substringAfterLast('.', "tmp")
                    val rawTemp = File(getAudioCacheDir(), "${spec.stableId}_asset.$ext")
                    context.assets.open("bundled_voices/${spec.assetFileName}").use { input ->
                        rawTemp.outputStream().use { out ->
                            input.copyTo(out)
                        }
                    }
                    if (rawTemp.exists() && rawTemp.length() > 0L) {
                        staged.add(
                            StagedCustomVoiceFile(
                                id = spec.stableId,
                                label = spec.label,
                                rawTempFile = rawTemp,
                                normalizedWavFile = targetWav,
                            )
                        )
                    } else {
                        rawTemp.delete()
                    }
                }
            }
            staged
        }

    suspend fun stageCustomVoiceUris(uris: List<Uri>): List<StagedCustomVoiceFile> =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val staged = mutableListOf<StagedCustomVoiceFile>()
            uris.take(20).forEachIndexed { idx, uri ->
                runCatching {
                    val displayName = queryUriDisplayName(uri)
                        ?.substringBeforeLast('.')
                        ?.trim()
                        ?.take(28)
                        ?.ifBlank { null }
                        ?: "Suara Kiriman ${idx + 1}"
                    val id = "cvoice_${System.currentTimeMillis()}_$idx"
                    val rawTemp = File(getAudioCacheDir(), "${id}_raw.tmp")
                    val normalizedWav = File(getCustomVoicesDir(), "$id.wav")
                    resolver.openInputStream(uri)?.use { input ->
                        rawTemp.outputStream().use { out ->
                            input.copyTo(out)
                        }
                    }
                    if (rawTemp.exists() && rawTemp.length() > 0L) {
                        staged.add(
                            StagedCustomVoiceFile(
                                id = id,
                                label = displayName,
                                rawTempFile = rawTemp,
                                normalizedWavFile = normalizedWav,
                            )
                        )
                    } else {
                        rawTemp.delete()
                    }
                }
            }
            staged
        }

    fun deleteCustomVoiceFile(path: String) {
        if (path.isBlank()) return
        runCatching { File(path).delete() }
    }

    private fun queryUriDisplayName(uri: Uri): String? {
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    suspend fun importMediaUris(uris: List<Uri>): List<com.example.model.ImportedSceneMedia> =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val imported = mutableListOf<com.example.model.ImportedSceneMedia>()
            uris.take(25).forEachIndexed { idx, uri ->
                runCatching {
                    val mime = resolver.getType(uri).orEmpty().lowercase()
                    val isVideo = mime.startsWith("video/") ||
                        uri.toString().lowercase().let { it.endsWith(".mp4") || it.endsWith(".mov") || it.endsWith(".webm") }
                    val ext = if (isVideo) "mp4" else "jpg"
                    val id = "imp_${System.currentTimeMillis()}_$idx"
                    val outFile = File(getImportedMediaDir(), "$id.$ext")
                    resolver.openInputStream(uri)?.use { input ->
                        outFile.outputStream().use { out ->
                            input.copyTo(out)
                        }
                    }
                    if (outFile.exists() && outFile.length() > 0L) {
                        imported.add(
                            com.example.model.ImportedSceneMedia(
                                id = id,
                                localPath = outFile.absolutePath,
                                isVideo = isVideo,
                                displayName = if (isVideo) "Klip Video ${idx + 1}" else "Gambar ${idx + 1}",
                            )
                        )
                    }
                }
            }
            imported
        }

    fun buildShareIntent(localFileName: String, title: String): Intent? {
        val file = resolveVideoFile(localFileName) ?: return null
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun getPaymentProofCacheDir(): File {
        val dir = File(context.cacheDir, "payment_proof")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun stagePaymentProofImage(uri: Uri): File? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = getPaymentProofCacheDir()
            dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }
                ?.forEach { it.delete() }
            val outFile = File(dir, "bukti_bayar_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                val rawBitmap = android.graphics.BitmapFactory.decodeStream(input)
                if (rawBitmap != null) {
                    val maxDim = 1080
                    val scale = minOf(1f, maxDim.toFloat() / maxOf(rawBitmap.width, rawBitmap.height).coerceAtLeast(1))
                    val targetW = (rawBitmap.width * scale).toInt().coerceAtLeast(1)
                    val targetH = (rawBitmap.height * scale).toInt().coerceAtLeast(1)
                    val scaled = if (scale < 0.99f) {
                        android.graphics.Bitmap.createScaledBitmap(rawBitmap, targetW, targetH, true)
                    } else {
                        rawBitmap
                    }
                    outFile.outputStream().use { out ->
                        scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
                    }
                    if (scaled !== rawBitmap) scaled.recycle()
                    rawBitmap.recycle()
                } else {
                    context.contentResolver.openInputStream(uri)?.use { copyIn ->
                        outFile.outputStream().use { copyOut -> copyIn.copyTo(copyOut) }
                    }
                }
            }
            if (outFile.exists() && outFile.length() > 0L) outFile else null
        }.getOrNull()
    }

    suspend fun encodeQrisImageToBase64(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = context.contentResolver.openInputStream(uri)?.use { input ->
                android.graphics.BitmapFactory.decodeStream(input)
            } ?: return@runCatching null
            val maxDim = 540
            val scale = minOf(1f, maxDim.toFloat() / maxOf(bitmap.width, bitmap.height).coerceAtLeast(1))
            val targetW = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
            val scaled = if (scale < 0.99f) {
                android.graphics.Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
            } else {
                bitmap
            }
            val baos = java.io.ByteArrayOutputStream()
            var quality = 86
            do {
                baos.reset()
                scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, baos)
                quality -= 12
            } while (baos.size() > 260_000 && quality >= 35)
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
            if (baos.size() == 0 || baos.size() > 320_000) return@runCatching null
            android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP)
        }.getOrNull()
    }
}
