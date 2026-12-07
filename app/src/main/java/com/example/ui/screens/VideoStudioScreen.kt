package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.AppStudioConfig
import com.example.model.BatchOutputMode
import com.example.model.CaptionBoxStyleOption
import com.example.model.CaptionFontOption
import com.example.model.CaptionTextShape
import com.example.model.CharacterAction
import com.example.model.CustomVoiceEntry
import com.example.model.ImportedSceneMedia
import com.example.model.LocalApiConfig
import com.example.model.NarrationMusicMood
import com.example.model.NarrationVoiceOption
import com.example.model.ParsedPromptSegment
import com.example.model.PromptAssistState
import com.example.model.RenderProgress
import com.example.model.StoryMood
import com.example.model.VideoAspectRatio
import com.example.model.VideoProject
import com.example.model.VideoTemplate
import com.example.ui.components.DraggableCaptionOverlay
import com.example.ui.components.Mp4PreviewPlayer
import com.example.ui.components.StudioQuickAspectRatioPanel
import com.example.ui.components.StudioQuickCountPanel
import com.example.ui.components.StudioQuickGalleryPanel
import com.example.ui.components.StudioQuickIconToolbar
import com.example.ui.components.StudioQuickMusicPanel
import com.example.ui.components.StudioQuickOutputModePanel
import com.example.ui.components.StudioQuickTemplatePanel
import com.example.ui.components.StudioQuickTextPanel
import com.example.ui.components.StudioQuickTool
import com.example.ui.components.StudioQuickVoicePanel
import com.example.ui.components.VoiceGenderFilter
import com.example.ui.components.formatDuration
import com.example.viewmodel.StudioViewModel
import java.io.File
import java.util.Locale

private data class PreviewPanelSlide(
    val media: ImportedSceneMedia?,
    val narration: String,
    val mood: StoryMood,
)

private val HISTORICAL_PROMPT_SUGGESTIONS = listOf(
    "Malin Kundang",
    "Sumpah Palapa Gajah Mada",
    "Legenda Roro Jonggrang",
    "Perang Diponegoro 1825",
    "Kerajaan Sriwijaya Maritim",
)

@Composable
fun VideoStudioScreen(
    promptInput: String,
    selectedTemplate: VideoTemplate,
    selectedVoice: NarrationVoiceOption,
    selectedCustomVoice: CustomVoiceEntry? = null,
    selectedBatchMode: BatchOutputMode,
    targetVideoCount: Int = 5,
    selectedAspectRatio: VideoAspectRatio = VideoAspectRatio.LANDSCAPE_16_9,
    animateImagesAsGif: Boolean = true,
    selectedMusicMood: NarrationMusicMood = NarrationMusicMood.AUTO_CERITA,
    musicVolume: Float = 0.26f,
    promptAssistState: PromptAssistState,
    detectedMultiPrompts: List<ParsedPromptSegment> = emptyList(),
    importedMedia: List<ImportedSceneMedia>,
    isProcessingMedia: Boolean = false,
    activeProject: VideoProject?,
    batchProjects: List<VideoProject>,
    playableFile: File?,
    activeGifFile: File? = null,
    renderProgress: RenderProgress,
    localConfig: LocalApiConfig,
    captionSizeSp: Int = localConfig.captionSizeSp,
    captionDragPosX: Float = localConfig.captionPosX,
    captionDragPosY: Float = localConfig.captionPosY,
    isRefreshingCredits: Boolean = false,
    appStudioConfig: AppStudioConfig = AppStudioConfig(),
    hasProAccess: Boolean = true,
    isAccountDisabledByAdmin: Boolean = false,
    onRefreshCredits: () -> Unit = {},
    onOpenSettingsTab: () -> Unit = {},
    onPromptChange: (String) -> Unit,
    onToggleMultiPromptSegment: (Int) -> Unit = {},
    onSelectAllMultiPromptSegments: () -> Unit = {},
    onTargetVideoCountChange: (Int) -> Unit = {},
    onAspectRatioSelect: (VideoAspectRatio) -> Unit = {},
    onToggleAnimateImagesAsGif: (Boolean) -> Unit = {},
    onMusicMoodSelect: (NarrationMusicMood) -> Unit = {},
    onPreviewMusicMood: (NarrationMusicMood) -> Unit = {},
    onMusicVolumeChange: (Float) -> Unit = {},
    onGeminiAssistClick: () -> Unit,
    onUpdateDraftNarration: (String) -> Unit,
    onDismissAssist: () -> Unit,
    onVoiceSelect: (NarrationVoiceOption) -> Unit,
    onPreviewVoice: (NarrationVoiceOption) -> Unit,
    onImportCustomVoiceUris: (List<Uri>) -> Unit = {},
    onSelectCustomVoice: (CustomVoiceEntry) -> Unit = {},
    onPreviewCustomVoice: (CustomVoiceEntry) -> Unit = {},
    onRemoveCustomVoice: (String) -> Unit = {},
    onTestVoiceNarration: () -> Unit = {},
    onBatchModeSelect: (BatchOutputMode) -> Unit,
    onSelectBatchProject: (VideoProject) -> Unit,
    onDownloadAllBatch: () -> Unit,
    onImportMediaUris: (List<Uri>) -> Unit,
    onToggleAutoSplitCollage: (Boolean) -> Unit = {},
    onMatchMediaToStory: () -> Unit = {},
    onRemoveImportedMedia: (String) -> Unit,
    onClearImportedMedia: () -> Unit,
    onSendPromptToGemini: () -> Unit,
    onTemplateSelect: (VideoTemplate) -> Unit,
    onCaptionFontChange: (CaptionFontOption) -> Unit = {},
    onCaptionTextShapeChange: (CaptionTextShape) -> Unit = {},
    onCaptionColorChange: (String) -> Unit = {},
    onCaptionSizePreview: (Int) -> Unit = {},
    onCaptionSizeChange: (Int) -> Unit = {},
    onCaptionBoxStyleChange: (CaptionBoxStyleOption) -> Unit = {},
    onCaptionDragPreview: (Float, Float) -> Unit = { _, _ -> },
    onCaptionDragEnd: (Float, Float) -> Unit = { _, _ -> },
    onResetCaptionPosition: () -> Unit = {},
    onApplyCaptionStyleToActiveProject: (() -> Unit)? = null,
    onGenerateClick: () -> Unit,
    onDownloadMp4: (VideoProject) -> Unit,
    onShareMp4: (VideoProject) -> Unit,
    onDownloadGif: (VideoProject) -> Unit = {},
    onShareGif: (VideoProject) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val isGenerating = renderProgress is RenderProgress.Running
    val isAssisting = promptAssistState is PromptAssistState.Loading
    var voiceGenderFilter by remember { mutableStateOf(VoiceGenderFilter.ALL) }
    var activeQuickTool by remember { mutableStateOf<StudioQuickTool?>(null) }
    val safeVideoCount = targetVideoCount.coerceAtLeast(1)
    var countFieldText by remember { mutableStateOf(safeVideoCount.toString()) }

    LaunchedEffect(safeVideoCount) {
        if (countFieldText.toIntOrNull() != safeVideoCount) {
            countFieldText = safeVideoCount.toString()
        }
    }

    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                onImportMediaUris(uris)
            }
        }
    )

    val audioVoicePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                onImportCustomVoiceUris(uris)
            }
        }
    )

    val previewSlides = remember(
        promptAssistState,
        detectedMultiPrompts,
        importedMedia,
        promptInput,
        safeVideoCount,
    ) {
        val imageItems = importedMedia.filter { !it.isVideo }
        val ready = promptAssistState as? PromptAssistState.Ready
        val selectedMulti = if (detectedMultiPrompts.size >= 2) {
            detectedMultiPrompts.filter { it.isSelected }.ifEmpty { detectedMultiPrompts }
        } else {
            emptyList()
        }

        val slidePairs: List<Pair<String, StoryMood>> = when {
            ready != null && ready.draft.scenes.isNotEmpty() -> {
                ready.draft.scenes.map { sc -> sc.narrationText to sc.sceneMood }
            }
            selectedMulti.isNotEmpty() -> {
                selectedMulti.map { seg -> seg.text to seg.mood }
            }
            imageItems.size >= 2 -> {
                val chunks = if (StudioViewModel.isMultiSentenceOrLongNarration(promptInput)) {
                    StudioViewModel.splitNarrationIntoPanelSegments(promptInput, imageItems.size)
                } else {
                    val base = promptInput.trim().ifBlank { "Kisah sejarah Nusantara" }
                    List(imageItems.size) { i -> "$base — Adegan Panel ${i + 1}" }
                }
                chunks.map { chunk ->
                    chunk to StoryMood.inferFromTextAndAction(
                        title = promptInput,
                        visualPrompt = chunk,
                        narrationText = chunk,
                    )
                }
            }
            StudioViewModel.isMultiSentenceOrLongNarration(promptInput) -> {
                val chunks = StudioViewModel.splitNarrationIntoPanelSegments(promptInput, safeVideoCount)
                chunks.map { chunk ->
                    chunk to StoryMood.inferFromTextAndAction(
                        title = promptInput,
                        visualPrompt = chunk,
                        narrationText = chunk,
                    )
                }
            }
            promptInput.isNotBlank() -> {
                listOf(
                    "${promptInput.trim()} — kisah sejarah penuh ketegangan." to StoryMood.inferFromTextAndAction(
                        title = promptInput,
                        visualPrompt = promptInput,
                        narrationText = promptInput,
                    )
                )
            }
            else -> {
                listOf("Teks narasi sejarah — geser lokasi dengan jari Anda." to StoryMood.CALM)
            }
        }

        val totalSlides = maxOf(imageItems.size, slidePairs.size, 1)
        (0 until totalSlides).map { idx ->
            val pair = slidePairs.getOrElse(idx) { slidePairs.last() }
            val mediaForIdx = if (imageItems.isNotEmpty()) {
                imageItems.firstOrNull { it.matchedSceneIndex == idx }
                    ?: imageItems.getOrNull(idx % imageItems.size)
            } else {
                null
            }
            PreviewPanelSlide(
                media = mediaForIdx,
                narration = pair.first,
                mood = pair.second,
            )
        }
    }

    var previewPanelIndex by remember { mutableStateOf(0) }
    LaunchedEffect(previewSlides.size) {
        if (previewPanelIndex >= previewSlides.size) {
            previewPanelIndex = 0
        }
    }
    val safePanelIndex = previewPanelIndex.coerceIn(0, previewSlides.lastIndex)
    val currentPreviewSlide = previewSlides[safePanelIndex]

    val previewSampleText = remember(activeProject, currentPreviewSlide) {
        if (activeProject != null && playableFile != null) {
            activeProject.subtitles.firstOrNull()?.text
                ?: StudioViewModel.splitNarrationIntoPanelSegments(activeProject.narrationScript, 1).firstOrNull()
                ?: activeProject.title
        } else {
            currentPreviewSlide.narration
        }
    }

    val activeStoryMood = currentPreviewSlide.mood

    val previewFrameModifier = when (selectedAspectRatio) {
        VideoAspectRatio.PORTRAIT_9_16 -> Modifier
            .fillMaxWidth(0.62f)
            .aspectRatio(9f / 16f)
        VideoAspectRatio.FACEBOOK_4_5 -> Modifier
            .fillMaxWidth(0.74f)
            .aspectRatio(4f / 5f)
        VideoAspectRatio.SQUARE_1_1 -> Modifier
            .fillMaxWidth(0.78f)
            .aspectRatio(1f)
        VideoAspectRatio.LANDSCAPE_16_9 -> Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Slim Sticky Top Bar with Generate button on the far right
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("studio_top_bar"),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surface,
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f),
                            )
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 780.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                    ) {
                        Text(
                            text = appStudioConfig.appTitle.ifBlank { "Studio Video Sejarah" },
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val defaultSubtitle = "MP4 ${selectedAspectRatio.id}" +
                            (if (animateImagesAsGif) " + GIF" else "") +
                            " • " +
                            (if (selectedBatchMode == BatchOutputMode.SEPARATE_FIVE) "$safeVideoCount Terpisah" else "Komplit") +
                            " • " +
                            (if (localConfig.economyMode) "Hemat" else "API")
                        Text(
                            text = appStudioConfig.appSubtitle.ifBlank { defaultSubtitle },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Button(
                        onClick = onGenerateClick,
                        enabled = !isGenerating && !isAccountDisabledByAdmin,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .height(36.dp)
                            .testTag("generate_video_button"),
                    ) {
                        if (isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Merakit...",
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Generate",
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 780.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
            if (isAccountDisabledByAdmin) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Akun Anda sedang dinonaktifkan sementara oleh Admin. Hubungi admin untuk mengaktifkan kembali.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            } else if (appStudioConfig.announcementText.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = appStudioConfig.announcementText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            // 1. KOTAK PERTINJAUAN VIDEO + ICON MENU CEPAT DI BAWAH PERTINJAUAN
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("preview_box"),
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Movie,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "PERTINJAUAN VIDEO",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }

                        Text(
                            text = if (activeProject != null) {
                                "${VideoTemplate.fromId(activeProject.templateId).title} • ${formatDuration(activeProject.durationMs)}"
                            } else {
                                "${selectedTemplate.title} • ${if (selectedBatchMode == BatchOutputMode.SEPARATE_FIVE) "$safeVideoCount Terpisah" else "Komplit"}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Dynamic 16:9 / 9:16 Preview Frame (without black box behind narration text!)
                    when {
                        renderProgress is RenderProgress.Running -> {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = previewFrameModifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(
                                                    MaterialTheme.colorScheme.surfaceVariant,
                                                    MaterialTheme.colorScheme.secondaryContainer,
                                                )
                                            )
                                        )
                                        .padding(14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        CircularProgressIndicator(
                                            progress = { renderProgress.progress.coerceIn(0.05f, 1f) },
                                            color = MaterialTheme.colorScheme.primary,
                                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier.size(44.dp),
                                        )
                                        Text(
                                            text = renderProgress.stageTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = renderProgress.stageDetail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        LinearProgressIndicator(
                                            progress = { renderProgress.progress.coerceIn(0f, 1f) },
                                            color = MaterialTheme.colorScheme.primary,
                                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier
                                                .fillMaxWidth(0.85f)
                                                .height(6.dp)
                                                .clip(CircleShape),
                                        )
                                        Text(
                                            text = "${(renderProgress.progress * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }

                        playableFile != null -> {
                            key(playableFile.absolutePath) {
                                Mp4PreviewPlayer(
                                    mp4File = playableFile,
                                    fallbackAspectRatio = selectedAspectRatio.ratioValue,
                                    overlayContent = {
                                        if (activeQuickTool == StudioQuickTool.TEXT) {
                                            DraggableCaptionOverlay(
                                                text = previewSampleText,
                                                fontOption = localConfig.captionFont,
                                                textShape = localConfig.captionTextShape,
                                                sizeSp = captionSizeSp,
                                                colorHex = localConfig.captionColorHex,
                                                boxStyle = localConfig.captionBoxStyle,
                                                posX = captionDragPosX,
                                                posY = captionDragPosY,
                                                isEditingHighlight = true,
                                                onDragPosition = onCaptionDragPreview,
                                                onDragEnd = onCaptionDragEnd,
                                                onSizePreview = onCaptionSizePreview,
                                                onSizeCommit = onCaptionSizeChange,
                                            )
                                        }
                                    },
                                )
                            }
                        }

                        else -> {
                            val coverImage = currentPreviewSlide.media
                            val infiniteTransition = rememberInfiniteTransition(label = "mood_gif_preview")
                            val pulseScale by infiniteTransition.animateFloat(
                                initialValue = 1.0f,
                                targetValue = if (coverImage != null && animateImagesAsGif) 1.06f else 1.0f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(durationMillis = if (activeStoryMood == StoryMood.TENSE) 900 else 2200),
                                    repeatMode = RepeatMode.Reverse,
                                ),
                                label = "gif_zoom",
                            )
                            val moodTintColor = when (activeStoryMood) {
                                StoryMood.SAD -> Color(0x331E3A5F)
                                StoryMood.HAPPY -> Color(0x28FFD26A)
                                StoryMood.EPIC -> Color(0x2EFF9A3C)
                                StoryMood.TENSE -> Color(0x334D1818)
                                StoryMood.CALM -> Color(0x1FFFF2D6)
                            }
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = previewFrameModifier
                                        .clip(RoundedCornerShape(14.dp)),
                                ) {
                                    if (coverImage != null) {
                                        AsyncImage(
                                            model = File(coverImage.localPath),
                                            contentDescription = "Pratinjau gambar adegan",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    scaleX = pulseScale
                                                    scaleY = pulseScale
                                                },
                                        )
                                        if (animateImagesAsGif) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(moodTintColor)
                                            )
                                            Surface(
                                                color = Color(0xBB16100B),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .padding(8.dp),
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Gif,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Text(
                                                        text = "Versi GIF: ${activeStoryMood.badgeText}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color.White,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        Image(
                                            painter = painterResource(id = R.drawable.img_login_hero),
                                            contentDescription = "Pratinjau studio sejarah",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }

                                    // Draggable & finger-resizable narration text directly on the preview canvas
                                    DraggableCaptionOverlay(
                                        text = previewSampleText,
                                        fontOption = localConfig.captionFont,
                                        textShape = localConfig.captionTextShape,
                                        sizeSp = captionSizeSp,
                                        colorHex = localConfig.captionColorHex,
                                        boxStyle = localConfig.captionBoxStyle,
                                        posX = captionDragPosX,
                                        posY = captionDragPosY,
                                        isEditingHighlight = activeQuickTool == StudioQuickTool.TEXT,
                                        onDragPosition = onCaptionDragPreview,
                                        onDragEnd = onCaptionDragEnd,
                                        onSizePreview = onCaptionSizePreview,
                                        onSizeCommit = onCaptionSizeChange,
                                    )
                                }
                            }
                        }
                    }

                    if (playableFile == null && renderProgress !is RenderProgress.Running && previewSlides.size >= 2) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("preview_panel_pager"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = {
                                    previewPanelIndex = if (safePanelIndex > 0) safePanelIndex - 1 else previewSlides.lastIndex
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("preview_prev_panel_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ChevronLeft,
                                    contentDescription = "Panel sebelumnya",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                text = "Panel ${safePanelIndex + 1} / ${previewSlides.size} • Narasi Tersinkron",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("preview_panel_indicator"),
                            )
                            IconButton(
                                onClick = {
                                    previewPanelIndex = (safePanelIndex + 1) % previewSlides.size
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("preview_next_panel_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = "Panel berikutnya",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }

                    Text(
                        text = "Tip: Geser teks, cubit 2 jari, atau tarik sudut ↘ dengan jari untuk atur posisi & ukuran.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    // ICON TOOLBAR TEPAT DI BAWAH PERTINJAUAN
                    StudioQuickIconToolbar(
                        activeTool = activeQuickTool,
                        safeVideoCount = safeVideoCount,
                        selectedBatchMode = selectedBatchMode,
                        importedMediaCount = importedMedia.size,
                        captionColorHex = localConfig.captionColorHex,
                        hasCustomVoiceSelected = selectedCustomVoice != null,
                        selectedAspectRatio = selectedAspectRatio,
                        selectedMusicMood = selectedMusicMood,
                        disabledTools = appStudioConfig.disabledQuickTools.toSet(),
                        onToolToggle = { tapped ->
                            activeQuickTool = if (activeQuickTool == tapped) null else tapped
                        },
                    )

                    // EXPANDABLE QUICK TOOL PANEL RIGHT UNDER THE ICONS
                    AnimatedVisibility(visible = activeQuickTool != null) {
                        val tool = activeQuickTool
                        if (tool != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("studio_quick_panel_${tool.name.lowercase()}"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    when (tool) {
                                        StudioQuickTool.VOICE -> {
                                            StudioQuickVoicePanel(
                                                selectedVoice = selectedVoice,
                                                selectedCustomVoice = selectedCustomVoice,
                                                customVoices = localConfig.customVoices,
                                                voiceGenderFilter = voiceGenderFilter,
                                                isGenerating = isGenerating,
                                                onFilterChange = { voiceGenderFilter = it },
                                                onPickCustomVoiceClick = { audioVoicePickerLauncher.launch(arrayOf("audio/*")) },
                                                onVoiceSelect = onVoiceSelect,
                                                onPreviewVoice = onPreviewVoice,
                                                onSelectCustomVoice = onSelectCustomVoice,
                                                onPreviewCustomVoice = onPreviewCustomVoice,
                                                onRemoveCustomVoice = onRemoveCustomVoice,
                                                onTestVoiceNarration = onTestVoiceNarration,
                                            )
                                        }
                                        StudioQuickTool.RATIO -> {
                                            StudioQuickAspectRatioPanel(
                                                selectedAspectRatio = selectedAspectRatio,
                                                isGenerating = isGenerating,
                                                onAspectRatioSelect = onAspectRatioSelect,
                                            )
                                        }
                                        StudioQuickTool.MUSIC -> {
                                            StudioQuickMusicPanel(
                                                selectedMusicMood = selectedMusicMood,
                                                musicVolume = musicVolume,
                                                isGenerating = isGenerating,
                                                onMusicMoodSelect = onMusicMoodSelect,
                                                onPreviewMusicMood = onPreviewMusicMood,
                                                onMusicVolumeChange = onMusicVolumeChange,
                                            )
                                        }
                                        StudioQuickTool.COUNT -> {
                                            StudioQuickCountPanel(
                                                safeVideoCount = safeVideoCount,
                                                countFieldText = countFieldText,
                                                isGenerating = isGenerating,
                                                isAssisting = isAssisting,
                                                onCountFieldChange = { countFieldText = it },
                                                onTargetVideoCountChange = onTargetVideoCountChange,
                                            )
                                        }
                                        StudioQuickTool.OUTPUT -> {
                                            StudioQuickOutputModePanel(
                                                safeVideoCount = safeVideoCount,
                                                selectedBatchMode = selectedBatchMode,
                                                isGenerating = isGenerating,
                                                onBatchModeSelect = onBatchModeSelect,
                                            )
                                        }
                                        StudioQuickTool.TEXT -> {
                                            StudioQuickTextPanel(
                                                localConfig = localConfig,
                                                activeProject = activeProject,
                                                isGenerating = isGenerating,
                                                captionSizeSp = captionSizeSp,
                                                onFontChange = onCaptionFontChange,
                                                onTextShapeChange = onCaptionTextShapeChange,
                                                onSizeChange = onCaptionSizeChange,
                                                onColorChange = onCaptionColorChange,
                                                onBoxStyleChange = onCaptionBoxStyleChange,
                                                onResetPosition = onResetCaptionPosition,
                                                onApplyStyleToActiveVideo = onApplyCaptionStyleToActiveProject,
                                            )
                                        }
                                        StudioQuickTool.GALLERY -> {
                                            StudioQuickGalleryPanel(
                                                importedMedia = importedMedia,
                                                autoSplitCollage = localConfig.autoSplitCollage,
                                                animateImagesAsGif = animateImagesAsGif,
                                                isGenerating = isGenerating,
                                                isProcessingMedia = isProcessingMedia,
                                                onToggleAutoSplitCollage = onToggleAutoSplitCollage,
                                                onToggleAnimateImagesAsGif = onToggleAnimateImagesAsGif,
                                                onPickGalleryClick = {
                                                    mediaPickerLauncher.launch(
                                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                                    )
                                                },
                                                onSendPromptToGemini = onSendPromptToGemini,
                                                onMatchMediaToStory = onMatchMediaToStory,
                                                onRemoveImportedMedia = onRemoveImportedMedia,
                                                onClearImportedMedia = onClearImportedMedia,
                                            )
                                        }
                                        StudioQuickTool.TEMPLATE -> {
                                            StudioQuickTemplatePanel(
                                                selectedTemplate = selectedTemplate,
                                                isGenerating = isGenerating,
                                                disabledTemplateIds = appStudioConfig.disabledTemplateIds.toSet(),
                                                onTemplateSelect = onTemplateSelect,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Render Completion / Error Banner
                    AnimatedVisibility(visible = renderProgress is RenderProgress.Completed) {
                        if (renderProgress is RenderProgress.Completed) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column {
                                        Text(
                                            text = renderProgress.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        if (!renderProgress.fallbackNote.isNullOrBlank()) {
                                            Text(
                                                text = renderProgress.fallbackNote,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = renderProgress is RenderProgress.Failed) {
                        if (renderProgress is RenderProgress.Failed) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = renderProgress.errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }

                    // Batch Episode Switcher (when Video Terpisah generated multiple clips)
                    if (batchProjects.size > 1 && !isGenerating) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Pilih Video Hasil (${batchProjects.size} File)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                TextButton(
                                    onClick = onDownloadAllBatch,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("download_all_batch_button"),
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Unduh Semua (${batchProjects.size})",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.testTag("batch_switcher_row"),
                            ) {
                                itemsIndexed(batchProjects, key = { idx, p -> p.id.ifBlank { "batch_$idx" } }) { idx, proj ->
                                    val isCurrent = activeProject?.id == proj.id &&
                                        activeProject.localFileName == proj.localFileName
                                    val chipLabel = when {
                                        proj.title.startsWith("[Gabungan") -> "Video Komplit"
                                        proj.title.startsWith("[") -> {
                                            val partNum = proj.title.substringAfter("[").substringBefore("/")
                                            "Video $partNum"
                                        }
                                        else -> "Video ${idx + 1}"
                                    }
                                    FilterChip(
                                        selected = isCurrent,
                                        onClick = { onSelectBatchProject(proj) },
                                        label = { Text(text = chipLabel, maxLines = 1, softWrap = false) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                        ),
                                        modifier = Modifier.testTag("batch_chip_$idx"),
                                    )
                                }
                            }
                        }
                    }

                    // Active Project Quick Actions
                    if (activeProject != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = activeProject.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = { onDownloadMp4(activeProject) },
                                    enabled = playableFile != null && !isGenerating,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1.15f)
                                        .height(48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag("download_mp4_button"),
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Download MP4",
                                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                FilledTonalButton(
                                    onClick = {
                                        activeQuickTool = if (activeQuickTool == StudioQuickTool.TEXT) null else StudioQuickTool.TEXT
                                    },
                                    enabled = !isGenerating,
                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(0.95f)
                                        .height(48.dp)
                                        .minimumInteractiveComponentSize(),
                                ) {
                                    Icon(Icons.Filled.ClosedCaption, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Edit Teks",
                                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                IconButton(
                                    onClick = { onShareMp4(activeProject) },
                                    enabled = playableFile != null && !isGenerating,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)),
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = "Bagikan MP4", tint = MaterialTheme.colorScheme.onSecondaryContainer)
                                }
                            }

                            if (activeGifFile != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    FilledTonalButton(
                                        onClick = { onDownloadGif(activeProject) },
                                        enabled = !isGenerating,
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                            .minimumInteractiveComponentSize()
                                            .testTag("download_gif_button"),
                                    ) {
                                        Icon(Icons.Filled.Gif, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Simpan Versi GIF",
                                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp),
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }

                                    IconButton(
                                        onClick = { onShareGif(activeProject) },
                                        enabled = !isGenerating,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))
                                            .testTag("share_gif_button"),
                                    ) {
                                        Icon(Icons.Filled.Share, contentDescription = "Bagikan GIF", tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. PANEL PROMPT TEXT TO VIDEO
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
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
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "PROMPT TEXT TO VIDEO",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    OutlinedTextField(
                        value = promptInput,
                        onValueChange = onPromptChange,
                        label = { Text("Tema atau Prompt Sejarah (bisa tempel banyak prompt)") },
                        placeholder = { Text("Tempel 1 tema atau banyak prompt sekaligus (Prompt 1, 2, 3...) untuk dipotong otomatis") },
                        minLines = 2,
                        maxLines = 8,
                        enabled = !isGenerating && !isAssisting,
                        trailingIcon = {
                            Surface(
                                onClick = { if (!isGenerating && !isAssisting) onGeminiAssistClick() },
                                enabled = !isGenerating && !isAssisting,
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .size(42.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("gemini_prompt_assist_button"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (isAssisting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            color = MaterialTheme.colorScheme.primary,
                                            strokeWidth = 2.2.dp,
                                        )
                                    } else {
                                        GeminiStarLogo(modifier = Modifier.size(24.dp))
                                    }
                                }
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("prompt_input"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        GeminiStarLogo(modifier = Modifier.size(14.dp))
                        Text(
                            text = "Ketuk logo Gemini untuk membuat naskah cerita otomatis.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = onGeminiAssistClick,
                            enabled = !isGenerating && !isAssisting,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("assist_script_button"),
                        ) {
                            GeminiStarLogo(modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isAssisting) "Membuat..." else "Buat Naskah",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Button(
                            onClick = onSendPromptToGemini,
                            enabled = !isGenerating,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1.15f)
                                .height(46.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("send_prompt_to_gemini_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Kirim Kolase ke Gemini",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    AnimatedVisibility(visible = detectedMultiPrompts.size >= 2) {
                        val selectedParts = detectedMultiPrompts.filter { it.isSelected }
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("multi_prompt_detected_box"),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "✂ ${detectedMultiPrompts.size} Prompt Terpotong Otomatis → ${selectedParts.size} Bagian Aktif",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.secondary,
                                        )
                                        Text(
                                            text = "Tekan Generate untuk langsung membuat Bagian 1–${selectedParts.size} berurutan.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (selectedParts.size < detectedMultiPrompts.size) {
                                        TextButton(
                                            onClick = onSelectAllMultiPromptSegments,
                                            enabled = !isGenerating,
                                            modifier = Modifier.testTag("select_all_multi_prompt_button"),
                                        ) {
                                            Text(
                                                text = "Pilih Semua",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    detectedMultiPrompts.forEachIndexed { idx, seg ->
                                        FilterChip(
                                            selected = seg.isSelected,
                                            onClick = { if (!isGenerating) onToggleMultiPromptSegment(seg.index) },
                                            enabled = !isGenerating,
                                            leadingIcon = if (seg.isSelected) {
                                                {
                                                    Icon(
                                                        imageVector = Icons.Filled.CheckCircle,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                }
                                            } else null,
                                            label = {
                                                Text(
                                                    text = "Bagian ${idx + 1}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                            },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("multi_prompt_chip_${idx + 1}"),
                                        )
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    selectedParts.forEachIndexed { orderIdx, seg ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.Top,
                                            ) {
                                                Text(
                                                    text = "Bagian ${orderIdx + 1}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                                Text(
                                                    text = seg.text,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = promptAssistState is PromptAssistState.Ready) {
                        val ready = promptAssistState as? PromptAssistState.Ready
                        if (ready != null) {
                            val draft = ready.draft
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gemini_draft_card"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${draft.scenes.size} Prompt Bersambung Gemini: ${draft.title}",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            if (draft.eraLabel.isNotBlank()) {
                                                Text(
                                                    text = draft.eraLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        Row {
                                            IconButton(
                                                onClick = onGeminiAssistClick,
                                                enabled = !isGenerating && !isAssisting,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Refresh,
                                                    contentDescription = "Buat ulang prompt Gemini",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                            IconButton(onClick = onDismissAssist) {
                                                Icon(
                                                    imageVector = Icons.Filled.Close,
                                                    contentDescription = "Tutup pratinjau naskah",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = draft.fullNarration,
                                        onValueChange = onUpdateDraftNarration,
                                        label = { Text("Naskah Narasi Gabungan (bisa diedit)") },
                                        minLines = 2,
                                        maxLines = 5,
                                        enabled = !isGenerating,
                                        modifier = Modifier.fillMaxWidth(),
                                    )

                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        draft.scenes.forEach { sc ->
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = MaterialTheme.colorScheme.surface,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Text(
                                                            text = "Prompt ${sc.index + 1}/${draft.scenes.size} • ${sc.title} (${actionLabelId(sc.characterAction)})",
                                                            style = MaterialTheme.typography.labelMedium,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.weight(1f),
                                                        )
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = MaterialTheme.colorScheme.primaryContainer,
                                                        ) {
                                                            Text(
                                                                text = sc.sceneMood.badgeText,
                                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = sc.visualPrompt,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                    )
                                                    Text(
                                                        text = "\"${sc.narrationText}\"",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontStyle = FontStyle.Italic),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = promptAssistState is PromptAssistState.Error) {
                        val err = (promptAssistState as? PromptAssistState.Error)?.message
                        if (!err.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                    }

                    val promptPresets = appStudioConfig.effectivePromptSuggestions()
                        .ifEmpty { HISTORICAL_PROMPT_SUGGESTIONS }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        promptPresets.forEach { idea ->
                            AssistChip(
                                onClick = { if (!isGenerating) onPromptChange(idea) },
                                label = { Text(text = idea, style = MaterialTheme.typography.labelMedium) },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = if (promptInput.equals(idea, ignoreCase = true)) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                ),
                            )
                        }
                    }
                }
            }

            // 3. RINGKASAN KREDIT API GABUNGAN (COMPACT CARD)
            val activeKeysCount = localConfig.activeCreditKeys.size
            val totalPoolCredits = localConfig.totalAvailableCredits
            val totalVideoPoolCredits = localConfig.totalVideoCredits
            val requiredSceneCredits = localConfig.requiredCreditsFor(safeVideoCount)
            val isPoolSufficient = localConfig.activeVideoCreditKeys.isNotEmpty() && totalVideoPoolCredits >= requiredSceneCredits
            val hasVidoGridFree = localConfig.hasZeroCreditVidoGridKey
            val isReadyForApiVideo = isPoolSufficient || hasVidoGridFree
            val statusBadgeText = when {
                localConfig.economyMode -> "Mode Hemat Aktif"
                isPoolSufficient -> "Otomatis Cukup"
                hasVidoGridFree -> "VidoGrid ${localConfig.vidogridModel.shortName} (0 Kredit OK)"
                activeKeysCount == 0 -> "Belum Ada Kunci"
                else -> "Kredit Kurang"
            }

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("credit_pool_summary_box"),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AccountBalanceWallet,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "KREDIT: ${formatStudioCredits(totalPoolCredits)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isReadyForApiVideo && !localConfig.economyMode) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                        ) {
                            Text(
                                text = statusBadgeText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isReadyForApiVideo && !localConfig.economyMode) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = onRefreshCredits,
                            enabled = !isRefreshingCredits && !isGenerating,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("refresh_studio_credits_button"),
                        ) {
                            if (isRefreshingCredits) {
                                CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isRefreshingCredits) "Mengecek..." else "Cek Saldo",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }

                        FilledTonalButton(
                            onClick = onOpenSettingsTab,
                            enabled = !isGenerating,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1.1f)
                                .height(48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("manage_credit_keys_button"),
                        ) {
                            Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Kelola Kunci",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun GeminiStarLogo(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val path = Path().apply {
            moveTo(cx, 0f)
            quadraticTo(cx, cy, w, cy)
            quadraticTo(cx, cy, cx, h)
            quadraticTo(cx, cy, 0f, cy)
            quadraticTo(cx, cy, cx, 0f)
            close()
        }
        drawPath(
            path = path,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF4E82EE),
                    Color(0xFF9B72CB),
                    Color(0xFFF2C96B),
                )
            )
        )
    }
}

private fun actionLabelId(action: CharacterAction): String = when (action) {
    CharacterAction.WALKING -> "Berjalan"
    CharacterAction.SAILING -> "Berlayar"
    CharacterAction.KNEELING -> "Bersimpuh"
    CharacterAction.BATTLE -> "Bertempur"
    CharacterAction.SPEECH -> "Berpidato"
    CharacterAction.ROYAL_COURT -> "Istana"
}

private fun formatStudioCredits(value: Double): String =
    String.format(Locale.US, "%.1f", value).removeSuffix(".0")
