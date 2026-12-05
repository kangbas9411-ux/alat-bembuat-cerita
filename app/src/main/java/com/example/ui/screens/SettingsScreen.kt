package com.example.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.model.AppStudioConfig
import com.example.model.CaptionFontOption
import com.example.model.CaptionPositionOption
import com.example.model.IntegratedPlatform
import com.example.model.LocalApiConfig
import com.example.model.MemberAccessRecord
import com.example.model.TtsProviderOption
import com.example.model.VidoGridModelOption
import com.example.model.VideoProject
import com.example.model.VideoProviderOption
import com.example.model.VideoTemplate
import com.example.ui.components.AdminSettingsSection
import com.google.firebase.auth.FirebaseUser
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    user: FirebaseUser?,
    currentConfig: LocalApiConfig,
    isRefreshingCredits: Boolean = false,
    isSuperAdmin: Boolean = false,
    hasProAccess: Boolean = false,
    isAccountDisabledByAdmin: Boolean = false,
    appStudioConfig: AppStudioConfig = AppStudioConfig(),
    adminMembers: List<MemberAccessRecord> = emptyList(),
    adminProjects: List<VideoProject> = emptyList(),
    onSaveAdminAppConfig: (AppStudioConfig) -> Unit = {},
    onUploadAdminQrisImage: (Uri) -> Unit = {},
    onClearAdminQrisImage: () -> Unit = {},
    onPreviewQrisPopup: () -> Unit = {},
    onAdminAddOrUpdateMember: (String, String, Boolean, Boolean, String) -> Unit = { _, _, _, _, _ -> },
    onAdminToggleMemberPro: (MemberAccessRecord) -> Unit = {},
    onAdminToggleMemberEnabled: (MemberAccessRecord) -> Unit = {},
    onAdminDeleteMember: (MemberAccessRecord) -> Unit = {},
    onAdminDeleteVideoProject: (VideoProject) -> Unit = {},
    onAdminResetAppConfig: () -> Unit = {},
    onAddUnifiedApiKeys: (rawInput: String, platformOverride: IntegratedPlatform?, manualCredits: Double?, customEndpoint: String) -> Unit = { _, _, _, _ -> },
    onAddCreditKey: (label: String, provider: VideoProviderOption, apiKey: String, manualCredits: Double, endpoint: String) -> Unit = { _, _, _, _, _ -> },
    onToggleCreditKey: (String) -> Unit = {},
    onRemoveCreditKey: (String) -> Unit = {},
    onRefreshAllCredits: () -> Unit = {},
    onUpdateCreditsPerScene: (Double) -> Unit = {},
    onUpdateVidoGridModel: (VidoGridModelOption) -> Unit = {},
    onSaveTtsKey: (provider: TtsProviderOption, apiKey: String, endpoint: String) -> Unit = { _, _, _ -> },
    onToggleTtsKeyActive: (TtsProviderOption) -> Unit = {},
    onClearTtsKey: () -> Unit = {},
    onSaveSettings: (LocalApiConfig) -> Unit,
    onSignOutClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    var economyMode by remember { mutableStateOf(currentConfig.economyMode) }
    var defaultTemplateId by remember { mutableStateOf(currentConfig.defaultTemplateId) }
    var ttsProvider by remember { mutableStateOf(currentConfig.ttsProvider) }
    var ttsApiKey by remember { mutableStateOf(currentConfig.ttsApiKey) }
    var ttsEndpoint by remember { mutableStateOf(currentConfig.ttsEndpoint) }
    var videoProvider by remember { mutableStateOf(currentConfig.videoProvider) }
    var videoApiKey by remember { mutableStateOf(currentConfig.videoApiKey) }
    var videoEndpoint by remember { mutableStateOf(currentConfig.videoEndpoint) }
    var captionFont by remember { mutableStateOf(currentConfig.captionFont) }
    var captionPosition by remember { mutableStateOf(currentConfig.captionPosition) }
    var useGeminiImageGen by remember { mutableStateOf(currentConfig.useGeminiImageGen) }

    var selectedPlatform by remember { mutableStateOf<IntegratedPlatform?>(null) }
    var unifiedKeysText by remember { mutableStateOf("") }
    var unifiedKeyEndpoint by remember { mutableStateOf("") }
    var unifiedManualCredits by remember { mutableStateOf("") }
    var showUnifiedKeySecret by remember { mutableStateOf(true) }
    var showAdvancedKeyOptions by remember { mutableStateOf(false) }

    fun selectPlatformAndSyncDefaults(platform: IntegratedPlatform?) {
        selectedPlatform = platform
        unifiedKeyEndpoint = platform?.defaultEndpoint.orEmpty()
        platform?.videoProvider?.let { vp ->
            videoProvider = vp
            videoEndpoint = vp.defaultEndpoint
        }
        platform?.ttsProvider?.let { tp ->
            ttsProvider = tp
            ttsEndpoint = tp.defaultEndpoint
        }
    }

    fun openExternalApiPortal(platform: IntegratedPlatform) {
        selectPlatformAndSyncDefaults(platform)
        runCatching { uriHandler.openUri(platform.portalUrl) }
    }

    LaunchedEffect(currentConfig) {
        economyMode = currentConfig.economyMode
        defaultTemplateId = currentConfig.defaultTemplateId
        ttsProvider = currentConfig.ttsProvider
        ttsApiKey = currentConfig.ttsApiKey
        ttsEndpoint = currentConfig.ttsEndpoint
        videoProvider = currentConfig.videoProvider
        videoApiKey = currentConfig.videoApiKey
        videoEndpoint = currentConfig.videoEndpoint
        captionFont = currentConfig.captionFont
        captionPosition = currentConfig.captionPosition
        useGeminiImageGen = currentConfig.useGeminiImageGen
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 780.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Text(
                    text = "Pengaturan Studio & API",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Kelola akun Google, 1 kolom kunci API untuk semua platform, dompet kredit, mode hemat, & template.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // 1. Profil Akun Google
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (user?.photoUrl != null) {
                            AsyncImage(
                                model = user.photoUrl,
                                contentDescription = "Foto profil Google",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = user?.displayName ?: "Kreator KisahLayar",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = user?.email ?: "Terhubung via Google Sign-In",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val statusBadgeText = when {
                            isSuperAdmin -> "ADMIN PRO"
                            isAccountDisabledByAdmin -> "NONAKTIF"
                            hasProAccess -> "PRO AKTIF"
                            else -> "PRO TERKUNCI"
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = when {
                                isAccountDisabledByAdmin -> MaterialTheme.colorScheme.errorContainer
                                isSuperAdmin || hasProAccess -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.secondaryContainer
                            },
                        ) {
                            Text(
                                text = statusBadgeText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    isAccountDisabledByAdmin -> MaterialTheme.colorScheme.error
                                    isSuperAdmin || hasProAccess -> MaterialTheme.colorScheme.onPrimary
                                    else -> MaterialTheme.colorScheme.onSecondaryContainer
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = onSignOutClick,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("sign_out_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Keluar dari Akun Google",
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            if (isSuperAdmin) {
                AdminSettingsSection(
                    adminEmail = user?.email.orEmpty(),
                    appConfig = appStudioConfig,
                    members = adminMembers,
                    projects = adminProjects,
                    onSaveAppConfig = onSaveAdminAppConfig,
                    onUploadQrisImage = onUploadAdminQrisImage,
                    onClearQrisImage = onClearAdminQrisImage,
                    onPreviewQrisPopup = onPreviewQrisPopup,
                    onAddOrUpdateMember = onAdminAddOrUpdateMember,
                    onToggleMemberPro = onAdminToggleMemberPro,
                    onToggleMemberEnabled = onAdminToggleMemberEnabled,
                    onDeleteMember = onAdminDeleteMember,
                    onDeleteVideoProject = onAdminDeleteVideoProject,
                    onResetAppConfig = onAdminResetAppConfig,
                )
            }

            // 2. Mode Hemat / Gratis + Fallback Otomatis
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Savings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Mode Hemat / Gratis (Fallback Otomatis)",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Menggunakan Gemini Flash-Lite, TTS perangkat, & Kanvas 3D lokal jika kuota API habis atau belum diisi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = economyMode,
                        onCheckedChange = { economyMode = it },
                        modifier = Modifier.testTag("economy_mode_switch"),
                    )
                }
            }

            // 3. PUSAT KUNCI API & DOMPET KREDIT (1 KOLOM UNTUK SEMUA PLATFORM)
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.testTag("settings_credit_pool_card"),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                        Text(
                            text = "Pusat Kunci API & Kredit (Semua Platform)",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }

                    // Kotak Jumlah Total Kredit Semua Kunci
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_total_credits_box"),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "JUMLAH SEMUA KREDIT DARI SEMUA KUNCI",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${formatSettingsCredits(currentConfig.totalAvailableCredits)} Kredit",
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "Video: ${formatSettingsCredits(currentConfig.totalVideoCredits)} • TTS: ${formatSettingsCredits(currentConfig.totalTtsCredits)} • ${currentConfig.activeCreditKeys.size} kunci aktif",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = onRefreshAllCredits,
                                    enabled = !isRefreshingCredits && currentConfig.creditKeys.isNotEmpty(),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        contentColor = MaterialTheme.colorScheme.primary,
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("settings_refresh_credits_button"),
                                ) {
                                    if (isRefreshingCredits) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Cek Saldo",
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                            Text(
                                text = "Semua kredit dari berbagai platform & akun otomatis digabung di sini. VidoGrid (Veo 3 & Grok) tetap jalan walau 0 kredit.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // Link Buat API Key Semua Platform
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Buat Key:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                        listOf(
                            IntegratedPlatform.KIE_AI to "open_kie_ai_api_key_link",
                            IntegratedPlatform.RUNWAY to "open_runway_api_key_link",
                            IntegratedPlatform.LUMA to "open_luma_api_key_link",
                            IntegratedPlatform.VIDOGRID to "open_vidogrid_api_key_link",
                            IntegratedPlatform.ELEVENLABS to "open_elevenlabs_api_key_link",
                            IntegratedPlatform.OPENAI_TTS to "open_openai_api_key_link",
                        ).forEach { (platform, tag) ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { openExternalApiPortal(platform) }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                    .testTag(tag),
                            ) {
                                Text(
                                    text = "${platform.shortLabel} API",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        textDecoration = TextDecoration.Underline,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = "Buka portal ${platform.displayName}",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }

                    // 1 KOLOM TUNGGAL UNTUK SEMUA KUNCI API DARI SEMUA PLATFORM
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("unified_api_key_box"),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AccountBalanceWallet,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "1 Kolom Kunci API (Semua Platform)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            Text(
                                text = "Tempel 1 atau banyak API Key sekaligus dari semua platform (pisahkan baris baru atau koma) — kredit otomatis digabung:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                FilterChip(
                                    selected = selectedPlatform == null,
                                    onClick = { selectPlatformAndSyncDefaults(null) },
                                    label = { Text("Auto-Deteksi", maxLines = 1, softWrap = false) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    modifier = Modifier
                                        .align(Alignment.CenterVertically)
                                        .testTag("platform_chip_auto"),
                                )
                                IntegratedPlatform.entries.forEach { platform ->
                                    FilterChip(
                                        selected = selectedPlatform == platform,
                                        onClick = { selectPlatformAndSyncDefaults(platform) },
                                        label = {
                                            Text(
                                                text = platform.shortLabel,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                        ),
                                        modifier = Modifier
                                            .align(Alignment.CenterVertically)
                                            .testTag("platform_chip_${platform.name.lowercase()}"),
                                    )
                                }
                            }

                            // 1 KOLOM TUNGGAL INPUT SEMUA API KEY
                            OutlinedTextField(
                                value = unifiedKeysText,
                                onValueChange = { unifiedKeysText = it },
                                label = {
                                    Text(
                                        selectedPlatform?.let { "Semua Kunci API (${it.displayName})" }
                                            ?: "Semua Kunci API (Auto-Deteksi Semua Platform)"
                                    )
                                },
                                placeholder = {
                                    Text(
                                        "Tempel kunci Kie.ai, VidoGrid, Runway, Luma, ElevenLabs, OpenAI di sini...\n" +
                                            "Contoh multi-platform:\n" +
                                            "kie_abc123\n" +
                                            "sk_elevenlabs_xxx\n" +
                                            "runway:key_xyz|120"
                                    )
                                },
                                minLines = 3,
                                maxLines = 6,
                                visualTransformation = if (showUnifiedKeySecret) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showUnifiedKeySecret = !showUnifiedKeySecret }) {
                                        Icon(
                                            imageVector = if (showUnifiedKeySecret) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                            contentDescription = "Tampilkan/Sembunyikan API Key",
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("credit_key_secret_input"),
                            )

                            if (selectedPlatform == IntegratedPlatform.VIDOGRID || currentConfig.hasZeroCreditVidoGridKey) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "Mode VidoGrid (tetap jalan walau kredit 0):",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        VidoGridModelOption.entries.forEach { vgModel ->
                                            FilterChip(
                                                selected = currentConfig.vidogridModel == vgModel,
                                                onClick = { onUpdateVidoGridModel(vgModel) },
                                                label = {
                                                    Text(
                                                        text = "${vgModel.shortName} (0 Kredit OK)",
                                                        maxLines = 1,
                                                        softWrap = false,
                                                    )
                                                },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("vidogrid_model_${vgModel.id}"),
                                            )
                                        }
                                    }
                                }
                            }

                            TextButton(
                                onClick = { showAdvancedKeyOptions = !showAdvancedKeyOptions },
                                modifier = Modifier.align(Alignment.Start),
                            ) {
                                Icon(
                                    imageVector = if (showAdvancedKeyOptions) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Opsi Tambahan (Kredit Manual & Endpoint Custom)",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }

                            AnimatedVisibility(visible = showAdvancedKeyOptions) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = unifiedManualCredits,
                                        onValueChange = { input ->
                                            unifiedManualCredits = input.filter { it.isDigit() || it == '.' }
                                        },
                                        label = { Text("Kredit Manual Default (jika platform tanpa cek saldo)") },
                                        placeholder = { Text("Kosongkan untuk otomatis") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("credit_key_amount_input"),
                                    )
                                    OutlinedTextField(
                                        value = unifiedKeyEndpoint,
                                        onValueChange = { unifiedKeyEndpoint = it },
                                        label = { Text("Endpoint URL Custom (opsional)") },
                                        placeholder = { Text(selectedPlatform?.defaultEndpoint ?: "Otomatis per platform") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }

                            FilledTonalButton(
                                onClick = {
                                    val rawKeys = unifiedKeysText.trim()
                                    if (rawKeys.isNotEmpty()) {
                                        val manualVal = unifiedManualCredits.toDoubleOrNull()
                                        onAddUnifiedApiKeys(
                                            rawKeys,
                                            selectedPlatform,
                                            manualVal,
                                            unifiedKeyEndpoint,
                                        )
                                        unifiedKeysText = ""
                                    }
                                },
                                enabled = !isRefreshingCredits && unifiedKeysText.isNotBlank(),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("add_credit_key_button"),
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Masukkan Kunci & Gabungkan Kredit",
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // Daftar Semua Kunci API Tersimpan (Semua Platform)
                    val legacyTtsUnpooled = currentConfig.ttsApiKey.isNotBlank() &&
                        currentConfig.creditKeys.none { it.apiKey == currentConfig.ttsApiKey }
                    val totalSavedCount = currentConfig.creditKeys.size + (if (legacyTtsUnpooled) 1 else 0)
                    if (totalSavedCount > 0) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Daftar Semua Kunci Tersimpan ($totalSavedCount)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            currentConfig.creditKeys.forEach { entry ->
                                val categoryTag = if (entry.isTtsPlatform) "Suara TTS" else "Video AI"
                                Surface(
                                    color = if (entry.isActive) {
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("credit_key_item_${entry.id}"),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "$categoryTag • ${entry.platform.shortLabel} • ${entry.maskedKey}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                text = if (entry.provider == VideoProviderOption.VIDOGRID_API && entry.credits <= 0.0) {
                                                    "0 Kredit • Gratis ${currentConfig.vidogridModel.shortName}"
                                                } else {
                                                    "${formatSettingsCredits(entry.credits)} Kredit" +
                                                        if (entry.lastSyncedAtMs > 0L) " (Sinkron)" else ""
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = if (entry.provider == VideoProviderOption.VIDOGRID_API || entry.isTtsPlatform || entry.credits >= currentConfig.creditsPerScene) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.error
                                                },
                                            )
                                        }
                                        Switch(
                                            checked = entry.isActive,
                                            onCheckedChange = { onToggleCreditKey(entry.id) },
                                        )
                                        IconButton(
                                            onClick = { onRemoveCreditKey(entry.id) },
                                            modifier = Modifier.minimumInteractiveComponentSize(),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.DeleteOutline,
                                                contentDescription = "Hapus kunci ${entry.label}",
                                                tint = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                    }
                                }
                            }

                            if (legacyTtsUnpooled) {
                                val ttsIsActive = currentConfig.ttsProvider != TtsProviderOption.ANDROID_NATIVE
                                val activeTtsChoice = if (currentConfig.ttsProvider != TtsProviderOption.ANDROID_NATIVE) {
                                    currentConfig.ttsProvider
                                } else {
                                    TtsProviderOption.ELEVENLABS
                                }
                                val maskedTts = if (currentConfig.ttsApiKey.length <= 10) {
                                    "••••"
                                } else {
                                    "${currentConfig.ttsApiKey.take(5)}••••${currentConfig.ttsApiKey.takeLast(4)}"
                                }
                                Surface(
                                    color = if (ttsIsActive) {
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Suara TTS (${activeTtsChoice.id})",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                text = "Audio • $maskedTts",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                text = if (ttsIsActive) "Aktif" else "Nonaktif (pakai TTS Android)",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        Switch(
                                            checked = ttsIsActive,
                                            onCheckedChange = { onToggleTtsKeyActive(activeTtsChoice) },
                                        )
                                        IconButton(
                                            onClick = onClearTtsKey,
                                            modifier = Modifier.minimumInteractiveComponentSize(),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.DeleteOutline,
                                                contentDescription = "Hapus kunci TTS",
                                                tint = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Estimasi Biaya per Adegan & Kontrol Tambahan
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Estimasi Kredit per Adegan (untuk Pilih Kunci Otomatis):",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(5.0, 10.0, 20.0, 60.0).forEach { cost ->
                                FilterChip(
                                    selected = kotlin.math.abs(currentConfig.creditsPerScene - cost) < 0.1,
                                    onClick = { onUpdateCreditsPerScene(cost) },
                                    label = {
                                        Text(
                                            text = "${cost.toInt()}",
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    // Info Gemini Naskah & Ilustrasi Gambar Gemini
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(20.dp),
                            )
                            Column {
                                Text(
                                    text = "Naskah Gemini AI Aktif Otomatis (Tanpa API Key)",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Text(
                                    text = "Terhubung aman via Firebase AI Logic; tidak perlu menempelkan Gemini API Key.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Ilustrasi AI Gemini (Nano Banana 2.1)",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "Khusus paket Firebase Blaze saat Mode Hemat nonaktif.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = useGeminiImageGen,
                            enabled = !economyMode,
                            onCheckedChange = { useGeminiImageGen = it },
                            modifier = Modifier.testTag("gemini_image_gen_switch"),
                        )
                    }
                }
            }

            // 4. Pengaturan Template & Subtitle Default
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Pengaturan Template & Subtitle Default", style = MaterialTheme.typography.titleMedium)

                    Text("Template Gaya Video Bawaan", style = MaterialTheme.typography.titleSmall)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        VideoTemplate.entries.forEach { tpl ->
                            FilterChip(
                                selected = defaultTemplateId == tpl.id,
                                onClick = { defaultTemplateId = tpl.id },
                                label = { Text("${tpl.title} — ${tpl.borderStyleName}") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    Text("Font Subtitle Default", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CaptionFontOption.entries.forEach { fontOpt ->
                            FilterChip(
                                selected = captionFont == fontOpt,
                                onClick = { captionFont = fontOpt },
                                label = { Text(fontOpt.id, maxLines = 1) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    Text("Posisi Subtitle Default", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CaptionPositionOption.entries.forEach { posOpt ->
                            FilterChip(
                                selected = captionPosition == posOpt,
                                onClick = { captionPosition = posOpt },
                                label = { Text(posOpt.label) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val rawKeys = unifiedKeysText.trim()
                    if (rawKeys.isNotBlank()) {
                        onAddUnifiedApiKeys(
                            rawKeys,
                            selectedPlatform,
                            unifiedManualCredits.toDoubleOrNull(),
                            unifiedKeyEndpoint,
                        )
                        unifiedKeysText = ""
                    }
                    onSaveSettings(
                        currentConfig.copy(
                            economyMode = economyMode,
                            defaultTemplateId = defaultTemplateId,
                            ttsProvider = ttsProvider,
                            ttsApiKey = ttsApiKey,
                            ttsEndpoint = ttsEndpoint,
                            videoProvider = videoProvider,
                            videoApiKey = videoApiKey,
                            videoEndpoint = videoEndpoint,
                            captionFont = captionFont,
                            captionPosition = captionPosition,
                            useGeminiImageGen = useGeminiImageGen,
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("save_settings_button"),
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Simpan Pengaturan",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }

            // 5. Panduan Singkat API Key & Render MP4
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = MaterialTheme.shapes.large,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Panduan Singkat Pengisian API & Render MP4",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "1. Naskah Gemini AI otomatis aktif via Firebase AI Logic (tanpa API Key manual).\n" +
                            "2. Semua API Key (Kie.ai, VidoGrid, Runway, Luma, ElevenLabs, OpenAI) cukup ditempel sekaligus di 1 kolom di atas — kredit otomatis digabung.\n" +
                            "3. Saat Mode Hemat nonaktif, sistem otomatis mengambil kunci yang kreditnya cukup (VidoGrid mode Veo 3 & Grok tetap jalan walau 0 kredit).\n" +
                            "4. Buka menu Video, tulis prompt (mis. Malin Kundang), tekan Generate Video, lalu tekan Download MP4.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun formatSettingsCredits(value: Double): String =
    String.format(Locale.US, "%.1f", value).removeSuffix(".0")
