package com.example.ui.components

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AdminConfig
import com.example.model.AppStudioConfig
import com.example.model.MemberAccessRecord
import com.example.model.VideoProject
import com.example.model.VideoTemplate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminSettingsSection(
    adminEmail: String,
    appConfig: AppStudioConfig,
    members: List<MemberAccessRecord>,
    projects: List<VideoProject>,
    onSaveAppConfig: (AppStudioConfig) -> Unit,
    onUploadQrisImage: (Uri) -> Unit,
    onClearQrisImage: () -> Unit,
    onPreviewQrisPopup: () -> Unit,
    onAddOrUpdateMember: (email: String, displayName: String, proActive: Boolean, accountEnabled: Boolean, note: String) -> Unit,
    onToggleMemberPro: (MemberAccessRecord) -> Unit,
    onToggleMemberEnabled: (MemberAccessRecord) -> Unit,
    onDeleteMember: (MemberAccessRecord) -> Unit,
    onDeleteVideoProject: (VideoProject) -> Unit,
    onResetAppConfig: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var proGateEnabled by remember { mutableStateOf(appConfig.proGateEnabled) }
    var appTitle by remember { mutableStateOf(appConfig.appTitle) }
    var appSubtitle by remember { mutableStateOf(appConfig.appSubtitle) }
    var announcementText by remember { mutableStateOf(appConfig.announcementText) }
    var proBannerTitle by remember { mutableStateOf(appConfig.proBannerTitle) }
    var proPriceLabel by remember { mutableStateOf(appConfig.proPriceLabel) }
    var proBenefitsText by remember { mutableStateOf(appConfig.proBenefitsText) }
    var qrisTitle by remember { mutableStateOf(appConfig.qrisTitle) }
    val editablePrompts = remember { mutableStateListOf<String>() }
    val disabledTemplates = remember { mutableStateListOf<String>() }
    val disabledQuickTools = remember { mutableStateListOf<String>() }
    var newPromptText by remember { mutableStateOf("") }

    // Member form state
    var memberEmailInput by remember { mutableStateOf("") }
    var memberNameInput by remember { mutableStateOf("") }
    var memberNoteInput by remember { mutableStateOf("") }
    var memberProInput by remember { mutableStateOf(true) }
    var memberEnabledInput by remember { mutableStateOf(true) }

    LaunchedEffect(appConfig) {
        proGateEnabled = appConfig.proGateEnabled
        appTitle = appConfig.appTitle
        appSubtitle = appConfig.appSubtitle
        announcementText = appConfig.announcementText
        proBannerTitle = appConfig.proBannerTitle
        proPriceLabel = appConfig.proPriceLabel
        proBenefitsText = appConfig.proBenefitsText
        qrisTitle = appConfig.qrisTitle
        editablePrompts.clear()
        editablePrompts.addAll(appConfig.promptSuggestions)
        disabledTemplates.clear()
        disabledTemplates.addAll(appConfig.disabledTemplateIds)
        disabledQuickTools.clear()
        disabledQuickTools.addAll(appConfig.disabledQuickTools)
    }

    val qrisPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) onUploadQrisImage(uri)
        }
    )

    val qrisBitmap = remember(appConfig.qrisImageBase64) {
        if (appConfig.qrisImageBase64.isBlank()) null
        else runCatching {
            val bytes = Base64.decode(appConfig.qrisImageBase64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
        ),
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .testTag("admin_settings_section"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.AdminPanelSettings,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Pengaturan Khusus Admin",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Akses penuh untuk $adminEmail — bebas kunci Pro & bisa mengedit/menghapus konten aplikasi serta ON/OFF anggota.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 1. Mode Pro & Pratinjau QRIS
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mode Pro (Popup QRIS saat Unduh)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Jika aktif, pengguna selain 2 email admin & anggota Pro harus scan QRIS & kirim bukti bayar sebelum mengunduh hasil.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = proGateEnabled,
                            onCheckedChange = {
                                proGateEnabled = it
                                onSaveAppConfig(appConfig.copy(proGateEnabled = it))
                            },
                            modifier = Modifier.testTag("admin_pro_gate_switch"),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (qrisBitmap != null) {
                            Image(
                                bitmap = qrisBitmap,
                                contentDescription = "Pratinjau QRIS Admin",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.QrCode2,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = if (qrisBitmap != null) "Gambar QRIS Aktif" else "Belum Ada Gambar QRIS",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilledTonalButton(
                                    onClick = {
                                        qrisPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("admin_upload_qris_button"),
                                ) {
                                    Icon(Icons.Filled.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (qrisBitmap != null) "Ganti QRIS" else "Unggah QRIS",
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (qrisBitmap != null) {
                                    IconButton(
                                        onClick = onClearQrisImage,
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Hapus gambar QRIS",
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onPreviewQrisPopup,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_preview_qris_button"),
                    ) {
                        Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Lihat Pratinjau Popup QRIS & Bukti Pembayaran")
                    }
                }
            }

            // 2. Kontrol Anggota ON / OFF & Status Pro
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Group,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Kelola Anggota (ON / OFF & Pro)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    OutlinedTextField(
                        value = memberEmailInput,
                        onValueChange = { memberEmailInput = it },
                        label = { Text("Email Google Anggota") },
                        placeholder = { Text("contoh@gmail.com") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_member_email_input"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = memberNameInput,
                            onValueChange = { memberNameInput = it },
                            label = { Text("Nama") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = memberNoteInput,
                            onValueChange = { memberNoteInput = it },
                            label = { Text("Catatan") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Aktifkan Pro", style = MaterialTheme.typography.labelMedium)
                            Spacer(modifier = Modifier.width(6.dp))
                            Switch(checked = memberProInput, onCheckedChange = { memberProInput = it })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Akun ON", style = MaterialTheme.typography.labelMedium)
                            Spacer(modifier = Modifier.width(6.dp))
                            Switch(checked = memberEnabledInput, onCheckedChange = { memberEnabledInput = it })
                        }
                    }
                    Button(
                        onClick = {
                            onAddOrUpdateMember(
                                memberEmailInput,
                                memberNameInput,
                                memberProInput,
                                memberEnabledInput,
                                memberNoteInput,
                            )
                            memberEmailInput = ""
                            memberNameInput = ""
                            memberNoteInput = ""
                        },
                        enabled = memberEmailInput.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_save_member_button"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tambah / Simpan Status Anggota")
                    }

                    Text(
                        text = "Daftar Anggota (${members.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (members.isEmpty()) {
                        Text(
                            text = "Belum ada anggota terdaftar selain admin. Anggota otomatis tercatat saat masuk Google atau ditambahkan di atas.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            members.forEach { member ->
                                val isProtectedAdmin = AdminConfig.isSuperAdminEmail(member.email)
                                Surface(
                                    color = if (!member.accountEnabled) {
                                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("admin_member_row_${member.email}"),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = member.displayName.ifBlank { member.email },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = member.email,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (member.note.isNotBlank()) {
                                                    Text(
                                                        text = member.note,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                }
                                            }
                                            if (isProtectedAdmin) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = MaterialTheme.colorScheme.primary,
                                                ) {
                                                    Text(
                                                        text = "ADMIN PRO",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onPrimary,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    )
                                                }
                                            } else {
                                                IconButton(
                                                    onClick = { onDeleteMember(member) },
                                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.DeleteOutline,
                                                        contentDescription = "Hapus anggota ${member.email}",
                                                        tint = MaterialTheme.colorScheme.error,
                                                    )
                                                }
                                            }
                                        }

                                        if (!isProtectedAdmin) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = if (member.proActive) "Pro: ON" else "Pro: OFF",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = if (member.proActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Switch(
                                                        checked = member.proActive,
                                                        onCheckedChange = { onToggleMemberPro(member) },
                                                    )
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = if (member.accountEnabled) "Akun: ON" else "Akun: OFF",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = if (member.accountEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Switch(
                                                        checked = member.accountEnabled,
                                                        onCheckedChange = { onToggleMemberEnabled(member) },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Edit & Hapus Konten Aplikasi (Judul, Pengumuman, QRIS Teks, Preset Prompt, Template, Menu Ikon)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Edit & Hapus Konten Aplikasi",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    OutlinedTextField(
                        value = appTitle,
                        onValueChange = { appTitle = it },
                        label = { Text("Judul Bar Atas Studio") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = appSubtitle,
                        onValueChange = { appSubtitle = it },
                        label = { Text("Subjudul Bar Atas (kosong = otomatis)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = announcementText,
                        onValueChange = { announcementText = it },
                        label = { Text("Banner Pengumuman di Studio (kosong = sembunyikan)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = proBannerTitle,
                        onValueChange = { proBannerTitle = it },
                        label = { Text("Judul Popup Pro") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = proPriceLabel,
                        onValueChange = { proPriceLabel = it },
                        label = { Text("Teks Harga / Paket Pro") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = proBenefitsText,
                        onValueChange = { proBenefitsText = it },
                        label = { Text("Deskripsi Keuntungan Pro") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = qrisTitle,
                        onValueChange = { qrisTitle = it },
                        label = { Text("Judul Kartu QRIS") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Edit / Hapus Preset Prompt Sejarah
                    Text(
                        text = "Preset Prompt Sejarah (Edit / Hapus)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = newPromptText,
                            onValueChange = { newPromptText = it },
                            label = { Text("Tambah preset prompt") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(
                            onClick = {
                                val clean = newPromptText.trim()
                                if (clean.isNotBlank() && clean !in editablePrompts) {
                                    editablePrompts.add(clean)
                                    newPromptText = ""
                                }
                            },
                            enabled = newPromptText.isNotBlank(),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Tambah prompt", modifier = Modifier.size(18.dp))
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        editablePrompts.forEach { prompt ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                ) {
                                    Text(
                                        text = prompt,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                    )
                                    IconButton(
                                        onClick = { editablePrompts.remove(prompt) },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Hapus preset $prompt",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Aktif/Nonaktifkan Template Video
                    Text(
                        text = "Template Gaya Video Aktif",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        VideoTemplate.entries.forEach { tpl ->
                            val enabled = tpl.id !in disabledTemplates
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(tpl.title, style = MaterialTheme.typography.bodySmall)
                                Switch(
                                    checked = enabled,
                                    onCheckedChange = { checked ->
                                        if (checked) {
                                            disabledTemplates.remove(tpl.id)
                                        } else if (disabledTemplates.size < VideoTemplate.entries.size - 1) {
                                            disabledTemplates.add(tpl.id)
                                        }
                                    },
                                )
                            }
                        }
                    }

                    // Aktif/Nonaktifkan Ikon Menu Cepat Video
                    Text(
                        text = "Ikon Menu Bawah Pertinjauan Aktif",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StudioQuickTool.entries.forEach { tool ->
                            val isEnabled = tool.name !in disabledQuickTools
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isEnabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                onClick = {
                                    if (isEnabled) disabledQuickTools.add(tool.name)
                                    else disabledQuickTools.remove(tool.name)
                                },
                            ) {
                                Text(
                                    text = "${tool.label}: ${if (isEnabled) "ON" else "OFF"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }

                    // Hapus Proyek Video langsung dari Panel Admin
                    if (projects.isNotEmpty()) {
                        Text(
                            text = "Hapus Proyek Video (${projects.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            projects.take(10).forEach { proj ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = proj.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(
                                        onClick = { onDeleteVideoProject(proj) },
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Hapus proyek ${proj.title}",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Button(
                        onClick = {
                            onSaveAppConfig(
                                appConfig.copy(
                                    proGateEnabled = proGateEnabled,
                                    appTitle = appTitle.trim().ifBlank { "Studio Video Sejarah" },
                                    appSubtitle = appSubtitle.trim(),
                                    announcementText = announcementText.trim(),
                                    proBannerTitle = proBannerTitle.trim().ifBlank { "Akses Pro KisahLayar" },
                                    proPriceLabel = proPriceLabel.trim().ifBlank { "Aktivasi Pro untuk Mengunduh Video & GIF" },
                                    proBenefitsText = proBenefitsText.trim(),
                                    qrisTitle = qrisTitle.trim().ifBlank { "Scan QRIS untuk Aktivasi Pro" },
                                    promptSuggestions = editablePrompts.toList(),
                                    disabledTemplateIds = disabledTemplates.toList(),
                                    disabledQuickTools = disabledQuickTools.toList(),
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("admin_save_config_button"),
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Simpan Semua Perubahan Admin")
                    }

                    TextButton(
                        onClick = onResetAppConfig,
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text(
                            text = "Reset Konfigurasi Aplikasi",
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}
