package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.IntentCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.api.script.GeminiHistoricalScriptGenerator
import com.example.api.tts.ModularNarrationTtsAdapter
import com.example.api.video.ModularVideoVisualAdapter
import com.example.auth.signOut
import com.example.data.SettingsDataStore
import com.example.data.VideoFileStorage
import com.example.data.VideoProjectRepository
import com.example.firebase.configureAppCheck
import com.example.render.Mp4VideoAssembler
import com.example.ui.components.QrisPaymentDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VideoStudioScreen
import com.example.ui.theme.KisahLayarTheme
import com.example.viewmodel.StudioTab
import com.example.viewmodel.StudioViewModel
import com.example.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val _pendingSharedUris = MutableStateFlow<List<Uri>>(emptyList())
    private val pendingSharedUris: StateFlow<List<Uri>> = _pendingSharedUris.asStateFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModels, or Firebase operations
        configureAppCheck(this, intent)
        captureSharedMediaIntent(intent)

        // STEP 2: Enable edge-to-edge and launch Compose UI
        enableEdgeToEdge()
        setContent {
            KisahLayarTheme {
                AppNavigation(
                    pendingSharedUrisFlow = pendingSharedUris,
                    onConsumeSharedUris = { _pendingSharedUris.value = emptyList() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureSharedMediaIntent(intent)
    }

    private fun captureSharedMediaIntent(intent: Intent?) {
        if (intent == null) return
        val extracted = when (intent.action) {
            Intent.ACTION_SEND -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?.let { listOf(it) } ?: emptyList()
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: emptyList()
            }
            else -> emptyList()
        }
        if (extracted.isNotEmpty()) {
            _pendingSharedUris.value = (_pendingSharedUris.value + extracted).distinct()
        }
    }
}

private fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

@Composable
fun AppNavigation(
    pendingSharedUrisFlow: StateFlow<List<Uri>>,
    onConsumeSharedUris: () -> Unit,
    auth: FirebaseAuth = Firebase.auth,
) {
    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            MainStudioScaffold(
                user = user,
                pendingSharedUrisFlow = pendingSharedUrisFlow,
                onConsumeSharedUris = onConsumeSharedUris,
            )
        }
    }
}

@Composable
private fun MainStudioScaffold(
    user: FirebaseUser,
    pendingSharedUrisFlow: StateFlow<List<Uri>>,
    onConsumeSharedUris: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val studioViewModel: StudioViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                StudioViewModel(
                    currentUserId = user.uid,
                    repository = VideoProjectRepository(db),
                    settingsDataStore = SettingsDataStore(app),
                    fileStorage = VideoFileStorage(app),
                    scriptGenerator = GeminiHistoricalScriptGenerator(),
                    ttsAdapter = ModularNarrationTtsAdapter(app),
                    videoVisualAdapter = ModularVideoVisualAdapter(),
                    mp4Assembler = Mp4VideoAssembler(app),
                    currentUserEmail = user.email.orEmpty(),
                    currentUserDisplayName = user.displayName.orEmpty(),
                )
            }
        }
    )

    val selectedTab by studioViewModel.selectedTab.collectAsStateWithLifecycle()
    val promptInput by studioViewModel.promptInput.collectAsStateWithLifecycle()
    val selectedTemplate by studioViewModel.selectedTemplate.collectAsStateWithLifecycle()
    val selectedVoice by studioViewModel.selectedVoice.collectAsStateWithLifecycle()
    val selectedCustomVoice by studioViewModel.selectedCustomVoice.collectAsStateWithLifecycle()
    val selectedBatchMode by studioViewModel.selectedBatchMode.collectAsStateWithLifecycle()
    val targetVideoCount by studioViewModel.targetVideoCount.collectAsStateWithLifecycle()
    val selectedAspectRatio by studioViewModel.selectedAspectRatio.collectAsStateWithLifecycle()
    val animateImagesAsGif by studioViewModel.animateImagesAsGif.collectAsStateWithLifecycle()
    val selectedMusicMood by studioViewModel.selectedMusicMood.collectAsStateWithLifecycle()
    val musicVolume by studioViewModel.musicVolume.collectAsStateWithLifecycle()
    val captionDragPosition by studioViewModel.captionDragPosition.collectAsStateWithLifecycle()
    val captionSizeSp by studioViewModel.captionSizeSp.collectAsStateWithLifecycle()
    val promptAssistState by studioViewModel.promptAssistState.collectAsStateWithLifecycle()
    val detectedMultiPrompts by studioViewModel.detectedMultiPrompts.collectAsStateWithLifecycle()
    val importedMedia by studioViewModel.importedMedia.collectAsStateWithLifecycle()
    val activeProject by studioViewModel.activeProject.collectAsStateWithLifecycle()
    val batchProjects by studioViewModel.lastGeneratedBatch.collectAsStateWithLifecycle()
    val renderProgress by studioViewModel.renderProgress.collectAsStateWithLifecycle()
    val videosState by studioViewModel.videosState.collectAsStateWithLifecycle()
    val localConfig by studioViewModel.localConfig.collectAsStateWithLifecycle()
    val statusBanner by studioViewModel.statusBanner.collectAsStateWithLifecycle()
    val isRefreshingCredits by studioViewModel.isRefreshingCredits.collectAsStateWithLifecycle()
    val isProcessingMedia by studioViewModel.isProcessingMedia.collectAsStateWithLifecycle()
    val appStudioConfig by studioViewModel.appStudioConfig.collectAsStateWithLifecycle()
    val hasProAccess by studioViewModel.hasProAccess.collectAsStateWithLifecycle()
    val isAccountDisabledByAdmin by studioViewModel.isAccountDisabledByAdmin.collectAsStateWithLifecycle()
    val adminMembers by studioViewModel.adminMembersList.collectAsStateWithLifecycle()
    val pendingQrisDownload by studioViewModel.pendingQrisDownload.collectAsStateWithLifecycle()
    val pendingSharedUris by pendingSharedUrisFlow.collectAsStateWithLifecycle()
    var showAdminQrisPreview by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(pendingSharedUris) {
        if (pendingSharedUris.isNotEmpty()) {
            val resolver = context.contentResolver
            val audioUris = mutableListOf<Uri>()
            val visualUris = mutableListOf<Uri>()
            pendingSharedUris.forEach { uri ->
                val mime = resolver.getType(uri).orEmpty().lowercase()
                val lowerPath = uri.toString().lowercase()
                val isAudio = mime.startsWith("audio/") ||
                    listOf(".mp3", ".wav", ".m4a", ".aac", ".ogg", ".opus", ".flac", ".amr")
                        .any { lowerPath.endsWith(it) }
                if (isAudio) audioUris.add(uri) else visualUris.add(uri)
            }
            if (audioUris.isNotEmpty()) {
                studioViewModel.importCustomVoiceUris(audioUris, fromShareIntent = true)
            }
            if (visualUris.isNotEmpty()) {
                studioViewModel.importMediaUris(visualUris, fromWhatsAppShare = true)
            }
            onConsumeSharedUris()
        }
    }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            studioViewModel.dismissBanner()
        }
    }

    BackHandler(enabled = selectedTab != StudioTab.VIDEO) {
        studioViewModel.selectTab(StudioTab.VIDEO)
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tabs = listOf(
                        Triple(StudioTab.VIDEO, Icons.Filled.Movie, Icons.Outlined.Movie),
                        Triple(StudioTab.GALLERY, Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary),
                        Triple(StudioTab.SETTINGS, Icons.Filled.Settings, Icons.Outlined.Settings),
                    )
                    tabs.forEach { (tab, filledIcon, outlinedIcon) ->
                        val isSelected = selectedTab == tab
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { studioViewModel.selectTab(tab) }
                                .padding(vertical = 2.dp)
                                .testTag("nav_${tab.name.lowercase()}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .then(
                                        if (isSelected) {
                                            Modifier.background(MaterialTheme.colorScheme.secondaryContainer)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .padding(horizontal = 12.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (isSelected) filledIcon else outlinedIcon,
                                    contentDescription = tab.label,
                                    tint = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(
                                text = tab.label,
                                fontSize = 9.sp,
                                lineHeight = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                StudioTab.VIDEO -> {
                    VideoStudioScreen(
                        promptInput = promptInput,
                        selectedTemplate = selectedTemplate,
                        selectedVoice = selectedVoice,
                        selectedCustomVoice = selectedCustomVoice,
                        selectedBatchMode = selectedBatchMode,
                        targetVideoCount = targetVideoCount,
                        selectedAspectRatio = selectedAspectRatio,
                        animateImagesAsGif = animateImagesAsGif,
                        selectedMusicMood = selectedMusicMood,
                        musicVolume = musicVolume,
                        promptAssistState = promptAssistState,
                        detectedMultiPrompts = detectedMultiPrompts,
                        importedMedia = importedMedia,
                        isProcessingMedia = isProcessingMedia,
                        activeProject = activeProject,
                        batchProjects = batchProjects,
                        playableFile = studioViewModel.resolvePlayableFile(activeProject),
                        activeGifFile = studioViewModel.resolveGifFile(activeProject),
                        renderProgress = renderProgress,
                        localConfig = localConfig,
                        captionSizeSp = captionSizeSp,
                        captionDragPosX = captionDragPosition.first,
                        captionDragPosY = captionDragPosition.second,
                        isRefreshingCredits = isRefreshingCredits,
                        appStudioConfig = appStudioConfig,
                        hasProAccess = hasProAccess,
                        isAccountDisabledByAdmin = isAccountDisabledByAdmin,
                        onRefreshCredits = studioViewModel::refreshAllCreditBalances,
                        onOpenSettingsTab = { studioViewModel.selectTab(StudioTab.SETTINGS) },
                        onPromptChange = studioViewModel::updatePromptInput,
                        onToggleMultiPromptSegment = studioViewModel::toggleMultiPromptSegment,
                        onSelectAllMultiPromptSegments = studioViewModel::selectAllMultiPromptSegments,
                        onTargetVideoCountChange = studioViewModel::updateTargetVideoCount,
                        onAspectRatioSelect = studioViewModel::selectAspectRatio,
                        onToggleAnimateImagesAsGif = studioViewModel::toggleAnimateUploadedImagesAsGif,
                        onMusicMoodSelect = studioViewModel::selectMusicMood,
                        onPreviewMusicMood = studioViewModel::previewMusicMood,
                        onMusicVolumeChange = studioViewModel::updateMusicVolume,
                        onGeminiAssistClick = studioViewModel::assistPromptWithGemini,
                        onUpdateDraftNarration = studioViewModel::updateDraftNarration,
                        onDismissAssist = studioViewModel::dismissPromptAssist,
                        onVoiceSelect = studioViewModel::selectVoice,
                        onPreviewVoice = studioViewModel::previewVoice,
                        onImportCustomVoiceUris = { uris -> studioViewModel.importCustomVoiceUris(uris, fromShareIntent = false) },
                        onSelectCustomVoice = studioViewModel::selectCustomVoice,
                        onPreviewCustomVoice = studioViewModel::previewCustomVoice,
                        onRemoveCustomVoice = studioViewModel::removeCustomVoice,
                        onBatchModeSelect = studioViewModel::selectBatchMode,
                        onSelectBatchProject = studioViewModel::selectActiveProject,
                        onDownloadAllBatch = studioViewModel::downloadAllBatchProjects,
                        onImportMediaUris = { uris -> studioViewModel.importMediaUris(uris, fromWhatsAppShare = false) },
                        onToggleAutoSplitCollage = studioViewModel::toggleAutoSplitCollage,
                        onMatchMediaToStory = studioViewModel::matchImportedMediaToStory,
                        onRemoveImportedMedia = studioViewModel::removeImportedMedia,
                        onClearImportedMedia = studioViewModel::clearImportedMedia,
                        onSendPromptToGemini = {
                            val promptText = studioViewModel.buildGeminiImagePromptText()
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Prompt Gemini", promptText))
                            val geminiIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, promptText)
                                setPackage("com.google.android.apps.bard")
                            }
                            runCatching {
                                context.startActivity(geminiIntent)
                            }.onFailure {
                                val webOpened = runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://gemini.google.com/app"))
                                    )
                                }.isSuccess
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (webOpened) {
                                            "Form kolase foto realistis disalin! Tempel di Gemini lalu unggah kolase hasilnya ke Galeri."
                                        } else {
                                            "Form kolase foto realistis disalin! Tempel di aplikasi atau situs Gemini lalu unggah gambarnya."
                                        }
                                    )
                                }
                            }
                        },
                        onTemplateSelect = studioViewModel::selectTemplate,
                        onCaptionFontChange = studioViewModel::updateStudioCaptionFont,
                        onCaptionTextShapeChange = studioViewModel::updateStudioCaptionTextShape,
                        onCaptionColorChange = studioViewModel::updateStudioCaptionColor,
                        onCaptionSizePreview = studioViewModel::updateCaptionSizePreview,
                        onCaptionSizeChange = studioViewModel::updateStudioCaptionSize,
                        onCaptionBoxStyleChange = studioViewModel::updateStudioCaptionBoxStyle,
                        onCaptionDragPreview = studioViewModel::updateCaptionDragPositionPreview,
                        onCaptionDragEnd = studioViewModel::commitCaptionDragPosition,
                        onResetCaptionPosition = studioViewModel::resetCaptionDragPosition,
                        onApplyCaptionStyleToActiveProject = activeProject?.let { proj ->
                            {
                                val cues = proj.subtitles.ifEmpty {
                                    studioViewModel.splitNarrationIntoCues(proj.narrationScript, proj.durationMs)
                                }
                                studioViewModel.applyCaptionsAndRerender(
                                    project = proj,
                                    updatedTitle = proj.title,
                                    updatedNarration = proj.narrationScript,
                                    updatedCues = cues,
                                    font = localConfig.captionFont,
                                    position = localConfig.captionPosition,
                                    sizeSp = captionSizeSp,
                                    colorHex = localConfig.captionColorHex,
                                    boxStyle = localConfig.captionBoxStyle,
                                    textShape = localConfig.captionTextShape,
                                    posX = captionDragPosition.first,
                                    posY = captionDragPosition.second,
                                )
                            }
                        },
                        onGenerateClick = studioViewModel::generateHistoricalVideo,
                        onDownloadMp4 = studioViewModel::downloadProjectMp4,
                        onShareMp4 = { proj ->
                            studioViewModel.buildShareIntent(proj)?.let { shareIntent ->
                                context.startActivity(Intent.createChooser(shareIntent, "Bagikan Video MP4"))
                            }
                        },
                        onDownloadGif = studioViewModel::downloadProjectGif,
                        onShareGif = { proj ->
                            studioViewModel.buildGifShareIntent(proj)?.let { shareIntent ->
                                context.startActivity(Intent.createChooser(shareIntent, "Bagikan Animasi GIF"))
                            }
                        },
                    )
                }

                StudioTab.GALLERY -> {
                    GalleryScreen(
                        videosState = videosState,
                        resolveFile = studioViewModel::resolvePlayableFile,
                        resolveGifFile = studioViewModel::resolveGifFile,
                        onPlayProject = studioViewModel::openProjectInPreview,
                        onDownloadProject = studioViewModel::downloadProjectMp4,
                        onShareProject = { proj ->
                            studioViewModel.buildShareIntent(proj)?.let { shareIntent ->
                                context.startActivity(Intent.createChooser(shareIntent, "Bagikan Video MP4"))
                            }
                        },
                        onDownloadGif = studioViewModel::downloadProjectGif,
                        onShareGif = { proj ->
                            studioViewModel.buildGifShareIntent(proj)?.let { shareIntent ->
                                context.startActivity(Intent.createChooser(shareIntent, "Bagikan Animasi GIF"))
                            }
                        },
                        onDeleteProject = studioViewModel::deleteProject,
                        onCreateNewClick = { studioViewModel.selectTab(StudioTab.VIDEO) },
                    )
                }

                StudioTab.SETTINGS -> {
                    SettingsScreen(
                        user = user,
                        currentConfig = localConfig,
                        isRefreshingCredits = isRefreshingCredits,
                        isSuperAdmin = studioViewModel.isSuperAdmin,
                        hasProAccess = hasProAccess,
                        isAccountDisabledByAdmin = isAccountDisabledByAdmin,
                        appStudioConfig = appStudioConfig,
                        adminMembers = adminMembers,
                        adminProjects = (videosState as? UiState.Success)?.data.orEmpty(),
                        onSaveAdminAppConfig = studioViewModel::saveAdminAppConfig,
                        onUploadAdminQrisImage = studioViewModel::uploadAdminQrisImage,
                        onClearAdminQrisImage = studioViewModel::clearAdminQrisImage,
                        onPreviewQrisPopup = { showAdminQrisPreview = true },
                        onAdminAddOrUpdateMember = studioViewModel::addOrUpdateAdminMember,
                        onAdminToggleMemberPro = studioViewModel::toggleAdminMemberPro,
                        onAdminToggleMemberEnabled = studioViewModel::toggleAdminMemberEnabled,
                        onAdminDeleteMember = studioViewModel::deleteAdminMember,
                        onAdminDeleteVideoProject = studioViewModel::deleteProject,
                        onAdminResetAppConfig = studioViewModel::resetAdminAppConfig,
                        onAddUnifiedApiKeys = studioViewModel::addUnifiedApiKeys,
                        onAddCreditKey = studioViewModel::addCreditKey,
                        onToggleCreditKey = studioViewModel::toggleCreditKeyActive,
                        onRemoveCreditKey = studioViewModel::removeCreditKey,
                        onRefreshAllCredits = studioViewModel::refreshAllCreditBalances,
                        onUpdateCreditsPerScene = studioViewModel::updateCreditsPerScene,
                        onUpdateVidoGridModel = studioViewModel::updateVidoGridModel,
                        onSaveTtsKey = studioViewModel::saveTtsKey,
                        onToggleTtsKeyActive = studioViewModel::toggleTtsKeyActive,
                        onClearTtsKey = studioViewModel::clearTtsKey,
                        onSaveSettings = studioViewModel::saveSettings,
                        onSignOutClick = {
                            signOut(
                                credentialManager = credentialManager,
                                scope = scope,
                            )
                        },
                    )
                }
            }
        }
    }

    val activeQrisTarget = pendingQrisDownload
    if (activeQrisTarget != null || showAdminQrisPreview) {
        QrisPaymentDialog(
            appConfig = appStudioConfig,
            targetLabel = activeQrisTarget?.label.orEmpty(),
            isAdminPreview = activeQrisTarget == null && showAdminQrisPreview,
            onSendPaymentProof = { proofNote, proofImageUri ->
                scope.launch {
                    val intents = studioViewModel.preparePaymentProofWhatsAppIntents(
                        context = context,
                        proofNote = proofNote,
                        proofImageUri = proofImageUri,
                    )
                    var launched = false
                    for (waIntent in intents) {
                        val ok = runCatching {
                            context.startActivity(waIntent)
                        }.isSuccess
                        if (ok) {
                            launched = true
                            break
                        }
                    }
                    if (!launched) {
                        snackbarHostState.showSnackbar(
                            "Tidak dapat membuka WhatsApp di perangkat ini. Pastikan WhatsApp terpasang."
                        )
                    }
                }
            },
            onRetryDownload = studioViewModel::retryPendingDownloadAfterActivation,
            onDismiss = {
                showAdminQrisPreview = false
                studioViewModel.dismissQrisPopup()
            },
        )
    }
}
