package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Routes payment confirmation messages and optional proof screenshots directly to the
 * designated WhatsApp destination without surfacing any destination phone number in UI strings.
 */
object WhatsAppProofRouter {
    // Converted internally from local 085266709411; never displayed in any UI label/toast/dialog.
    private const val DESTINATION_E164_DIGITS = "6285266709411"

    fun buildProofMessageText(
        userEmail: String,
        userName: String,
        downloadTargetLabel: String,
        proofNote: String,
    ): String = buildString {
        appendLine("Halo Admin KisahLayar, berikut bukti pembayaran aktivasi Pro:")
        if (userName.isNotBlank()) appendLine("Nama: ${userName.trim()}")
        if (userEmail.isNotBlank()) appendLine("Email Akun: ${userEmail.trim()}")
        if (downloadTargetLabel.isNotBlank()) appendLine("File: ${downloadTargetLabel.trim()}")
        if (proofNote.isNotBlank()) appendLine("Catatan / Nominal: ${proofNote.trim()}")
        append("Mohon aktifkan status Pro akun saya. Terima kasih.")
    }

    fun buildWhatsAppLaunchIntents(
        context: Context,
        message: String,
        stagedProofImage: File? = null,
    ): List<Intent> {
        val intents = mutableListOf<Intent>()
        val waJid = "$DESTINATION_E164_DIGITS@s.whatsapp.net"

        if (stagedProofImage != null && stagedProofImage.exists()) {
            val contentUri = runCatching {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    stagedProofImage,
                )
            }.getOrNull()

            if (contentUri != null) {
                listOf("com.whatsapp", "com.whatsapp.w4b").forEach { pkg ->
                    intents.add(
                        Intent(Intent.ACTION_SEND).apply {
                            type = "image/*"
                            putExtra(Intent.EXTRA_STREAM, contentUri)
                            putExtra(Intent.EXTRA_TEXT, message)
                            putExtra("jid", waJid)
                            setPackage(pkg)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    )
                }
                intents.add(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "image/*"
                        putExtra(Intent.EXTRA_STREAM, contentUri)
                        putExtra(Intent.EXTRA_TEXT, message)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                )
            }
        }

        val waWebUri = Uri.parse("https://wa.me/$DESTINATION_E164_DIGITS?text=${Uri.encode(message)}")
        listOf("com.whatsapp", "com.whatsapp.w4b").forEach { pkg ->
            intents.add(
                Intent(Intent.ACTION_VIEW, waWebUri).apply {
                    setPackage(pkg)
                }
            )
        }
        intents.add(Intent(Intent.ACTION_VIEW, waWebUri))
        return intents
    }
}
