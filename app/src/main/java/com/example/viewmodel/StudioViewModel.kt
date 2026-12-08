package com.example.viewmodel

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.api.script.HistoricalScriptGenerator
import com.example.api.tts.ModularNarrationTtsAdapter
import com.example.api.tts.NarrationTtsAdapter
import com.example.api.tts.ProceduralMusicSynthesizer
import com.example.api.video.SmartCollageProcessor
import com.example.api.video.VideoVisualGeneratorAdapter
import com.example.data.SettingsDataStore
import com.example.data.VideoFileStorage
import com.example.data.VideoProjectRepository
import com.example.model.AdminConfig
import com.example.model.ApiKeyCreditEntry
import com.example.model.AppStudioConfig
import com.example.model.BatchOutputMode
import com.example.model.CaptionBoxStyleOption
import com.example.model.CaptionFontOption
import com.example.model.CaptionPositionOption
import com.example.model.CaptionTextShape
import com.example.model.CharacterAction
import com.example.model.CharacterRole
import com.example.model.CustomVoiceEntry
import com.example.model.GeneratedScriptResult
import com.example.model.HistoricalScene
import com.example.model.ImportedSceneMedia
import com.example.model.IntegratedPlatform
import com.example.model.LocalApiConfig
import com.example.model.MemberAccessRecord
import com.example.model.NarrationMusicMood
import com.example.model.NarrationVoiceOption
import com.example.model.ParsedPromptSegment
import com.example.model.PromptAssistState
import com.example.model.RenderProgress
import com.example.model.SceneEnvironment
import com.example.model.StoryMood
import com.example.model.SubtitleCue
import com.example.model.TtsProviderOption
import com.example.model.UserPreferences
import com.example.model.VidoGridModelOption
import com.example.model.VideoAspectRatio
import com.example.model.VideoProject
import com.example.model.VideoProviderOption
import com.example.model.VideoTemplate
import com.example.model.parseUnifiedApiKeysInput
import com.example.render.AnimatedGifExporter
import com.example.render.Mp4RenderSpec
import com.example.render.Mp4VideoAssembler
import com.example.service.PendingGenerationJob
import com.example.service.VideoGenerationManager
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

private const val TAG = "StudioViewModel"

enum class StudioTab(val label: String) {
    VIDEO("Video"),
    GALLERY("Galeri"),
    SETTINGS("Pengaturan"),
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

class StudioViewModel(
    private val currentUserId: String,
    private val repository: VideoProjectRepository,
    private val settingsDataStore: SettingsDataStore,
    private val fileStorage: VideoFileStorage,
    private val scriptGenerator: HistoricalScriptGenerator,
    private val ttsAdapter: NarrationTtsAdapter,
    private val videoVisualAdapter: VideoVisualGeneratorAdapter,
    private val mp4Assembler: Mp4VideoAssembler,
    private val smartCollageProcessor: SmartCollageProcessor = SmartCollageProcessor(),
    private val currentUserEmail: String = "",
    private val currentUserDisplayName: String = "",
    private val appContext: Context? = null,
) : ViewModel() {

    val isSuperAdmin: Boolean = AdminConfig.isSuperAdminEmail(currentUserEmail)

    val appStudioConfig: StateFlow<AppStudioConfig> = repository.observeAppConfig()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = AppStudioConfig(),
        )

    private val currentMemberRecords: StateFlow<List<MemberAccessRecord>> =
        repository.observeCurrentMemberRecords(currentUserId, currentUserEmail)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = emptyList(),
            )

    val isAccountDisabledByAdmin: StateFlow<Boolean> = currentMemberRecords
        .map { records -> resolveIsAccountDisabled(currentUserEmail, records) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = false,
        )

    val hasProAccess: StateFlow<Boolean> = combine(appStudioConfig, currentMemberRecords) { cfg, records ->
        resolveHasProAccess(currentUserEmail, cfg, records)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = true,
    )

    val adminMembersList: StateFlow<List<MemberAccessRecord>> =
        if (isSuperAdmin) {
            repository.observeAllMembersForAdmin()
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5000L),
                    initialValue = emptyList(),
                )
        } else {
            MutableStateFlow<List<MemberAccessRecord>>(emptyList()).asStateFlow()
        }

    init {
        viewModelScope.launch {
            repository.ensureCurrentMemberRegistered(
                userId = currentUserId,
                email = currentUserEmail,
                displayName = currentUserDisplayName,
            )
        }
        viewModelScope.launch {
            seedBundledNarratorVoicesIfNeeded()
        }
        if (appContext != null) {
            VideoGenerationManager.resumeOrSyncForUser(appContext, currentUserId)
            viewModelScope.launch {
                VideoGenerationManager.renderProgressFlow(currentUserId).collect { progress ->
                    if (progress !is RenderProgress.Idle) {
                        _renderProgress.value = progress
                    }
                }
            }
            viewModelScope.launch {
                VideoGenerationManager.latestBatchFlow(currentUserId).collect { batch ->
                    if (batch.isNotEmpty()) {
                        _lastGeneratedBatch.value = batch
                    }
                }
            }
            viewModelScope.launch {
                VideoGenerationManager.activeProjectFlow(currentUserId).collect { proj ->
                    if (proj != null) {
                        _activeProject.value = proj
                    }
                }
            }
            viewModelScope.launch {
                VideoGenerationManager.statusBannerFlow(currentUserId).collect { msg ->
                    if (!msg.isNullOrBlank()) {
                        _statusBanner.value = msg
                        VideoGenerationManager.consumeStatusBanner(currentUserId)
                    }
                }
            }
        }
    }

    private suspend fun seedBundledNarratorVoicesIfNeeded() {
        val currentCfg = settingsDataStore.configFlow.first()
        val specById = fileStorage.bundledVoiceSpecs.associateBy { it.stableId }
        val normalizedExisting = currentCfg.customVoices.map { entry ->
            if (!entry.id.startsWith("bundled_salma_")) return@map entry
            val fixedPreferMale = false
            val fixedF0 = when {
                entry.medianF0Hz < 175f -> (entry.medianF0Hz * 2f).coerceIn(195f, 295f)
                entry.medianF0Hz == 265f && File(entry.audioFilePath).exists() -> {
                    val measured = ModularNarrationTtsAdapter.estimateMedianF0Hz(File(entry.audioFilePath))
                    if (measured != null && measured >= 175f) measured.coerceIn(195f, 295f) else 280.7f
                }
                else -> entry.medianF0Hz.coerceIn(195f, 295f)
            }
            entry.copy(preferMale = fixedPreferMale, medianF0Hz = fixedF0)
        }
        if (normalizedExisting != currentCfg.customVoices) {
            settingsDataStore.updateConfig(currentCfg.copy(customVoices = normalizedExisting))
        }

        val existingIds = normalizedExisting.map { it.id }.toSet()
        val alreadySeeded = settingsDataStore.isBundledVoicesSeeded()
        val allBundledPresent = fileStorage.bundledVoiceSpecs.all { spec ->
            spec.stableId in existingIds && File(fileStorage.getCustomVoicesDir(), "${spec.stableId}.wav").exists()
        }
        if (alreadySeeded && (existingIds.isNotEmpty() || allBundledPresent)) {
            return
        }

        val staged = fileStorage.stageBundledVoiceAssets(existingIds)
        if (staged.isNotEmpty()) {
            val seededVoices = withContext(Dispatchers.IO) {
                staged.mapNotNull { item ->
                    val spec = specById[item.id]
                    val conv = runCatching {
                        val durMs = ModularNarrationTtsAdapter.convertAudioFileToNormalizedWav(
                            sourceFile = item.rawTempFile,
                            outputWavFile = item.normalizedWavFile,
                        )
                        val profile = ModularNarrationTtsAdapter.analyzeVoiceAudioProfile(item.normalizedWavFile)
                        val preferMale = spec?.preferMaleDefault ?: profile.preferMale
                        val fixedF0 = if (!preferMale && profile.medianF0Hz < 175f) {
                            (profile.medianF0Hz * 2f).coerceIn(195f, 295f)
                        } else if (preferMale && profile.medianF0Hz > 180f) {
                            (profile.medianF0Hz * 0.5f).coerceIn(90f, 175f)
                        } else {
                            profile.medianF0Hz
                        }
                        CustomVoiceEntry(
                            id = item.id,
                            label = item.label,
                            audioFilePath = item.normalizedWavFile.absolutePath,
                            durationMs = durMs,
                            medianF0Hz = fixedF0,
                            preferMale = preferMale,
                            speechPaceFactor = profile.speechPaceFactor,
                            warmthScore = profile.warmthScore,
                        )
                    }.getOrNull()
                    runCatching { item.rawTempFile.delete() }
                    if (conv == null) {
                        runCatching { item.normalizedWavFile.delete() }
                    }
                    conv
                }
            }
            if (seededVoices.isNotEmpty()) {
                val latestCfg = settingsDataStore.configFlow.first()
                val latestIds = latestCfg.customVoices.map { it.id }.toSet()
                val merged = (seededVoices.filter { it.id !in latestIds } + latestCfg.customVoices).take(40)
                val preferredId = latestCfg.selectedCustomVoiceId?.takeIf { id -> merged.any { it.id == id } }
                    ?: merged.firstOrNull { it.id == "bundled_suaraku_utama" }?.id
                    ?: merged.firstOrNull()?.id
                settingsDataStore.updateConfig(
                    latestCfg.copy(
                        customVoices = merged,
                        selectedCustomVoiceId = preferredId,
                    )
                )
            }
        }
        settingsDataStore.markBundledVoicesSeeded()
    }

    val videosState: StateFlow<UiState<List<VideoProject>>> = repository.observeVideos(currentUserId)
        .map<List<VideoProject>, UiState<List<VideoProject>>> { projects ->
            if (_activeProject.value == null && projects.isNotEmpty()) {
                _activeProject.value = projects.first()
            } else if (_activeProject.value != null) {
                val activeId = _activeProject.value!!.id
                val refreshed = projects.firstOrNull { it.id == activeId }
                if (refreshed != null) {
                    _activeProject.value = refreshed
                }
            }
            UiState.Success(projects)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing videos", rootError)
            emit(UiState.Error(rootError.message ?: "Gagal memuat galeri video."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading,
        )

    val localConfig: StateFlow<LocalApiConfig> = settingsDataStore.configFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = LocalApiConfig(),
        )

    private val _selectedTab = MutableStateFlow(StudioTab.VIDEO)
    val selectedTab: StateFlow<StudioTab> = _selectedTab.asStateFlow()

    private val _promptInput = MutableStateFlow("Malin Kundang")
    val promptInput: StateFlow<String> = _promptInput.asStateFlow()

    private val _selectedTemplate = MutableStateFlow(VideoTemplate.SINEMATIK)
    val selectedTemplate: StateFlow<VideoTemplate> = _selectedTemplate.asStateFlow()

    private val _selectedVoice = MutableStateFlow<NarrationVoiceOption?>(null)
    val selectedVoice: StateFlow<NarrationVoiceOption> = combine(localConfig, _selectedVoice) { cfg, override ->
        override ?: cfg.narrationVoice
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = NarrationVoiceOption.NARATOR_WIBAWA,
    )

    private val _selectedBatchMode = MutableStateFlow<BatchOutputMode?>(null)
    val selectedBatchMode: StateFlow<BatchOutputMode> = combine(localConfig, _selectedBatchMode) { cfg, override ->
        val raw = override ?: cfg.batchOutputMode
        if (raw == BatchOutputMode.BOTH) BatchOutputMode.COMBINED_ONE else raw
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = BatchOutputMode.COMBINED_ONE,
    )

    private val _targetVideoCount = MutableStateFlow<Int?>(null)
    val targetVideoCount: StateFlow<Int> = combine(localConfig, _targetVideoCount) { cfg, override ->
        (override ?: cfg.targetVideoCount).coerceAtLeast(1)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = 5,
    )

    private val _captionDragOverride = MutableStateFlow<Pair<Float, Float>?>(null)
    val captionDragPosition: StateFlow<Pair<Float, Float>> = combine(localConfig, _captionDragOverride) { cfg, override ->
        val raw = override ?: (cfg.captionPosX to cfg.captionPosY)
        raw.first.coerceIn(0.02f, 0.98f) to raw.second.coerceIn(0.02f, 0.98f)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = 0.5f to 0.84f,
    )

    private val _captionSizeOverride = MutableStateFlow<Int?>(null)
    val captionSizeSp: StateFlow<Int> = combine(localConfig, _captionSizeOverride) { cfg, override ->
        (override ?: cfg.captionSizeSp).coerceIn(8, 32)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = 18,
    )

    private val _selectedCustomVoiceOverride = MutableStateFlow<CustomVoiceEntry?>(null)
    private val _clearedCustomVoiceOverride = MutableStateFlow(false)
    val selectedCustomVoice: StateFlow<CustomVoiceEntry?> = combine(
        localConfig,
        _selectedCustomVoiceOverride,
        _clearedCustomVoiceOverride,
    ) { cfg, override, cleared ->
        if (cleared) null else override ?: cfg.selectedCustomVoice
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = null,
    )

    private val _selectedAspectRatioOverride = MutableStateFlow<VideoAspectRatio?>(null)
    val selectedAspectRatio: StateFlow<VideoAspectRatio> = combine(localConfig, _selectedAspectRatioOverride) { cfg, override ->
        override ?: cfg.videoAspectRatio
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = VideoAspectRatio.LANDSCAPE_16_9,
    )

    private val _animateImagesAsGifOverride = MutableStateFlow<Boolean?>(null)
    val animateImagesAsGif: StateFlow<Boolean> = combine(localConfig, _animateImagesAsGifOverride) { cfg, override ->
        override ?: cfg.animateUploadedImagesAsGif
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = true,
    )

    private val _selectedMusicMoodOverride = MutableStateFlow<NarrationMusicMood?>(null)
    val selectedMusicMood: StateFlow<NarrationMusicMood> = combine(localConfig, _selectedMusicMoodOverride) { cfg, override ->
        override ?: cfg.narrationMusic
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = NarrationMusicMood.AUTO_CERITA,
    )

    private val _musicVolumeOverride = MutableStateFlow<Float?>(null)
    val musicVolume: StateFlow<Float> = combine(localConfig, _musicVolumeOverride) { cfg, override ->
        (override ?: cfg.musicVolume).coerceIn(0.05f, 0.70f)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = 0.26f,
    )

    private val _promptAssistState = MutableStateFlow<PromptAssistState>(PromptAssistState.Idle)
    val promptAssistState: StateFlow<PromptAssistState> = _promptAssistState.asStateFlow()

    private val _detectedMultiPrompts = MutableStateFlow<List<ParsedPromptSegment>>(emptyList())
    val detectedMultiPrompts: StateFlow<List<ParsedPromptSegment>> = _detectedMultiPrompts.asStateFlow()

    private val _importedMedia = MutableStateFlow<List<ImportedSceneMedia>>(emptyList())
    val importedMedia: StateFlow<List<ImportedSceneMedia>> = _importedMedia.asStateFlow()

    private val _activeProject = MutableStateFlow<VideoProject?>(null)
    val activeProject: StateFlow<VideoProject?> = _activeProject.asStateFlow()

    private val _lastGeneratedBatch = MutableStateFlow<List<VideoProject>>(emptyList())
    val lastGeneratedBatch: StateFlow<List<VideoProject>> = _lastGeneratedBatch.asStateFlow()

    private val _renderProgress = MutableStateFlow<RenderProgress>(RenderProgress.Idle)
    val renderProgress: StateFlow<RenderProgress> = _renderProgress.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isRefreshingCredits = MutableStateFlow(false)
    val isRefreshingCredits: StateFlow<Boolean> = _isRefreshingCredits.asStateFlow()

    private val _isProcessingMedia = MutableStateFlow(false)
    val isProcessingMedia: StateFlow<Boolean> = _isProcessingMedia.asStateFlow()

    private var activeGenerationJob: Job? = null
    private var assistJob: Job? = null
    private var matchJob: Job? = null

    fun selectTab(tab: StudioTab) {
        _selectedTab.value = tab
    }

    fun updatePromptInput(value: String) {
        if (value == _promptInput.value && _detectedMultiPrompts.value.isNotEmpty()) {
            return
        }
        _promptInput.value = value
        val parsed = parseMultiPromptSegments(value)
        _detectedMultiPrompts.value = parsed
        if (parsed.size >= 2) {
            _targetVideoCount.value = parsed.size.coerceAtLeast(1)
        }
        val ready = _promptAssistState.value as? PromptAssistState.Ready
        if (ready != null && value.trim() != ready.draft.enhancedPrompt.trim()) {
            _promptAssistState.value = PromptAssistState.Idle
        }
    }

    fun toggleMultiPromptSegment(index: Int) {
        val current = _detectedMultiPrompts.value
        if (current.isEmpty()) return
        val currentlySelected = current.count { it.isSelected }
        val target = current.firstOrNull { it.index == index } ?: return
        if (target.isSelected && currentlySelected <= 1) {
            _statusBanner.value = "Minimal 1 bagian prompt harus tetap dipilih."
            return
        }
        val updated = current.map { seg ->
            if (seg.index == index) seg.copy(isSelected = !seg.isSelected) else seg
        }
        _detectedMultiPrompts.value = updated
        val selectedCount = updated.count { it.isSelected }.coerceAtLeast(1)
        _targetVideoCount.value = selectedCount
        _promptAssistState.value = PromptAssistState.Idle
    }

    fun selectAllMultiPromptSegments() {
        val current = _detectedMultiPrompts.value
        if (current.isEmpty()) return
        val updated = current.map { it.copy(isSelected = true) }
        _detectedMultiPrompts.value = updated
        _targetVideoCount.value = updated.size.coerceAtLeast(1)
        _promptAssistState.value = PromptAssistState.Idle
    }

    fun updateTargetVideoCount(count: Int) {
        val safe = count.coerceAtLeast(1)
        _targetVideoCount.value = safe
        val ready = _promptAssistState.value as? PromptAssistState.Ready
        if (ready != null && ready.draft.scenes.size != safe) {
            _promptAssistState.value = PromptAssistState.Idle
        }
        viewModelScope.launch {
            settingsDataStore.updateConfig(settingsDataStore.configFlow.first().copy(targetVideoCount = safe))
        }
    }

    fun selectTemplate(template: VideoTemplate) {
        _selectedTemplate.value = template
    }

    fun selectAspectRatio(ratio: VideoAspectRatio) {
        _selectedAspectRatioOverride.value = ratio
        viewModelScope.launch {
            settingsDataStore.updateConfig(settingsDataStore.configFlow.first().copy(videoAspectRatio = ratio))
        }
    }

    fun toggleAnimateUploadedImagesAsGif(enabled: Boolean) {
        _animateImagesAsGifOverride.value = enabled
        viewModelScope.launch {
            settingsDataStore.updateConfig(settingsDataStore.configFlow.first().copy(animateUploadedImagesAsGif = enabled))
        }
    }

    fun selectMusicMood(mood: NarrationMusicMood) {
        _selectedMusicMoodOverride.value = mood
        viewModelScope.launch {
            settingsDataStore.updateConfig(settingsDataStore.configFlow.first().copy(narrationMusic = mood))
        }
    }

    fun updateMusicVolume(volume: Float) {
        val clamped = volume.coerceIn(0.05f, 0.70f)
        _musicVolumeOverride.value = clamped
        viewModelScope.launch {
            settingsDataStore.updateConfig(settingsDataStore.configFlow.first().copy(musicVolume = clamped))
        }
    }

    fun previewMusicMood(mood: NarrationMusicMood) {
        selectMusicMood(mood)
        if (mood == NarrationMusicMood.NONE) {
            ttsAdapter.stopPreview()
            _statusBanner.value = "Musik latar dinonaktifkan (hanya suara narasi)."
        } else {
            ttsAdapter.previewMusicMood(mood, musicVolume.value)
        }
    }

    fun selectVoice(voice: NarrationVoiceOption) {
        _selectedVoice.value = voice
        _selectedCustomVoiceOverride.value = null
        _clearedCustomVoiceOverride.value = true
        viewModelScope.launch {
            settingsDataStore.updateConfig(
                settingsDataStore.configFlow.first().copy(
                    narrationVoice = voice,
                    selectedCustomVoiceId = null,
                )
            )
        }
    }

    fun selectCustomVoice(entry: CustomVoiceEntry) {
        _clearedCustomVoiceOverride.value = false
        _selectedCustomVoiceOverride.value = entry
        viewModelScope.launch {
            settingsDataStore.updateConfig(
                settingsDataStore.configFlow.first().copy(selectedCustomVoiceId = entry.id)
            )
        }
    }

    fun previewCustomVoice(entry: CustomVoiceEntry) {
        selectCustomVoice(entry)
        ttsAdapter.previewCustomVoice(entry)
    }

    fun removeCustomVoice(voiceId: String) {
        if (_selectedCustomVoiceOverride.value?.id == voiceId) {
            _selectedCustomVoiceOverride.value = null
        }
        viewModelScope.launch {
            val currentCfg = settingsDataStore.configFlow.first()
            val target = currentCfg.customVoices.firstOrNull { it.id == voiceId }
            if (target != null) {
                fileStorage.deleteCustomVoiceFile(target.audioFilePath)
            }
            val remaining = currentCfg.customVoices.filterNot { it.id == voiceId }
            val nextSelectedId = if (currentCfg.selectedCustomVoiceId == voiceId) null else currentCfg.selectedCustomVoiceId
            settingsDataStore.updateConfig(
                currentCfg.copy(
                    customVoices = remaining,
                    selectedCustomVoiceId = nextSelectedId,
                )
            )
            if (target != null) {
                _statusBanner.value = "Suara kiriman \"${target.label}\" dihapus."
            }
        }
    }

    fun importCustomVoiceUris(uris: List<Uri>, fromShareIntent: Boolean = false) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val staged = fileStorage.stageCustomVoiceUris(uris)
            if (staged.isEmpty()) {
                _statusBanner.value = "Gagal membaca file audio yang dikirim."
                return@launch
            }
            val importedVoices = withContext(Dispatchers.IO) {
                val created = mutableListOf<CustomVoiceEntry>()
                staged.forEach { item ->
                    val conv = runCatching {
                        val durMs = ModularNarrationTtsAdapter.convertAudioFileToNormalizedWav(
                            sourceFile = item.rawTempFile,
                            outputWavFile = item.normalizedWavFile,
                        )
                        val profile = ModularNarrationTtsAdapter.analyzeVoiceAudioProfile(item.normalizedWavFile)
                        CustomVoiceEntry(
                            id = item.id,
                            label = item.label,
                            audioFilePath = item.normalizedWavFile.absolutePath,
                            durationMs = durMs,
                            medianF0Hz = profile.medianF0Hz,
                            preferMale = profile.preferMale,
                            speechPaceFactor = profile.speechPaceFactor,
                            warmthScore = profile.warmthScore,
                        )
                    }.getOrNull()
                    runCatching { item.rawTempFile.delete() }
                    if (conv != null) {
                        created.add(conv)
                    } else {
                        runCatching { item.normalizedWavFile.delete() }
                    }
                }
                created
            }
            if (importedVoices.isEmpty()) {
                _statusBanner.value = "Format audio tidak didukung atau file rusak."
                return@launch
            }
            val currentCfg = settingsDataStore.configFlow.first()
            val updatedList = (currentCfg.customVoices + importedVoices).takeLast(40)
            val chosen = importedVoices.first()
            _clearedCustomVoiceOverride.value = false
            _selectedCustomVoiceOverride.value = chosen
            settingsDataStore.updateConfig(
                currentCfg.copy(
                    customVoices = updatedList,
                    selectedCustomVoiceId = chosen.id,
                )
            )
            if (fromShareIntent) {
                _selectedTab.value = StudioTab.VIDEO
            }
            _statusBanner.value = if (importedVoices.size == 1) {
                val genderTag = if (chosen.preferMale) "Laki-laki" else "Perempuan"
                "1 suara kiriman (${chosen.medianF0Hz.roundToInt()} Hz • $genderTag) siap membacakan narasi!"
            } else {
                "${importedVoices.size} suara kiriman dianalisis & dipilih untuk membacakan narasi!"
            }
        }
    }

    fun selectBatchMode(mode: BatchOutputMode) {
        val safeMode = if (mode == BatchOutputMode.BOTH) BatchOutputMode.COMBINED_ONE else mode
        _selectedBatchMode.value = safeMode
        viewModelScope.launch {
            settingsDataStore.updateConfig(settingsDataStore.configFlow.first().copy(batchOutputMode = safeMode))
        }
    }

    fun updateStudioCaptionFont(font: CaptionFontOption) {
        viewModelScope.launch {
            settingsDataStore.updateConfig(settingsDataStore.configFlow.first().copy(captionFont = font))
        }
    }

    fun updateStudioCaptionTextShape(shape: CaptionTextShape) {
        viewModelScope.launch {
            settingsDataStore.updateConfig(settingsDataStore.configFlow.first().copy(captionTextShape = shape))
        }
    }

    fun updateStudioCaptionColor(colorHex: String) {
        viewModelScope.launch {
            settingsDataStore.updateConfig(settingsDataStore.configFlow.first().copy(captionColorHex = colorHex))
        }
    }

    fun updateCaptionSizePreview(sizeSp: Int) {
        _captionSizeOverride.value = sizeSp.coerceIn(8, 32)
    }

    fun updateStudioCaptionSize(sizeSp: Int) {
        val safe = sizeSp.coerceIn(8, 32)
        _captionSizeOverride.value = safe
        viewModelScope.launch {
            settingsDataStore.updateConfig(settingsDataStore.configFlow.first().copy(captionSizeSp = safe))
        }
    }

    fun updateStudioCaptionBoxStyle(boxStyle: CaptionBoxStyleOption) {
        viewModelScope.launch {
            settingsDataStore.updateConfig(settingsDataStore.configFlow.first().copy(captionBoxStyle = boxStyle))
        }
    }

    fun updateCaptionDragPositionPreview(posX: Float, posY: Float) {
        _captionDragOverride.value = posX.coerceIn(0.02f, 0.98f) to posY.coerceIn(0.02f, 0.98f)
    }

    fun commitCaptionDragPosition(posX: Float, posY: Float) {
        val clampedX = posX.coerceIn(0.02f, 0.98f)
        val clampedY = posY.coerceIn(0.02f, 0.98f)
        _captionDragOverride.value = clampedX to clampedY
        val mappedPosition = when {
            clampedY < 0.34f -> CaptionPositionOption.TOP
            clampedY > 0.66f -> CaptionPositionOption.BOTTOM
            else -> CaptionPositionOption.CENTER
        }
        viewModelScope.launch {
            settingsDataStore.updateConfig(
                settingsDataStore.configFlow.first().copy(
                    captionPosX = clampedX,
                    captionPosY = clampedY,
                    captionPosition = mappedPosition,
                )
            )
        }
    }

    fun resetCaptionDragPosition() {
        commitCaptionDragPosition(0.5f, 0.84f)
    }

    fun selectActiveProject(project: VideoProject) {
        _activeProject.value = project
        if (appContext != null) {
            VideoGenerationManager.setActiveProject(currentUserId, project)
        }
    }

    fun previewVoice(voice: NarrationVoiceOption) {
        selectVoice(voice)
        ttsAdapter.previewVoiceSample(voice)
    }

    fun testSelectedVoiceNarration() {
        val currentDraft = (_promptAssistState.value as? PromptAssistState.Ready)?.draft
        val rawPrompt = _promptInput.value.trim().ifBlank { "Malin Kundang" }
        val activeCustom = selectedCustomVoice.value
        val activeVoice = selectedVoice.value
        val effectiveConfig = localConfig.value.copy(
            narrationVoice = activeVoice,
            selectedCustomVoiceId = activeCustom?.id,
            customVoices = if (activeCustom != null && localConfig.value.customVoices.none { it.id == activeCustom.id }) {
                localConfig.value.customVoices + activeCustom
            } else {
                localConfig.value.customVoices
            },
        )
        val activeLabel = activeCustom?.label ?: activeVoice.label
        _statusBanner.value = "Menyiapkan Tes Baca dengan suara \"$activeLabel\"..."
        val sampleText = currentDraft?.scenes?.firstOrNull()?.narrationText?.takeIf { it.isNotBlank() }
            ?: "$rawPrompt. Inilah contoh pembacaan narasi menggunakan suara $activeLabel."
        ttsAdapter.testNarrationSpeech(sampleText, effectiveConfig)
    }

    fun assistPromptWithGemini() {
        if (assistJob?.isActive == true || activeGenerationJob?.isActive == true) return
        val currentRaw = _promptInput.value
        val template = _selectedTemplate.value
        val economy = localConfig.value.economyMode
        val requestedCount = targetVideoCount.value.coerceAtLeast(1)
        val currentMedia = _importedMedia.value
        val detectedParts = _detectedMultiPrompts.value
        val selectedMultiParts = if (detectedParts.size >= 2) {
            detectedParts.filter { it.isSelected }.ifEmpty { detectedParts }
        } else {
            emptyList()
        }

        assistJob = viewModelScope.launch {
            _promptAssistState.value = PromptAssistState.Loading
            val thumbs = mutableListOf<Pair<Int, Bitmap>>()
            try {
                if (selectedMultiParts.size >= 2 || (detectedParts.size >= 2 && selectedMultiParts.isNotEmpty())) {
                    val draft = buildDraftFromMultiPrompts(
                        rawPrompt = currentRaw,
                        selectedSegments = selectedMultiParts,
                        template = template,
                    )
                    _promptAssistState.value = PromptAssistState.Ready(draft)
                    if (_importedMedia.value.isNotEmpty() && draft.scenes.isNotEmpty()) {
                        val matchOutcome = runCatching {
                            smartCollageProcessor.matchMediaToStoryScenes(
                                scenes = draft.scenes,
                                media = _importedMedia.value,
                                economyMode = economy,
                            )
                        }.getOrNull()
                        if (matchOutcome != null) {
                            _importedMedia.value = matchOutcome.updatedMediaLibrary
                            _statusBanner.value = matchOutcome.summaryNote
                        }
                    } else {
                        _statusBanner.value = "${selectedMultiParts.size} prompt berhasil ditata menjadi Bagian 1–${selectedMultiParts.size}!"
                    }
                    return@launch
                }

                val imagePanelsCount = currentMedia.count { !it.isVideo }
                val effectiveSceneCount = if (imagePanelsCount >= 2) imagePanelsCount else requestedCount

                if (isMultiSentenceOrLongNarration(currentRaw) && effectiveSceneCount >= 2) {
                    val splitParts = splitNarrationIntoPanelSegments(currentRaw, effectiveSceneCount)
                    val draft = buildDraftFromTextChunks(
                        rawPrompt = currentRaw,
                        chunks = splitParts,
                        template = template,
                        sourceLabel = "narration-panel-split",
                    )
                    _promptAssistState.value = PromptAssistState.Ready(draft)
                    if (_importedMedia.value.isNotEmpty() && draft.scenes.isNotEmpty()) {
                        val matchOutcome = runCatching {
                            smartCollageProcessor.matchMediaToStoryScenes(
                                scenes = draft.scenes,
                                media = _importedMedia.value,
                                economyMode = economy,
                            )
                        }.getOrNull()
                        if (matchOutcome != null) {
                            _importedMedia.value = matchOutcome.updatedMediaLibrary
                            _statusBanner.value = matchOutcome.summaryNote
                        }
                    } else {
                        _statusBanner.value = "Narasi dibagi otomatis menjadi ${draft.scenes.size} bagian sesuai panel!"
                    }
                    return@launch
                }

                if (currentMedia.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        currentMedia.take(12).forEachIndexed { idx, media ->
                            smartCollageProcessor.loadMediaThumbnail(media, maxDim = 256)?.let { bmp ->
                                thumbs.add(idx to bmp)
                            }
                        }
                    }
                }
                val draft = scriptGenerator.assistPromptAndDraft(
                    rawPrompt = currentRaw,
                    template = template,
                    economyMode = economy,
                    sceneCount = effectiveSceneCount,
                    mediaThumbnails = thumbs,
                )
                if (draft.enhancedPrompt.isNotBlank()) {
                    _promptInput.value = draft.enhancedPrompt
                }
                _promptAssistState.value = PromptAssistState.Ready(draft)

                if (_importedMedia.value.isNotEmpty() && draft.scenes.isNotEmpty()) {
                    val matchOutcome = runCatching {
                        smartCollageProcessor.matchMediaToStoryScenes(
                            scenes = draft.scenes,
                            media = _importedMedia.value,
                            economyMode = economy,
                        )
                    }.getOrNull()
                    if (matchOutcome != null) {
                        _importedMedia.value = matchOutcome.updatedMediaLibrary
                        _statusBanner.value = matchOutcome.summaryNote
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Gemini prompt assist failed", e)
                _promptAssistState.value = PromptAssistState.Error(
                    e.localizedMessage ?: "Gagal menghubungi Gemini untuk membuat naskah otomatis."
                )
            } finally {
                thumbs.forEach { (_, bmp) -> if (!bmp.isRecycled) bmp.recycle() }
            }
        }
    }

    fun updateDraftNarration(newText: String) {
        val current = (_promptAssistState.value as? PromptAssistState.Ready)?.draft ?: return
        val totalMs = current.scenes.sumOf { it.durationMs }.coerceAtLeast(10_000L)
        val updatedCues = splitNarrationIntoCues(newText, totalMs)
        _promptAssistState.value = PromptAssistState.Ready(
            current.copy(
                fullNarration = newText,
                subtitles = updatedCues,
            )
        )
    }

    fun dismissPromptAssist() {
        _promptAssistState.value = PromptAssistState.Idle
    }

    fun toggleAutoSplitCollage(enabled: Boolean) {
        viewModelScope.launch {
            settingsDataStore.updateConfig(localConfig.value.copy(autoSplitCollage = enabled))
        }
    }

    fun importMediaUris(uris: List<Uri>, fromWhatsAppShare: Boolean = false) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isProcessingMedia.value = true
            try {
                val newlyImported = fileStorage.importMediaUris(uris)
                if (newlyImported.isEmpty()) {
                    _statusBanner.value = "Tidak dapat membaca media yang dipilih."
                    return@launch
                }

                val autoSplit = localConfig.value.autoSplitCollage
                val economy = localConfig.value.economyMode
                val expandedItems = mutableListOf<ImportedSceneMedia>()
                var collageCount = 0

                if (autoSplit) {
                    val outDir = fileStorage.getImportedMediaDir()
                    for (item in newlyImported) {
                        if (item.isVideo) {
                            expandedItems.add(item)
                        } else {
                            val splitOutcome = smartCollageProcessor.splitCollageIfNeeded(
                                rawMedia = item,
                                outputDir = outDir,
                                economyMode = economy,
                            )
                            if (splitOutcome.wasCollage && splitOutcome.detectedPanelCount >= 2) {
                                collageCount++
                                if (splitOutcome.mediaItems.none { it.localPath == item.localPath }) {
                                    runCatching { File(item.localPath).delete() }
                                }
                            }
                            expandedItems.addAll(splitOutcome.mediaItems)
                        }
                    }
                } else {
                    expandedItems.addAll(newlyImported)
                }

                var merged = _importedMedia.value + expandedItems
                val imagePanelTotal = merged.count { !it.isVideo }
                if (collageCount > 0 && _detectedMultiPrompts.value.size < 2 && imagePanelTotal >= 2) {
                    _targetVideoCount.value = imagePanelTotal
                    val existingDraft = (_promptAssistState.value as? PromptAssistState.Ready)?.draft
                    if (existingDraft != null && existingDraft.scenes.size != imagePanelTotal) {
                        _promptAssistState.value = PromptAssistState.Idle
                    }
                }

                val readyDraft = (_promptAssistState.value as? PromptAssistState.Ready)?.draft
                var matchedSummary: String? = null
                if (readyDraft != null && readyDraft.scenes.isNotEmpty() && merged.size >= 2) {
                    val matchOutcome = runCatching {
                        smartCollageProcessor.matchMediaToStoryScenes(
                            scenes = readyDraft.scenes,
                            media = merged,
                            economyMode = economy,
                        )
                    }.getOrNull()
                    if (matchOutcome != null) {
                        merged = matchOutcome.updatedMediaLibrary
                        matchedSummary = matchOutcome.summaryNote
                    }
                }

                _importedMedia.value = merged
                _selectedTab.value = StudioTab.VIDEO
                _statusBanner.value = when {
                    collageCount > 0 && matchedSummary != null ->
                        "$collageCount foto kolase dipotong menjadi ${expandedItems.size} panel & langsung dicocokkan ke alur cerita!"
                    collageCount > 0 ->
                        "$collageCount foto kolase otomatis dipotong menjadi ${expandedItems.size} panel (jumlah adegan disinkronkan: $imagePanelTotal)."
                    matchedSummary != null ->
                        "${expandedItems.size} media siap & diselaraskan dengan alur cerita (total ${merged.size})."
                    fromWhatsAppShare ->
                        "${expandedItems.size} media kiriman siap dipakai untuk adegan video."
                    else ->
                        "${expandedItems.size} media galeri ditambahkan (total ${merged.size} adegan)."
                }
            } finally {
                _isProcessingMedia.value = false
            }
        }
    }

    fun matchImportedMediaToStory() {
        if (activeGenerationJob?.isActive == true || _isProcessingMedia.value || matchJob?.isActive == true) return
        val currentMedia = _importedMedia.value
        if (currentMedia.isEmpty()) {
            _statusBanner.value = "Impor foto atau kolase terlebih dahulu untuk dicocokkan ke alur cerita."
            return
        }

        val readyDraft = (_promptAssistState.value as? PromptAssistState.Ready)?.draft
        val rawPrompt = _promptInput.value.trim()
        val template = _selectedTemplate.value
        val economy = localConfig.value.economyMode
        val count = targetVideoCount.value.coerceAtLeast(1)

        matchJob = viewModelScope.launch {
            _isProcessingMedia.value = true
            val thumbs = mutableListOf<Pair<Int, Bitmap>>()
            try {
                val scenes = if (readyDraft != null && readyDraft.scenes.isNotEmpty()) {
                    readyDraft.scenes
                } else {
                    withContext(Dispatchers.IO) {
                        currentMedia.take(12).forEachIndexed { idx, media ->
                            smartCollageProcessor.loadMediaThumbnail(media, maxDim = 256)?.let { bmp ->
                                thumbs.add(idx to bmp)
                            }
                        }
                    }
                    val draft = scriptGenerator.assistPromptAndDraft(
                        rawPrompt = rawPrompt,
                        template = template,
                        economyMode = economy,
                        sceneCount = count,
                        mediaThumbnails = thumbs,
                    )
                    if (draft.enhancedPrompt.isNotBlank() && rawPrompt.isBlank()) {
                        _promptInput.value = draft.enhancedPrompt
                    }
                    _promptAssistState.value = PromptAssistState.Ready(draft)
                    draft.scenes
                }

                val matchOutcome = smartCollageProcessor.matchMediaToStoryScenes(
                    scenes = scenes,
                    media = _importedMedia.value,
                    economyMode = economy,
                )
                _importedMedia.value = matchOutcome.updatedMediaLibrary
                _statusBanner.value = matchOutcome.summaryNote
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Story media matching failed", e)
                _statusBanner.value = "Gagal mencocokkan gambar ke alur cerita: ${e.localizedMessage ?: "coba lagi"}"
            } finally {
                thumbs.forEach { (_, bmp) -> if (!bmp.isRecycled) bmp.recycle() }
                _isProcessingMedia.value = false
            }
        }
    }

    fun removeImportedMedia(id: String) {
        val removed = _importedMedia.value.firstOrNull { it.id == id }
        _importedMedia.value = _importedMedia.value.filterNot { it.id == id }
        if (removed != null && _importedMedia.value.none { it.localPath == removed.localPath }) {
            runCatching { File(removed.localPath).delete() }
        }
    }

    fun clearImportedMedia() {
        val old = _importedMedia.value
        _importedMedia.value = emptyList()
        old.forEach { item -> runCatching { File(item.localPath).delete() } }
    }

    fun buildGeminiImagePromptText(): String {
        val draft = (_promptAssistState.value as? PromptAssistState.Ready)?.draft
        val detectedParts = _detectedMultiPrompts.value
        val selectedMultiParts = if (detectedParts.size >= 2) {
            detectedParts.filter { it.isSelected }.ifEmpty { detectedParts }
        } else {
            emptyList()
        }
        val effectiveMultiDraft = if (selectedMultiParts.isNotEmpty()) {
            buildDraftFromMultiPrompts(
                rawPrompt = _promptInput.value,
                selectedSegments = selectedMultiParts,
                template = _selectedTemplate.value,
            )
        } else {
            null
        }
        val activeDraft = when {
            draft != null && draft.scenes.isNotEmpty() -> draft
            effectiveMultiDraft != null && effectiveMultiDraft.scenes.isNotEmpty() -> effectiveMultiDraft
            else -> null
        }

        val topic = activeDraft?.title?.ifBlank { null }
            ?: _promptInput.value.trim().lines().firstOrNull()?.take(80)?.ifBlank { null }
            ?: "Kisah Sejarah Nusantara"
        val templateName = _selectedTemplate.value.title
        val ratioText = selectedAspectRatio.value.apiValue
        val moodLabel = selectedMusicMood.value.label
        val count = (activeDraft?.scenes?.size ?: targetVideoCount.value).coerceAtLeast(1)
        val (cols, rows) = computeCollageGridDimensions(count)

        val sceneLines = if (activeDraft != null && activeDraft.scenes.isNotEmpty()) {
            activeDraft.scenes.map { sc ->
                "Panel ${sc.index + 1} (${sc.sceneMood.badgeText}): ${sc.title} — ${sc.narrationText}"
            }
        } else {
            val phases = listOf(
                "Awal Kisah & Latar Tempat",
                "Pertemuan & Awal Perjalanan",
                "Ujian & Ketegangan Konflik",
                "Titik Balik & Kesedihan Mendalam",
                "Akhir Kisah & Warisan Bermakna",
            )
            (0 until count).map { idx ->
                val phase = phases[idx % phases.size]
                "Panel ${idx + 1}: Adegan $phase dari \"$topic\" dengan nuansa realistis sinematik"
            }
        }

        return buildString {
            appendLine("Buatkan 1 FOTO KOLASE REALISTIS (gaya fotografi film nyata, pencahayaan alami sinematik, tekstur kulit/kostum/alam nyata, BUKAN kartun atau animasi 3D) berbentuk grid rapi $cols kolom x $rows baris berisi total $count panel foto berurutan dari kiri ke kanan lalu atas ke bawah yang menceritakan alur cerita \"$topic\".")
            appendLine()
            appendLine("Spesifikasi Form:")
            appendLine("- Rasio per panel: $ratioText")
            appendLine("- Nuansa visual & warna: $moodLabel ($templateName)")
            appendLine("- Aturan kolase: Beri garis pemisah tipis dan lurus di antara tiap panel agar rapi dan mudah dipotong otomatis, pertahankan wajah tokoh & kostum yang konsisten di semua panel, JANGAN tampilkan teks, angka panel, subtitle, bingkai berlebihan, atau watermark apa pun di dalam gambar.")
            if (activeDraft != null && activeDraft.fullNarration.isNotBlank()) {
                appendLine("- Ringkasan Alur Cerita: ${activeDraft.fullNarration.trim()}")
            }
            appendLine()
            appendLine("Urutan Adegan per Panel Kolase:")
            sceneLines.forEach { appendLine(it) }
        }.trim()
    }

    private fun computeCollageGridDimensions(count: Int): Pair<Int, Int> = when {
        count <= 1 -> 1 to 1
        count == 2 -> 2 to 1
        count == 3 -> 3 to 1
        count == 4 -> 2 to 2
        count <= 6 -> 3 to 2
        count <= 9 -> 3 to 3
        count <= 12 -> 3 to 4
        count <= 16 -> 4 to 4
        count <= 20 -> 4 to 5
        count <= 25 -> 5 to 5
        else -> {
            val cols = kotlin.math.ceil(kotlin.math.sqrt(count.toDouble())).toInt().coerceAtLeast(5)
            val rows = kotlin.math.ceil(count.toDouble() / cols.toDouble()).toInt().coerceAtLeast(1)
            cols to rows
        }
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun openProjectInPreview(project: VideoProject) {
        _activeProject.value = project
        _selectedTemplate.value = VideoTemplate.fromId(project.templateId)
        updatePromptInput(project.prompt)
        _selectedTab.value = StudioTab.VIDEO
    }

    fun resolvePlayableFile(project: VideoProject?): File? {
        if (project == null) return null
        return fileStorage.resolveVideoFile(project.localFileName)
    }

    fun resolveGifFile(project: VideoProject?): File? {
        if (project == null) return null
        return fileStorage.resolveGifForMp4(project.localFileName)
    }

    fun downloadProjectGif(project: VideoProject) {
        if (isAccountDisabledByAdmin.value) {
            _statusBanner.value = "Akses akun Anda sedang dinonaktifkan oleh admin."
            return
        }
        executeDownloadGif(project)
    }

    private fun executeDownloadGif(project: VideoProject) {
        viewModelScope.launch {
            val res = fileStorage.exportGifToDeviceGallery(project.localFileName, project.title)
            _statusBanner.value = res.fold(
                onSuccess = { msg -> "Berhasil diunduh: $msg" },
                onFailure = { err -> "Gagal mengunduh GIF: ${err.message}" },
            )
        }
    }

    fun buildGifShareIntent(project: VideoProject): Intent? =
        fileStorage.buildGifShareIntent(project.localFileName, project.title)

    fun generateHistoricalVideo() {
        if (isAccountDisabledByAdmin.value) {
            _statusBanner.value = "Akses akun Anda sedang dinonaktifkan oleh admin."
            return
        }
        val rawPrompt = _promptInput.value.trim()
        if (rawPrompt.isBlank()) {
            _statusBanner.value = "Masukkan tema atau prompt sejarah terlebih dahulu (contoh: Malin Kundang)."
            return
        }

        if (activeGenerationJob?.isActive == true || (appContext != null && VideoGenerationManager.isJobRunning(currentUserId))) {
            return
        }

        val template = _selectedTemplate.value
        val activeVoice = selectedVoice.value
        val activeCustom = selectedCustomVoice.value
        val batchMode = selectedBatchMode.value
        val requestedCount = targetVideoCount.value.coerceAtLeast(1)
        val activeRatio = selectedAspectRatio.value
        val activeAnimateGif = animateImagesAsGif.value
        val activeMusicMood = selectedMusicMood.value
        val activeMusicVolume = musicVolume.value
        val baseCfg = localConfig.value
        val mergedCustomVoices = if (activeCustom != null && baseCfg.customVoices.none { it.id == activeCustom.id }) {
            baseCfg.customVoices + activeCustom
        } else {
            baseCfg.customVoices
        }
        val effectiveCustomId = if (_clearedCustomVoiceOverride.value) null else (activeCustom?.id ?: baseCfg.selectedCustomVoiceId)
        val config = baseCfg.copy(
            narrationVoice = activeVoice,
            customVoices = mergedCustomVoices,
            selectedCustomVoiceId = effectiveCustomId,
            batchOutputMode = batchMode,
            targetVideoCount = requestedCount,
            videoAspectRatio = activeRatio,
            animateUploadedImagesAsGif = activeAnimateGif,
            narrationMusic = activeMusicMood,
            musicVolume = activeMusicVolume,
        )
        val activeVoiceLabel = config.selectedCustomVoice?.label ?: activeVoice.label
        val readyDraft = (_promptAssistState.value as? PromptAssistState.Ready)?.draft
        val detectedMultiParts = _detectedMultiPrompts.value
        val selectedMultiParts = if (detectedMultiParts.size >= 2) {
            detectedMultiParts.filter { it.isSelected }.ifEmpty { detectedMultiParts }
        } else {
            emptyList()
        }
        val imagePanelCount = _importedMedia.value.count { !it.isVideo }
        val effectiveCount = when {
            selectedMultiParts.isNotEmpty() -> selectedMultiParts.size.coerceAtLeast(1)
            imagePanelCount >= 2 -> imagePanelCount
            else -> requestedCount
        }
        val jobId = "job_${System.currentTimeMillis()}"

        if (appContext != null) {
            ttsAdapter.stopPreview()
            val (dragX, dragY) = captionDragPosition.value
            val job = PendingGenerationJob(
                jobId = jobId,
                userId = currentUserId,
                rawPrompt = rawPrompt,
                templateId = template.id,
                batchModeId = batchMode.id,
                targetVideoCount = effectiveCount,
                aspectRatioId = activeRatio.id,
                animateImagesAsGif = activeAnimateGif,
                musicMoodId = activeMusicMood.id,
                musicVolume = activeMusicVolume,
                voiceId = activeVoice.id,
                selectedCustomVoiceId = effectiveCustomId,
                captionFontId = config.captionFont.id,
                captionPositionId = config.captionPosition.id,
                captionSizeSp = captionSizeSp.value.coerceIn(8, 32),
                captionColorHex = config.captionColorHex.ifBlank { "#FFF7E6" },
                captionBoxStyleId = config.captionBoxStyle.id,
                captionTextShapeId = config.captionTextShape.id,
                captionPosX = dragX.coerceIn(0.02f, 0.98f),
                captionPosY = dragY.coerceIn(0.02f, 0.98f),
                economyMode = config.economyMode,
                readyDraft = readyDraft,
                selectedMultiSegments = selectedMultiParts.map { it.text },
                importedMedia = _importedMedia.value,
            )
            VideoGenerationManager.enqueueAndRun(appContext, job, config)
            return
        }

        activeGenerationJob = viewModelScope.launch {
            ttsAdapter.stopPreview()
            val fallbackNotices = mutableListOf<String>()
            val workDir = fileStorage.getWorkDir(jobId)
            val epWavFiles = mutableListOf<File>()
            val combinedWavFile = File(fileStorage.getAudioCacheDir(), "${jobId}_full.wav")
            try {
                // Stage 1: Multi-Prompt / Smart Narration Split Per Collage Panel / Gemini Script
                val script: GeneratedScriptResult = if (selectedMultiParts.isNotEmpty()) {
                    if (readyDraft != null && readyDraft.scenes.size == selectedMultiParts.size) {
                        _renderProgress.value = RenderProgress.Running(
                            stageTitle = "1/4 Memakai ${selectedMultiParts.size} Bagian Prompt Siap Pakai",
                            stageDetail = "Menyusun Bagian 1–${selectedMultiParts.size} menjadi adegan berurutan...",
                            progress = 0.12f,
                        )
                        readyDraft
                    } else {
                        _renderProgress.value = RenderProgress.Running(
                            stageTitle = "1/4 Menata ${selectedMultiParts.size} Prompt ke Bagian 1–${selectedMultiParts.size}",
                            stageDetail = "Memotong setiap prompt menjadi adegan berurutan...",
                            progress = 0.12f,
                        )
                        buildDraftFromMultiPrompts(
                            rawPrompt = rawPrompt,
                            selectedSegments = selectedMultiParts,
                            template = template,
                        )
                    }
                } else if (
                    readyDraft != null &&
                    readyDraft.scenes.size == effectiveCount &&
                    (readyDraft.enhancedPrompt.trim() == rawPrompt || rawPrompt.contains(readyDraft.title, ignoreCase = true))
                ) {
                    _renderProgress.value = RenderProgress.Running(
                        stageTitle = "1/4 Memakai $effectiveCount Prompt Siap Pakai",
                        stageDetail = "Menyiapkan ${readyDraft.scenes.size} episode animasi bersambung (${readyDraft.title})...",
                        progress = 0.12f,
                    )
                    readyDraft
                } else if (isMultiSentenceOrLongNarration(rawPrompt) && effectiveCount >= 2) {
                    _renderProgress.value = RenderProgress.Running(
                        stageTitle = "1/4 Menyelaraskan Narasi ke $effectiveCount Panel",
                        stageDetail = "Memotong kalimat narasi secara otomatis mengikuti tiap panel kolase...",
                        progress = 0.12f,
                    )
                    val chunks = splitNarrationIntoPanelSegments(rawPrompt, effectiveCount)
                    buildDraftFromTextChunks(
                        rawPrompt = rawPrompt,
                        chunks = chunks,
                        template = template,
                        sourceLabel = "narration-panel-split",
                    )
                } else {
                    _renderProgress.value = RenderProgress.Running(
                        stageTitle = "1/4 Membuat $effectiveCount Prompt & Naskah Bersambung",
                        stageDetail = if (config.economyMode) {
                            "Gemini Flash-Lite menyusun $effectiveCount adegan cerita bersambung..."
                        } else {
                            "Menghubungi Gemini AI untuk merangkai $effectiveCount episode bersambung..."
                        },
                        progress = 0.10f,
                    )
                    scriptGenerator.generateScript(
                        prompt = rawPrompt,
                        template = template,
                        economyMode = config.economyMode,
                        sceneCount = effectiveCount,
                    )
                }

                val scenes = script.scenes.take(effectiveCount)
                val totalParts = scenes.size.coerceAtLeast(1)

                // Stage 2: TTS / Custom Voice Narration per Episode
                val epDurations = mutableListOf<Long>()
                val epCuesList = mutableListOf<List<SubtitleCue>>()
                val audioNotices = linkedSetOf<String>()
                var activeConfig = config

                scenes.forEachIndexed { idx, scene ->
                    val ttsFraction = 0.16f + (idx.toFloat() / totalParts.toFloat()) * 0.22f
                    _renderProgress.value = RenderProgress.Running(
                        stageTitle = "2/4 Menyiapkan Suara Bagian ${idx + 1}/$totalParts",
                        stageDetail = "Suara $activeVoiceLabel membacakan: ${scene.title}...",
                        progress = ttsFraction,
                    )
                    val epWav = File(fileStorage.getAudioCacheDir(), "${jobId}_ep${idx + 1}.wav")
                    val epTargetMs = scene.durationMs.coerceIn(4500L, 15_000L)
                    val ttsResult = ttsAdapter.synthesizeNarration(
                        text = scene.narrationText,
                        targetDurationMs = epTargetMs,
                        config = activeConfig,
                        outputWavFile = epWav,
                        sceneIndex = idx,
                    )
                    val newlyClonedId = ttsResult.newlyClonedElevenLabsVoiceId
                    val currentSelectedCustom = activeConfig.selectedCustomVoice
                    if (!newlyClonedId.isNullOrBlank() && currentSelectedCustom != null &&
                        currentSelectedCustom.elevenLabsClonedVoiceId != newlyClonedId
                    ) {
                        val updatedVoices = localConfig.value.customVoices.map { entry ->
                            if (entry.id == currentSelectedCustom.id) {
                                entry.copy(elevenLabsClonedVoiceId = newlyClonedId)
                            } else {
                                entry
                            }
                        }
                        settingsDataStore.updateConfig(localConfig.value.copy(customVoices = updatedVoices))
                        activeConfig = activeConfig.copy(customVoices = updatedVoices)
                    }
                    ttsResult.notice?.let { audioNotices.add(it) }
                    val actualDur = ttsResult.durationMs.coerceIn(4500L, 18_000L)
                    epWavFiles.add(ttsResult.wavFile)
                    epDurations.add(actualDur)
                    epCuesList.add(splitNarrationIntoCues(scene.narrationText, actualDur))
                }
                fallbackNotices.addAll(audioNotices)

                // Stage 3: Visual Scenes (Smart Collage Matching / Kartun 3D Natural / API)
                val customMedia = _importedMedia.value
                val matchOutcome = if (customMedia.isNotEmpty()) {
                    _renderProgress.value = RenderProgress.Running(
                        stageTitle = "3/4 Menyesuaikan Gambar ke Alur Cerita",
                        stageDetail = "Mencocokkan ${customMedia.size} gambar/panel ke $totalParts adegan...",
                        progress = 0.42f,
                    )
                    smartCollageProcessor.matchMediaToStoryScenes(
                        scenes = scenes,
                        media = customMedia,
                        economyMode = activeConfig.economyMode,
                    ).also { matched ->
                        _importedMedia.value = matched.updatedMediaLibrary
                    }
                } else {
                    null
                }
                _renderProgress.value = RenderProgress.Running(
                    stageTitle = "3/4 Menyiapkan Visual $totalParts Adegan Bersambung",
                    stageDetail = "Membuat $totalParts latar warna natural bergaya ${template.title}...",
                    progress = 0.44f,
                )
                val visualResult = videoVisualAdapter.prepareVisualAssets(
                    scenes = scenes,
                    template = template,
                    config = activeConfig,
                    workDir = workDir,
                    importedMedia = customMedia,
                    matchedMediaPerScene = matchOutcome?.orderedMediaPerScene,
                )
                visualResult.updatedCreditKeys?.let { updatedKeys ->
                    settingsDataStore.updateConfig(localConfig.value.copy(creditKeys = updatedKeys))
                }
                visualResult.notice?.let { fallbackNotices.add(it) }
                val durationSyncedAssets = visualResult.assets.mapIndexed { idx, asset ->
                    val actualSceneDur = epDurations.getOrElse(idx) { asset.scene.durationMs }
                    asset.copy(scene = asset.scene.copy(durationMs = actualSceneDur))
                }

                val fontOpt = config.captionFont
                val posOpt = config.captionPosition
                val boxOpt = config.captionBoxStyle
                val sizeSp = captionSizeSp.value.coerceIn(8, 32)
                val colorHex = config.captionColorHex.ifBlank { "#FFF7E6" }
                val shapeOpt = config.captionTextShape
                val (dragX, dragY) = captionDragPosition.value

                val includeSeparate = batchMode == BatchOutputMode.SEPARATE_FIVE || batchMode == BatchOutputMode.BOTH
                val includeCombined = batchMode == BatchOutputMode.COMBINED_ONE || batchMode == BatchOutputMode.BOTH
                val totalEncodeJobs = (if (includeSeparate) totalParts else 0) + (if (includeCombined) 1 else 0)
                var completedEncodeJobs = 0

                val separateProjects = mutableListOf<VideoProject>()
                var combinedProject: VideoProject? = null

                try {
                    // Render video episode terpisah bersambung
                    if (includeSeparate) {
                        for (idx in 0 until totalParts) {
                            val scene = scenes[idx]
                            val asset = durationSyncedAssets.getOrElse(idx) { durationSyncedAssets.first() }
                            val epDur = epDurations[idx]
                            val epCues = epCuesList[idx]
                            val epFileName = "kisah_${System.currentTimeMillis()}_p${idx + 1}.mp4"
                            val epMp4 = File(fileStorage.getVideosDir(), epFileName)
                            val epTitle = "[${idx + 1}/$totalParts] ${script.title} — ${scene.title}".take(150)

                            val epMoodSegments = ProceduralMusicSynthesizer.resolveSegmentsForScenes(
                                musicMood = activeConfig.narrationMusic,
                                sceneDurationsMs = listOf(epDur),
                                sceneMoods = listOf(scene.sceneMood),
                            )

                            val epSpec = Mp4RenderSpec(
                                title = epTitle,
                                eraLabel = scene.eraTag.ifBlank { script.eraLabel },
                                template = template,
                                assets = listOf(asset),
                                subtitles = epCues,
                                wavAudioFile = epWavFiles[idx],
                                totalDurationMs = epDur,
                                captionFont = fontOpt,
                                captionPosition = posOpt,
                                captionSizeSp = sizeSp,
                                captionColorHex = colorHex,
                                captionBoxStyle = boxOpt,
                                captionTextShape = shapeOpt,
                                captionPosX = dragX,
                                captionPosY = dragY,
                                aspectRatio = activeConfig.videoAspectRatio,
                                animateUploadedImagesAsGif = activeConfig.animateUploadedImagesAsGif,
                                narrationMusic = activeConfig.narrationMusic,
                                musicVolume = activeConfig.musicVolume,
                                moodAudioSegments = epMoodSegments,
                                outputMp4File = epMp4,
                            )

                            val jobIndexBase = completedEncodeJobs
                            mp4Assembler.assembleMp4(epSpec) { encodeFraction ->
                                val batchFrac = (jobIndexBase + encodeFraction) / totalEncodeJobs.coerceAtLeast(1)
                                _renderProgress.value = RenderProgress.Running(
                                    stageTitle = "4/4 Merakit Video ${idx + 1}/$totalParts",
                                    stageDetail = "${scene.title} • ${activeConfig.videoAspectRatio.id} • ${scene.sceneMood.label}...",
                                    progress = 0.48f + batchFrac * 0.44f,
                                )
                            }
                            if (activeConfig.animateUploadedImagesAsGif) {
                                withContext(Dispatchers.Default) {
                                    runCatching {
                                        AnimatedGifExporter.exportAnimatedMoodGif(
                                            assets = listOf(asset),
                                            aspectRatio = activeConfig.videoAspectRatio,
                                            outputGifFile = fileStorage.gifFileForMp4(epFileName),
                                            framesPerScene = 7,
                                            delayCs = 12,
                                        )
                                    }
                                }
                            }
                            completedEncodeJobs++

                            val savedSubtitles = compactSubtitlesForFirestore(epCues, epDur)
                            val epProject = VideoProject(
                                userId = currentUserId,
                                title = epTitle,
                                prompt = (scene.visualPrompt.ifBlank { rawPrompt }).take(500),
                                eraLabel = scene.eraTag.ifBlank { script.eraLabel },
                                templateId = template.id,
                                narrationScript = scene.narrationText.take(4000),
                                subtitles = savedSubtitles,
                                captionFont = fontOpt.id,
                                captionPosition = posOpt.id,
                                captionSizeSp = sizeSp.toLong(),
                                captionColorHex = colorHex,
                                captionBoxStyle = boxOpt.id,
                                durationMs = epDur,
                                localFileName = epFileName,
                                generationSource = script.source,
                            )
                            val savedId = repository.createVideoProject(currentUserId, epProject)
                                .getOrElse { err ->
                                    throw IllegalStateException("Episode ${idx + 1} selesai dibuat, tetapi gagal disimpan: ${err.message}")
                                }
                            separateProjects.add(epProject.copy(id = savedId))
                        }
                    }

                    // Render 1 video gabungan utuh (N adegan menjadi 1 cerita penuh)
                    if (includeCombined) {
                        combineWavsTo44100Mono(
                            wavFiles = epWavFiles,
                            durationsMs = epDurations,
                            outputWavFile = combinedWavFile,
                        )
                        val combinedDurationMs = epDurations.sum().coerceIn(6000L, 600_000L)
                        var cursorMs = 0L
                        val combinedCues = mutableListOf<SubtitleCue>()
                        epCuesList.forEachIndexed { idx, cues ->
                            val epDur = epDurations[idx]
                            cues.forEach { cue ->
                                combinedCues.add(
                                    cue.copy(
                                        startMs = cursorMs + cue.startMs,
                                        endMs = (cursorMs + cue.endMs).coerceAtMost(cursorMs + epDur),
                                    )
                                )
                            }
                            cursorMs += epDur
                        }
                        val firestoreSubtitles = compactSubtitlesForFirestore(combinedCues, combinedDurationMs)

                        val combinedFileName = "kisah_${System.currentTimeMillis()}_full.mp4"
                        val combinedMp4 = File(fileStorage.getVideosDir(), combinedFileName)
                        val combinedTitle = if (batchMode == BatchOutputMode.BOTH) {
                            "[Gabungan $totalParts Video] ${script.title}".take(150)
                        } else {
                            script.title.take(150)
                        }
                        val combinedMoodSegments = ProceduralMusicSynthesizer.resolveSegmentsForScenes(
                            musicMood = activeConfig.narrationMusic,
                            sceneDurationsMs = epDurations,
                            sceneMoods = scenes.map { it.sceneMood },
                        )

                        val fullSpec = Mp4RenderSpec(
                            title = combinedTitle,
                            eraLabel = script.eraLabel,
                            template = template,
                            assets = durationSyncedAssets,
                            subtitles = combinedCues,
                            wavAudioFile = combinedWavFile,
                            totalDurationMs = combinedDurationMs,
                            captionFont = fontOpt,
                            captionPosition = posOpt,
                            captionSizeSp = sizeSp,
                            captionColorHex = colorHex,
                            captionBoxStyle = boxOpt,
                            captionTextShape = shapeOpt,
                            captionPosX = dragX,
                            captionPosY = dragY,
                            aspectRatio = activeConfig.videoAspectRatio,
                            animateUploadedImagesAsGif = activeConfig.animateUploadedImagesAsGif,
                            narrationMusic = activeConfig.narrationMusic,
                            musicVolume = activeConfig.musicVolume,
                            moodAudioSegments = combinedMoodSegments,
                            outputMp4File = combinedMp4,
                        )

                        val jobIndexBase = completedEncodeJobs
                        mp4Assembler.assembleMp4(fullSpec) { encodeFraction ->
                            val batchFrac = (jobIndexBase + encodeFraction) / totalEncodeJobs.coerceAtLeast(1)
                            _renderProgress.value = RenderProgress.Running(
                                stageTitle = "4/4 Merakit Video Gabungan Utuh",
                                stageDetail = "Menyatukan $totalParts adegan (${activeConfig.videoAspectRatio.id}) + musik ${activeConfig.narrationMusic.label}...",
                                progress = 0.48f + batchFrac * 0.46f,
                            )
                        }
                        if (activeConfig.animateUploadedImagesAsGif) {
                            withContext(Dispatchers.Default) {
                                runCatching {
                                    AnimatedGifExporter.exportAnimatedMoodGif(
                                        assets = durationSyncedAssets,
                                        aspectRatio = activeConfig.videoAspectRatio,
                                        outputGifFile = fileStorage.gifFileForMp4(combinedFileName),
                                        framesPerScene = 5,
                                        delayCs = 12,
                                    )
                                }
                            }
                        }

                        val fullProject = VideoProject(
                            userId = currentUserId,
                            title = combinedTitle,
                            prompt = rawPrompt.take(500),
                            eraLabel = script.eraLabel,
                            templateId = template.id,
                            narrationScript = scenes.joinToString("\n\n") { it.narrationText }.take(4000),
                            subtitles = firestoreSubtitles,
                            captionFont = fontOpt.id,
                            captionPosition = posOpt.id,
                            captionSizeSp = sizeSp.toLong(),
                            captionColorHex = colorHex,
                            captionBoxStyle = boxOpt.id,
                            durationMs = combinedDurationMs,
                            localFileName = combinedFileName,
                            generationSource = script.source,
                        )
                        val savedId = repository.createVideoProject(currentUserId, fullProject)
                            .getOrElse { err ->
                                throw IllegalStateException("Video gabungan selesai dibuat, tetapi gagal disimpan: ${err.message}")
                            }
                        combinedProject = fullProject.copy(id = savedId)
                    }
                } finally {
                    visualResult.assets.forEach { asset ->
                        asset.motionFrames?.forEach { if (!it.isRecycled) it.recycle() }
                        if (!asset.bitmap.isRecycled) asset.bitmap.recycle()
                    }
                }

                val batchList = buildList {
                    combinedProject?.let { add(it) }
                    addAll(separateProjects)
                }
                _lastGeneratedBatch.value = batchList
                _activeProject.value = batchList.firstOrNull()

                val summaryMessage = when (batchMode) {
                    BatchOutputMode.BOTH ->
                        "$totalParts video bersambung + 1 video gabungan \"${script.title}\" berhasil dibuat!"
                    BatchOutputMode.SEPARATE_FIVE ->
                        "$totalParts Video Terpisah \"${script.title}\" berhasil dibuat!"
                    BatchOutputMode.COMBINED_ONE ->
                        "Video Komplit ($totalParts video jadi 1) \"${script.title}\" berhasil dibuat!"
                }
                _renderProgress.value = RenderProgress.Completed(
                    message = summaryMessage,
                    fallbackNote = fallbackNotices.takeIf { it.isNotEmpty() }?.joinToString("\n"),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Video generation failed", e)
                _renderProgress.value = RenderProgress.Failed(
                    e.localizedMessage ?: "Gagal membuat video sejarah."
                )
            } finally {
                workDir.deleteRecursively()
                epWavFiles.forEach { runCatching { it.delete() } }
                runCatching { combinedWavFile.delete() }
            }
        }
    }

    fun applyCaptionsAndRerender(
        project: VideoProject,
        updatedTitle: String,
        updatedNarration: String,
        updatedCues: List<SubtitleCue>,
        font: CaptionFontOption,
        position: CaptionPositionOption,
        sizeSp: Int,
        colorHex: String,
        boxStyle: CaptionBoxStyleOption,
        textShape: CaptionTextShape = localConfig.value.captionTextShape,
        posX: Float = captionDragPosition.value.first,
        posY: Float = captionDragPosition.value.second,
    ) {
        if (activeGenerationJob?.isActive == true || (appContext != null && VideoGenerationManager.isJobRunning(currentUserId))) return
        val clampedX = posX.coerceIn(0.02f, 0.98f)
        val clampedY = posY.coerceIn(0.02f, 0.98f)
        val safeSizeSp = sizeSp.coerceIn(8, 32)
        val activeCustom = selectedCustomVoice.value
        val baseCfg = localConfig.value
        val effectiveCustomId = if (_clearedCustomVoiceOverride.value) null else (activeCustom?.id ?: baseCfg.selectedCustomVoiceId)
        val config = baseCfg.copy(
            narrationVoice = selectedVoice.value,
            selectedCustomVoiceId = effectiveCustomId,
            captionFont = font,
            captionPosition = position,
            captionSizeSp = safeSizeSp,
            captionColorHex = colorHex,
            captionBoxStyle = boxStyle,
            captionTextShape = textShape,
            captionPosX = clampedX,
            captionPosY = clampedY,
            videoAspectRatio = selectedAspectRatio.value,
            animateUploadedImagesAsGif = animateImagesAsGif.value,
            narrationMusic = selectedMusicMood.value,
            musicVolume = musicVolume.value,
        )
        _captionDragOverride.value = clampedX to clampedY
        _captionSizeOverride.value = safeSizeSp
        viewModelScope.launch {
            settingsDataStore.updateConfig(config)
        }
        val template = VideoTemplate.fromId(project.templateId)
        val jobId = "rerender_${System.currentTimeMillis()}"

        activeGenerationJob = viewModelScope.launch {
            try {
                _renderProgress.value = RenderProgress.Running(
                    stageTitle = "Memperbarui Teks Otomatis",
                    stageDetail = "Menyelaraskan narasi & merender ulang MP4...",
                    progress = 0.18f,
                )

                val cleanNarration = updatedNarration.trim().ifBlank { project.narrationScript }
                val cleanCues = updatedCues.ifEmpty {
                    splitNarrationIntoCues(cleanNarration, project.durationMs)
                }

                val wavFile = File(fileStorage.getAudioCacheDir(), "$jobId.wav")
                val ttsResult = ttsAdapter.synthesizeNarration(
                    text = cleanNarration,
                    targetDurationMs = project.durationMs,
                    config = config,
                    outputWavFile = wavFile,
                )
                val newlyClonedId = ttsResult.newlyClonedElevenLabsVoiceId
                val selCustom = config.selectedCustomVoice
                if (!newlyClonedId.isNullOrBlank() && selCustom != null &&
                    selCustom.elevenLabsClonedVoiceId != newlyClonedId
                ) {
                    val updatedVoices = localConfig.value.customVoices.map { entry ->
                        if (entry.id == selCustom.id) entry.copy(elevenLabsClonedVoiceId = newlyClonedId) else entry
                    }
                    settingsDataStore.updateConfig(localConfig.value.copy(customVoices = updatedVoices))
                }

                val finalDurationMs = ttsResult.durationMs.coerceIn(6000L, 60_000L)
                val syncedCues = recalibrateSubtitles(cleanCues, finalDurationMs)

                val scenes = syncedCues.mapIndexed { idx, cue ->
                    val dur = (cue.endMs - cue.startMs).coerceAtLeast(1500L)
                    HistoricalScene(
                        index = idx,
                        title = updatedTitle.ifBlank { project.title },
                        visualPrompt = project.prompt,
                        narrationText = cue.text,
                        eraTag = project.eraLabel,
                        durationMs = dur,
                        sceneMood = com.example.model.StoryMood.inferFromTextAndAction(
                            title = updatedTitle.ifBlank { project.title },
                            visualPrompt = project.prompt,
                            narrationText = cue.text,
                        ),
                    )
                }

                val workDir = fileStorage.getWorkDir(jobId)
                val visualResult = videoVisualAdapter.prepareVisualAssets(
                    scenes = scenes,
                    template = template,
                    config = config.copy(economyMode = true), // Reuse fast historical visual renderer on caption edit
                    workDir = workDir,
                )

                val newFileName = "kisah_${System.currentTimeMillis()}.mp4"
                val outputMp4 = File(fileStorage.getVideosDir(), newFileName)
                val rerenderMoodSegments = ProceduralMusicSynthesizer.resolveSegmentsForScenes(
                    musicMood = config.narrationMusic,
                    sceneDurationsMs = scenes.map { it.durationMs },
                    sceneMoods = scenes.map { it.sceneMood },
                )

                val spec = Mp4RenderSpec(
                    title = updatedTitle.ifBlank { project.title },
                    eraLabel = project.eraLabel,
                    template = template,
                    assets = visualResult.assets,
                    subtitles = syncedCues,
                    wavAudioFile = ttsResult.wavFile,
                    totalDurationMs = finalDurationMs,
                    captionFont = font,
                    captionPosition = position,
                    captionSizeSp = sizeSp,
                    captionColorHex = colorHex,
                    captionBoxStyle = boxStyle,
                    captionTextShape = textShape,
                    captionPosX = clampedX,
                    captionPosY = clampedY,
                    aspectRatio = config.videoAspectRatio,
                    animateUploadedImagesAsGif = config.animateUploadedImagesAsGif,
                    narrationMusic = config.narrationMusic,
                    musicVolume = config.musicVolume,
                    moodAudioSegments = rerenderMoodSegments,
                    outputMp4File = outputMp4,
                )

                mp4Assembler.assembleMp4(spec) { p ->
                    _renderProgress.value = RenderProgress.Running(
                        stageTitle = "Merender Ulang MP4 + Subtitle",
                        stageDetail = "Menerapkan gaya ${font.label} (${position.label})...",
                        progress = 0.30f + p * 0.65f,
                    )
                }
                if (config.animateUploadedImagesAsGif && visualResult.assets.isNotEmpty()) {
                    withContext(Dispatchers.Default) {
                        runCatching {
                            AnimatedGifExporter.exportAnimatedMoodGif(
                                assets = visualResult.assets,
                                aspectRatio = config.videoAspectRatio,
                                outputGifFile = fileStorage.gifFileForMp4(newFileName),
                                framesPerScene = 5,
                                delayCs = 12,
                            )
                        }
                    }
                }

                visualResult.assets.forEach { it.bitmap.recycle() }
                workDir.deleteRecursively()

                val oldFileName = project.localFileName
                val updatedProject = project.copy(
                    title = updatedTitle.trim().take(150).ifBlank { project.title },
                    narrationScript = cleanNarration,
                    subtitles = syncedCues,
                    captionFont = font.id,
                    captionPosition = position.id,
                    captionSizeSp = sizeSp.toLong(),
                    captionColorHex = colorHex,
                    captionBoxStyle = boxStyle.id,
                    durationMs = finalDurationMs,
                    localFileName = newFileName,
                )

                if (project.id.isNotBlank()) {
                    val res = repository.updateVideoProject(currentUserId, project.id, updatedProject)
                    if (res.isFailure) {
                        _statusBanner.value = "MP4 diperbarui lokal, gagal sinkronisasi cloud: ${res.exceptionOrNull()?.message}"
                    }
                }
                if (oldFileName.isNotBlank() && oldFileName != newFileName) {
                    fileStorage.deleteLocalVideo(oldFileName)
                }

                _activeProject.value = updatedProject
                _renderProgress.value = RenderProgress.Completed(
                    message = "Teks Otomatis diterapkan & MP4 berhasil dirender ulang!"
                )
                _selectedTab.value = StudioTab.VIDEO
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Caption rerender failed", e)
                _renderProgress.value = RenderProgress.Failed(
                    e.localizedMessage ?: "Gagal merender ulang subtitle MP4."
                )
            }
        }
    }

    fun downloadProjectMp4(project: VideoProject) {
        if (isAccountDisabledByAdmin.value) {
            _statusBanner.value = "Akses akun Anda sedang dinonaktifkan oleh admin."
            return
        }
        executeDownloadMp4(project)
    }

    private fun executeDownloadMp4(project: VideoProject) {
        viewModelScope.launch {
            val res = fileStorage.exportToDeviceGallery(project.localFileName, project.title)
            _statusBanner.value = res.fold(
                onSuccess = { msg -> "Berhasil diunduh: $msg" },
                onFailure = { err -> "Gagal mengunduh MP4: ${err.message}" },
            )
        }
    }

    fun downloadAllBatchProjects() {
        val list = _lastGeneratedBatch.value
        if (list.isEmpty()) return
        if (isAccountDisabledByAdmin.value) {
            _statusBanner.value = "Akses akun Anda sedang dinonaktifkan oleh admin."
            return
        }
        executeDownloadBatchMp4(list)
    }

    private fun executeDownloadBatchMp4(list: List<VideoProject>) {
        viewModelScope.launch {
            var successCount = 0
            list.forEach { proj ->
                val res = fileStorage.exportToDeviceGallery(proj.localFileName, proj.title)
                if (res.isSuccess) successCount++
            }
            _statusBanner.value = if (successCount == list.size) {
                "Semua $successCount video MP4 disimpan ke folder Movies/KisahLayar."
            } else {
                "$successCount dari ${list.size} video berhasil diunduh ke Galeri."
            }
        }
    }

    fun saveAdminAppConfig(updatedConfig: AppStudioConfig) {
        if (!isSuperAdmin) return
        viewModelScope.launch {
            val res = repository.saveAppConfig(updatedConfig.copy(proGateEnabled = false, qrisImageBase64 = ""))
            _statusBanner.value = res.fold(
                onSuccess = { "Pengaturan aplikasi admin berhasil disimpan & diterapkan ke semua pengguna." },
                onFailure = { err -> "Gagal menyimpan konfigurasi admin: ${err.message}" },
            )
        }
    }

    fun resetAdminAppConfig() {
        if (!isSuperAdmin) return
        viewModelScope.launch {
            val res = repository.resetAppConfig()
            _statusBanner.value = res.fold(
                onSuccess = { "Konfigurasi aplikasi dikembalikan ke setelan awal." },
                onFailure = { err -> "Gagal mereset konfigurasi: ${err.message}" },
            )
        }
    }

    fun addOrUpdateAdminMember(
        email: String,
        displayName: String,
        accountEnabled: Boolean,
        note: String,
    ) {
        if (!isSuperAdmin) return
        val norm = AdminConfig.normalizeEmail(email)
        if (!norm.contains("@") || norm.length < 4) {
            _statusBanner.value = "Masukkan alamat email anggota yang valid."
            return
        }
        viewModelScope.launch {
            val existing = adminMembersList.value.firstOrNull {
                AdminConfig.normalizeEmail(it.email) == norm
            }
            val record = (existing ?: MemberAccessRecord(email = norm)).copy(
                email = norm,
                displayName = displayName.trim().ifBlank { existing?.displayName ?: norm.substringBefore('@') },
                proActive = AdminConfig.isSuperAdminEmail(norm) || (existing?.proActive == true),
                accountEnabled = if (AdminConfig.isSuperAdminEmail(norm)) true else accountEnabled,
                note = note.trim(),
            )
            val res = repository.adminUpsertMember(record)
            _statusBanner.value = res.fold(
                onSuccess = { "Data anggota $norm disimpan." },
                onFailure = { err -> "Gagal menyimpan anggota: ${err.message}" },
            )
        }
    }

    fun toggleAdminMemberEnabled(member: MemberAccessRecord) {
        if (!isSuperAdmin) return
        if (AdminConfig.isSuperAdminEmail(member.email)) {
            _statusBanner.value = "Akun admin utama tidak dapat dinonaktifkan."
            return
        }
        viewModelScope.launch {
            val updated = member.copy(accountEnabled = !member.accountEnabled)
            val res = repository.adminUpsertMember(updated)
            _statusBanner.value = res.fold(
                onSuccess = {
                    val status = if (updated.accountEnabled) "ON (Aktif)" else "OFF (Nonaktif)"
                    "Anggota ${member.email} disetel $status."
                },
                onFailure = { err -> "Gagal mengubah status ON/OFF anggota: ${err.message}" },
            )
        }
    }

    fun deleteAdminMember(member: MemberAccessRecord) {
        if (!isSuperAdmin) return
        if (AdminConfig.isSuperAdminEmail(member.email)) {
            _statusBanner.value = "Akun admin utama tidak dapat dihapus."
            return
        }
        viewModelScope.launch {
            val res = repository.adminDeleteMember(member.id)
            _statusBanner.value = res.fold(
                onSuccess = { "Anggota ${member.email} dihapus." },
                onFailure = { err -> "Gagal menghapus anggota: ${err.message}" },
            )
        }
    }

    fun buildShareIntent(project: VideoProject): Intent? =
        fileStorage.buildShareIntent(project.localFileName, project.title)

    fun deleteProject(project: VideoProject) {
        viewModelScope.launch {
            fileStorage.deleteLocalVideo(project.localFileName)
            if (project.id.isNotBlank()) {
                val res = repository.deleteVideoProject(currentUserId, project.id)
                if (res.isFailure) {
                    _statusBanner.value = "Gagal menghapus dari cloud: ${res.exceptionOrNull()?.message}"
                    return@launch
                }
            }
            _lastGeneratedBatch.value = _lastGeneratedBatch.value.filterNot { it.id == project.id }
            if (_activeProject.value?.id == project.id) {
                _activeProject.value = _lastGeneratedBatch.value.firstOrNull()
            }
            if (appContext != null) {
                VideoGenerationManager.removeProjectFromBatch(currentUserId, project.id)
            }
            _statusBanner.value = "Video \"${project.title}\" dihapus."
        }
    }

    fun saveSettings(newConfig: LocalApiConfig) {
        viewModelScope.launch {
            _selectedVoice.value = newConfig.narrationVoice
            settingsDataStore.updateConfig(newConfig)
            _selectedTemplate.value = VideoTemplate.fromId(newConfig.defaultTemplateId)
            val cloudVideoProvider = when (newConfig.videoProvider) {
                VideoProviderOption.VIDOGRID_API,
                VideoProviderOption.KIE_AI -> VideoProviderOption.LUMA_COMPATIBLE.id
                else -> newConfig.videoProvider.id
            }
            val cloudPrefs = UserPreferences(
                userId = currentUserId,
                economyMode = newConfig.economyMode,
                defaultTemplateId = newConfig.defaultTemplateId,
                ttsProvider = newConfig.ttsProvider.id,
                videoProvider = cloudVideoProvider,
                captionFont = newConfig.captionFont.id,
                captionPosition = newConfig.captionPosition.id,
            )
            val res = repository.savePreferences(currentUserId, cloudPrefs)
            _statusBanner.value = if (res.isSuccess) {
                "Pengaturan API, Mode Hemat & Template tersimpan."
            } else {
                "Tersimpan di perangkat (sinkronisasi cloud tertunda: ${res.exceptionOrNull()?.message})."
            }
        }
    }

    fun addUnifiedApiKeys(
        rawInput: String,
        platformOverride: IntegratedPlatform? = null,
        manualCredits: Double? = null,
        customEndpoint: String = "",
    ) {
        val parsed = parseUnifiedApiKeysInput(
            rawInput = rawInput,
            selectedPlatformOverride = platformOverride,
            defaultManualCredits = manualCredits,
        )
        if (parsed.isEmpty()) {
            _statusBanner.value = "Masukkan minimal 1 API Key pada kolom kunci."
            return
        }
        viewModelScope.launch {
            val currentCfg = localConfig.value
            val existingKeys = currentCfg.creditKeys.map { it.apiKey.trim() }.toSet()
            val freshItems = parsed.filterNot { it.apiKey in existingKeys }
            if (freshItems.isEmpty()) {
                _statusBanner.value = "Semua API Key tersebut sudah ada di daftar kunci aktif."
                return@launch
            }

            _isRefreshingCredits.value = true
            val newEntries = mutableListOf<ApiKeyCreditEntry>()
            var syncedCount = 0
            try {
                freshItems.forEachIndexed { idx, item ->
                    val plat = item.platform
                    val resolvedEndpoint = customEndpoint.trim().ifBlank { plat.defaultEndpoint }
                    val fallbackCredits = item.manualCredits
                        ?: if (plat == IntegratedPlatform.VIDOGRID) 0.0 else 0.0
                    var resolvedCredits = fallbackCredits
                    var syncedAt = 0L

                    if (plat.supportsLiveBalanceSync) {
                        videoVisualAdapter.fetchPlatformCreditBalance(plat, item.apiKey)
                            .onSuccess { live ->
                                resolvedCredits = live
                                syncedAt = System.currentTimeMillis()
                                syncedCount++
                            }
                    }

                    val countIdx = currentCfg.creditKeys.size + newEntries.size + 1
                    val entryLabel = if (!item.label.isNullOrBlank()) {
                        "${plat.shortLabel} (${item.label}) #$countIdx"
                    } else {
                        "${plat.shortLabel} #$countIdx"
                    }

                    newEntries.add(
                        ApiKeyCreditEntry(
                            id = "key_${System.currentTimeMillis()}_$idx",
                            label = entryLabel,
                            provider = plat.videoProvider ?: VideoProviderOption.KIE_AI,
                            apiKey = item.apiKey,
                            endpoint = resolvedEndpoint,
                            credits = resolvedCredits,
                            isActive = true,
                            lastSyncedAtMs = syncedAt,
                            platformId = plat.id,
                        )
                    )
                }
            } finally {
                _isRefreshingCredits.value = false
            }

            val updatedList = currentCfg.creditKeys + newEntries
            val updatedCfg = syncLegacyProvidersFromPool(currentCfg.copy(creditKeys = updatedList))
            settingsDataStore.updateConfig(updatedCfg)

            val totalStr = formatCreditCount(updatedCfg.totalAvailableCredits)
            _statusBanner.value = "${newEntries.size} kunci platform ditambahkan" +
                (if (syncedCount > 0) " ($syncedCount saldo tersinkron)" else "") +
                ". Total gabungan semua kredit: $totalStr kredit."
        }
    }

    fun addCreditKey(
        label: String,
        provider: VideoProviderOption,
        apiKey: String,
        manualCredits: Double,
        endpoint: String = provider.defaultEndpoint,
    ) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            _statusBanner.value = "Masukkan API Key terlebih dahulu."
            return
        }
        viewModelScope.launch {
            val currentCfg = localConfig.value
            val plat = IntegratedPlatform.fromVideoProvider(provider)
            val cleanEndpoint = endpoint.trim().ifBlank { provider.defaultEndpoint }
            val cleanLabel = label.trim().ifBlank { "${plat.shortLabel} #${currentCfg.creditKeys.size + 1}" }

            var resolvedCredits = manualCredits.coerceAtLeast(0.0)
            var syncedAt = 0L
            var syncWarning: String? = null

            if (plat.supportsLiveBalanceSync) {
                _isRefreshingCredits.value = true
                try {
                    videoVisualAdapter.fetchPlatformCreditBalance(plat, cleanKey)
                        .onSuccess { live ->
                            resolvedCredits = live
                            syncedAt = System.currentTimeMillis()
                        }.onFailure { err ->
                            syncWarning = err.message
                        }
                } finally {
                    _isRefreshingCredits.value = false
                }
            }

            val entry = ApiKeyCreditEntry(
                id = "key_${System.currentTimeMillis()}",
                label = cleanLabel,
                provider = provider,
                apiKey = cleanKey,
                endpoint = cleanEndpoint,
                credits = resolvedCredits,
                isActive = true,
                lastSyncedAtMs = syncedAt,
                platformId = plat.id,
            )

            val updatedCfg = syncLegacyProvidersFromPool(
                currentCfg.copy(creditKeys = currentCfg.creditKeys + entry)
            )
            settingsDataStore.updateConfig(updatedCfg)

            val creditStr = formatCreditCount(resolvedCredits)
            _statusBanner.value = if (provider == VideoProviderOption.VIDOGRID_API && resolvedCredits <= 0.0) {
                "Kunci \"$cleanLabel\" ditambahkan (0 kredit — tetap aktif untuk mode ${currentCfg.vidogridModel.shortName})."
            } else if (syncWarning == null) {
                "Kunci \"$cleanLabel\" ditambahkan ($creditStr kredit). Total semua kunci: ${formatCreditCount(updatedCfg.totalAvailableCredits)} kredit."
            } else {
                "Kunci \"$cleanLabel\" disimpan ($creditStr kredit manual; cek saldo: $syncWarning)."
            }
        }
    }

    fun saveTtsKey(
        provider: TtsProviderOption,
        apiKey: String,
        endpoint: String,
    ) {
        val plat = IntegratedPlatform.fromTtsProvider(provider) ?: return
        addUnifiedApiKeys(
            rawInput = apiKey,
            platformOverride = plat,
            manualCredits = null,
            customEndpoint = endpoint,
        )
    }

    fun toggleTtsKeyActive(preferredProvider: TtsProviderOption) {
        viewModelScope.launch {
            val current = localConfig.value
            val nextProvider = if (current.ttsProvider == TtsProviderOption.ANDROID_NATIVE) {
                if (preferredProvider == TtsProviderOption.ANDROID_NATIVE) TtsProviderOption.ELEVENLABS else preferredProvider
            } else {
                TtsProviderOption.ANDROID_NATIVE
            }
            settingsDataStore.updateConfig(current.copy(ttsProvider = nextProvider))
        }
    }

    fun clearTtsKey() {
        viewModelScope.launch {
            val updated = localConfig.value.copy(
                ttsProvider = TtsProviderOption.ANDROID_NATIVE,
                ttsApiKey = "",
                ttsEndpoint = "",
            )
            settingsDataStore.updateConfig(updated)
            _statusBanner.value = "Kunci TTS dihapus; kembali ke TTS perangkat Android gratis."
        }
    }

    fun updateVidoGridModel(model: VidoGridModelOption) {
        viewModelScope.launch {
            settingsDataStore.updateConfig(localConfig.value.copy(vidogridModel = model))
        }
    }

    fun toggleCreditKeyActive(keyId: String) {
        viewModelScope.launch {
            val currentCfg = localConfig.value
            val updated = currentCfg.creditKeys.map { entry ->
                if (entry.id == keyId) entry.copy(isActive = !entry.isActive) else entry
            }
            settingsDataStore.updateConfig(syncLegacyProvidersFromPool(currentCfg.copy(creditKeys = updated)))
        }
    }

    fun removeCreditKey(keyId: String) {
        viewModelScope.launch {
            val currentCfg = localConfig.value
            val target = currentCfg.creditKeys.firstOrNull { it.id == keyId }
            val updated = currentCfg.creditKeys.filterNot { it.id == keyId }
            settingsDataStore.updateConfig(syncLegacyProvidersFromPool(currentCfg.copy(creditKeys = updated)))
            if (target != null) {
                _statusBanner.value = "Kunci \"${target.label}\" dihapus. Total gabungan: ${formatCreditCount(updated.filter { it.isActive }.sumOf { it.credits })} kredit."
            }
        }
    }

    fun updateCreditsPerScene(costPerScene: Double) {
        viewModelScope.launch {
            val sanitized = costPerScene.coerceIn(1.0, 200.0)
            settingsDataStore.updateConfig(localConfig.value.copy(creditsPerScene = sanitized))
        }
    }

    fun refreshAllCreditBalances() {
        if (_isRefreshingCredits.value) return
        viewModelScope.launch {
            val currentCfg = localConfig.value
            if (currentCfg.creditKeys.isEmpty()) {
                _statusBanner.value = "Belum ada kunci API di kolom kunci. Tempel kunci platform Anda di Pengaturan."
                return@launch
            }
            val syncIndices = currentCfg.creditKeys.indices.filter { idx ->
                val e = currentCfg.creditKeys[idx]
                e.apiKey.isNotBlank() && e.platform.supportsLiveBalanceSync
            }
            if (syncIndices.isEmpty()) {
                _statusBanner.value = "Total gabungan semua kredit aktif: ${formatCreditCount(currentCfg.totalAvailableCredits)} kredit."
                return@launch
            }
            _isRefreshingCredits.value = true
            try {
                val mutableList = currentCfg.creditKeys.toMutableList()
                var successCount = 0
                var lastErr: String? = null
                for (idx in syncIndices) {
                    val entry = mutableList[idx]
                    videoVisualAdapter.fetchPlatformCreditBalance(entry.platform, entry.apiKey)
                        .onSuccess { liveCredits ->
                            mutableList[idx] = entry.copy(
                                credits = liveCredits,
                                lastSyncedAtMs = System.currentTimeMillis(),
                            )
                            successCount++
                        }
                        .onFailure { err ->
                            lastErr = err.message
                        }
                }
                val updatedCfg = syncLegacyProvidersFromPool(currentCfg.copy(creditKeys = mutableList))
                settingsDataStore.updateConfig(updatedCfg)
                val totalStr = formatCreditCount(updatedCfg.totalAvailableCredits)
                _statusBanner.value = if (successCount > 0) {
                    "$successCount kunci disinkronkan. Total gabungan semua platform: $totalStr kredit."
                } else {
                    "Gagal cek saldo (${lastErr ?: "periksa koneksi/key"}). Total gabungan tersimpan: $totalStr kredit."
                }
            } finally {
                _isRefreshingCredits.value = false
            }
        }
    }

    private fun syncLegacyProvidersFromPool(cfg: LocalApiConfig): LocalApiConfig {
        val activeVideo = cfg.activeVideoCreditKeys.firstOrNull()
        val activeTts = cfg.activeTtsCreditKeys.maxByOrNull { it.credits }
        return cfg.copy(
            videoProvider = activeVideo?.provider ?: VideoProviderOption.FALLBACK_CANVAS,
            videoApiKey = activeVideo?.apiKey.orEmpty(),
            videoEndpoint = activeVideo?.endpoint.orEmpty(),
            ttsProvider = activeTts?.platform?.ttsProvider ?: if (cfg.creditKeys.any { it.isTtsPlatform }) TtsProviderOption.ANDROID_NATIVE else cfg.ttsProvider,
            ttsApiKey = activeTts?.apiKey ?: if (cfg.creditKeys.any { it.isTtsPlatform }) "" else cfg.ttsApiKey,
            ttsEndpoint = activeTts?.endpoint ?: if (cfg.creditKeys.any { it.isTtsPlatform }) "" else cfg.ttsEndpoint,
        )
    }

    private fun formatCreditCount(value: Double): String =
        java.lang.String.format(java.util.Locale.US, "%.1f", value).removeSuffix(".0")

    fun splitNarrationIntoCues(narration: String, totalDurationMs: Long): List<SubtitleCue> =
        Companion.splitNarrationIntoCues(narration, totalDurationMs)

    override fun onCleared() {
        super.onCleared()
        ttsAdapter.stopPreview()
    }

    companion object {
        fun splitNarrationIntoCues(narration: String, totalDurationMs: Long): List<SubtitleCue> {
            val rawSentences = narration.split(Regex("(?<=[.!?])\\s+|\\n+"))
                .map { it.trim() }
                .filter { it.isNotBlank() }
            val lines = if (rawSentences.isEmpty()) {
                listOf(narration.trim().ifBlank { "Kisah sejarah Nusantara." })
            } else {
                rawSentences
            }
            val sliceMs = (totalDurationMs / lines.size).coerceAtLeast(1500L)
            return lines.mapIndexed { idx, line ->
                val start = idx * sliceMs
                val end = if (idx == lines.lastIndex) totalDurationMs.coerceAtLeast(start + 1500L) else (idx + 1) * sliceMs
                SubtitleCue(startMs = start, endMs = end, text = line.take(300))
            }
        }

        internal fun compactSubtitlesForFirestore(cues: List<SubtitleCue>, totalDurationMs: Long): List<SubtitleCue> {
            if (cues.size <= 30) {
                return cues.map { it.copy(text = it.text.take(300)) }
            }
            val sampled = (0 until 30).map { i ->
                val srcIdx = ((i.toDouble() * cues.size) / 30.0)
                    .toInt()
                    .coerceIn(0, cues.lastIndex)
                cues[srcIdx].copy(text = cues[srcIdx].text.take(300))
            }
            return recalibrateSubtitles(sampled, totalDurationMs)
        }

        internal fun recalibrateSubtitles(cues: List<SubtitleCue>, totalDurationMs: Long): List<SubtitleCue> {
            if (cues.isEmpty()) return emptyList()
            val oldTotal = cues.maxOf { it.endMs }.coerceAtLeast(1000L)
            return cues.mapIndexed { idx, cue ->
                val start = (cue.startMs * totalDurationMs) / oldTotal
                val end = if (idx == cues.lastIndex) {
                    totalDurationMs
                } else {
                    ((cue.endMs * totalDurationMs) / oldTotal).coerceAtLeast(start + 400L)
                }
                cue.copy(startMs = start, endMs = end)
            }
        }

        internal fun combineWavsTo44100Mono(
            wavFiles: List<File>,
            durationsMs: List<Long>,
            outputWavFile: File,
        ) {
            val targetRate = 44100
            val outStream = ByteArrayOutputStream()
            wavFiles.forEachIndexed { idx, wavFile ->
                val targetDurMs = durationsMs.getOrElse(idx) { 5000L }.coerceAtLeast(1000L)
                val targetCount = ((targetDurMs * targetRate) / 1000L).toInt().coerceAtLeast(targetRate)
                val resampled = ShortArray(targetCount)

                if (wavFile.exists() && wavFile.length() > 44L) {
                    runCatching {
                        val bytes = wavFile.readBytes()
                        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                        val channels = bb.getShort(22).toInt().coerceIn(1, 2)
                        val srcRate = bb.getInt(24).coerceIn(8000, 96000)

                        var dataOffset = 44
                        var dataSize = (bytes.size - 44).coerceAtLeast(0)
                        var pos = 12
                        while (pos + 8 <= bytes.size) {
                            val chunkId = String(bytes, pos, 4)
                            val chunkSize = bb.getInt(pos + 4).coerceAtLeast(0)
                            if (chunkId == "data") {
                                dataOffset = pos + 8
                                dataSize = chunkSize.coerceAtMost(bytes.size - dataOffset)
                                break
                            }
                            pos += 8 + chunkSize
                        }

                        val srcFrameCount = dataSize / (2 * channels)
                        if (srcFrameCount > 0) {
                            val srcMono = ShortArray(srcFrameCount)
                            for (i in 0 until srcFrameCount) {
                                val byteIdx = dataOffset + i * 2 * channels
                                if (byteIdx + 1 < bytes.size) {
                                    srcMono[i] = bb.getShort(byteIdx)
                                }
                            }
                            val ratio = srcRate.toDouble() / targetRate.toDouble()
                            val copyCount = ((srcFrameCount.toDouble() / ratio).toInt()).coerceAtMost(targetCount)
                            for (i in 0 until copyCount) {
                                val srcPos = i * ratio
                                val i0 = srcPos.toInt().coerceIn(0, srcFrameCount - 1)
                                val i1 = (i0 + 1).coerceIn(0, srcFrameCount - 1)
                                val frac = srcPos - i0
                                val sample = srcMono[i0] * (1.0 - frac) + srcMono[i1] * frac
                                resampled[i] = sample.roundToInt()
                                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                                    .toShort()
                            }
                        }
                    }
                }

                val chunkBytes = ByteArray(resampled.size * 2)
                val outBb = ByteBuffer.wrap(chunkBytes).order(ByteOrder.LITTLE_ENDIAN)
                for (sample in resampled) {
                    outBb.putShort(sample)
                }
                outStream.write(chunkBytes)
            }

            ModularNarrationTtsAdapter.writePcm16Wav(
                outputFile = outputWavFile,
                pcmData = outStream.toByteArray(),
                sampleRate = targetRate,
                channels = 1,
            )
        }

        internal fun buildDraftFromMultiPrompts(
            rawPrompt: String,
            selectedSegments: List<ParsedPromptSegment>,
            template: VideoTemplate,
        ): GeneratedScriptResult = buildDraftFromTextChunks(
            rawPrompt = rawPrompt,
            chunks = selectedSegments.map { it.text },
            template = template,
            sourceLabel = "multi-prompt-auto",
        )

        internal fun buildDraftFromTextChunks(
            rawPrompt: String,
            chunks: List<String>,
            template: VideoTemplate,
            sourceLabel: String,
        ): GeneratedScriptResult {
            val safeChunks = chunks.map { it.trim() }.filter { it.isNotBlank() }.ifEmpty {
                listOf(rawPrompt.trim().ifBlank { "Kisah Sejarah Nusantara" })
            }
            val firstHeadline = cleanPromptHeadline(safeChunks.firstOrNull().orEmpty(), 0)
            val mainTitle = if (firstHeadline.length >= 6) firstHeadline else "Kisah ${safeChunks.size} Bagian"
            val scenes = safeChunks.mapIndexed { idx, promptBody ->
                val role = inferRoleFromPrompt(promptBody)
                val env = inferEnvFromPrompt(promptBody, idx)
                val action = inferActionFromPrompt(promptBody, idx)
                val mood = StoryMood.inferFromTextAndAction(
                    title = "",
                    visualPrompt = promptBody,
                    narrationText = promptBody,
                    action = action,
                    env = env,
                )
                val wordCount = promptBody.split(Regex("\\s+")).count { it.isNotBlank() }
                val durMs = ((wordCount / 2.35) * 1000.0).toLong().coerceIn(4_500L, 14_000L)
                HistoricalScene(
                    index = idx,
                    title = "Bagian ${idx + 1}: ${cleanPromptHeadline(promptBody, idx)}",
                    visualPrompt = promptBody,
                    narrationText = promptBody,
                    eraTag = "${template.title} • Bagian ${idx + 1}/${safeChunks.size}",
                    durationMs = durMs,
                    characterRole = role,
                    characterAction = action,
                    sceneEnvironment = env,
                    sceneMood = mood,
                )
            }
            val fullNarration = scenes.joinToString(" ") { it.narrationText }
            val totalDur = scenes.sumOf { it.durationMs }.coerceAtLeast(5_000L)
            return GeneratedScriptResult(
                title = mainTitle.take(64),
                eraLabel = "${scenes.size} Panel Narasi Tersinkron",
                fullNarration = fullNarration,
                scenes = scenes,
                subtitles = splitNarrationIntoCues(fullNarration, totalDur),
                source = sourceLabel,
                enhancedPrompt = rawPrompt.trim(),
            )
        }

        private fun cleanPromptHeadline(text: String, index: Int): String {
            val cleaned = text
                .replace(Regex("^[#*\\s\"']+"), "")
                .replace(Regex("[*]+$"), "")
                .trim()
            if (cleaned.isBlank()) return "Adegan ${index + 1}"
            val beforeSep = cleaned.split(Regex("[:.\\n—–]"), limit = 2).firstOrNull().orEmpty().trim()
            val words = (if (beforeSep.length in 6..44) beforeSep else cleaned)
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }
                .take(5)
                .joinToString(" ")
            return words.take(40).ifBlank { "Adegan ${index + 1}" }
        }

        private fun inferRoleFromPrompt(text: String): CharacterRole {
            val lower = text.lowercase()
            return when {
                listOf("raja", "ratu", "sultan", "patih", "maharaja", "istana", "keraton", "putri").any { it in lower } ->
                    CharacterRole.KING_QUEEN
                listOf("prajurit", "perang", "pedang", "keris", "tombak", "pasukan", "pahlawan", "pejuang").any { it in lower } ->
                    CharacterRole.WARRIOR
                listOf("ibu", "nenek", "tetua", "orang tua", "bunda").any { it in lower } ->
                    CharacterRole.MOTHER_ELDER
                listOf("kapal", "laut", "layar", "pelaut", "malin", "dermaga", "samudra").any { it in lower } ->
                    CharacterRole.MALIN_SAILOR
                else -> CharacterRole.TRAVELER
            }
        }

        private fun inferEnvFromPrompt(text: String, index: Int): SceneEnvironment {
            val lower = text.lowercase()
            return when {
                listOf("samudra", "ombak", "laut lepas", "kapal berlayar", "tengah laut").any { it in lower } ->
                    SceneEnvironment.OCEAN
                listOf("pelabuhan", "dermaga", "pantai", "pesisir").any { it in lower } ->
                    SceneEnvironment.HARBOR
                listOf("istana", "kerajaan", "keraton", "singgasana", "benteng", "candi").any { it in lower } ->
                    SceneEnvironment.KINGDOM
                listOf("hutan", "gunung", "rimba", "lembah", "sungai").any { it in lower } ->
                    SceneEnvironment.FOREST
                listOf("desa", "kampung", "pasar", "rumah", "gubuk").any { it in lower } ->
                    SceneEnvironment.VILLAGE
                else -> SceneEnvironment.entries[index % SceneEnvironment.entries.size]
            }
        }

        private fun inferActionFromPrompt(text: String, index: Int): CharacterAction {
            val lower = text.lowercase()
            return when {
                listOf("perang", "bertarung", "serang", "pedang", "badai", "gempur", "marah", "konflik").any { it in lower } ->
                    CharacterAction.BATTLE
                listOf("berlayar", "kapal", "mendayung", "mengarungi", "berangkat").any { it in lower } ->
                    CharacterAction.SAILING
                listOf("berlutut", "menangis", "sujud", "menyesal", "duka", "doa", "batu", "terkutuk").any { it in lower } ->
                    CharacterAction.KNEELING
                listOf("sumpah", "pidato", "berkata", "berseru", "pengumuman", "deklarasi").any { it in lower } ->
                    CharacterAction.SPEECH
                listOf("istana", "singgasana", "kerajaan", "upacara", "mahkota", "agung").any { it in lower } ->
                    CharacterAction.ROYAL_COURT
                else -> CharacterAction.entries[index % CharacterAction.entries.size]
            }
        }

        private val LABELED_LINE_REGEX = Regex(
            """^\s*(?:[#*•>\-\s]*)?(?:\*{1,2})?(?:prompt|bagian|adegan|panel|scene|part|episode|video|segmen|clip)\s*#?\s*\d+\b(?:\s*\*{1,2})?(?:\s*[:.)\-–—]\s*|\s*$)?(.*)$""",
            RegexOption.IGNORE_CASE,
        )
        private val INLINE_LABELED_REGEX = Regex(
            """(?:^|\s)(?:\*{1,2})?(?:prompt|bagian|adegan|panel|scene|part|episode|video|segmen|clip)\s*#?\s*\d+(?:\s*\*{1,2})?\s*[:)\-–—]\s*""",
            RegexOption.IGNORE_CASE,
        )
        private val NUMBERED_LINE_REGEX = Regex(
            """^\s*(?:[#*•>\-\s]*)?(?:\*{1,2})?(\d{1,2})(?:\*{1,2})?\s*[.):\-–—]\s*(?:\*{1,2})?(.+)$"""
        )
        private val INLINE_NUMBERED_REGEX = Regex(
            """(?:^|\s)(?:\*{1,2})?(\d{1,2})\.\s+(?=[A-Za-z0-9"'(\*])"""
        )
        private val DIVIDER_LINE_REGEX = Regex("""^\s*([-=*_])\1{2,}\s*$""")
        private val BULLET_LINE_REGEX = Regex("""^\s*(?:[-*•])\s+(.+)$""")

        fun parseMultiPromptSegments(rawInput: String): List<ParsedPromptSegment> {
            val normalized = rawInput.replace("\r\n", "\n").replace("\r", "\n").trim()
            if (normalized.isBlank()) return emptyList()

            val lines = normalized.lines()

            // 1A. Labeled multi-line headers (e.g. Prompt 1:, **Bagian 2:**, Scene 3 -)
            run {
                val chunks = mutableListOf<String>()
                var current: StringBuilder? = null
                var markerCount = 0
                for (line in lines) {
                    val trimmed = line.trim()
                    val match = LABELED_LINE_REGEX.matchEntire(line)
                    if (match != null) {
                        markerCount++
                        current?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let { chunks.add(it) }
                        val rest = match.groupValues[1]
                            .replace(Regex("""^\*+\s*"""), "")
                            .trim()
                        current = StringBuilder(rest)
                    } else if (current != null) {
                        if (trimmed.isNotEmpty()) {
                            if (current.isNotEmpty()) current.append(" ")
                            current.append(trimmed)
                        }
                    }
                }
                current?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let { chunks.add(it) }
                if (markerCount >= 2 && chunks.size >= 2) {
                    return finalizeParsedSegments(chunks)
                }
            }

            // 1B. Inline labeled markers in unbroken paragraph (e.g. "Prompt 1: ... Prompt 2: ... Prompt 3: ...")
            run {
                val matches = INLINE_LABELED_REGEX.findAll(normalized).toList()
                if (matches.size >= 2) {
                    val chunks = mutableListOf<String>()
                    for (i in matches.indices) {
                        val contentStart = matches[i].range.last + 1
                        val contentEnd = if (i + 1 < matches.size) matches[i + 1].range.first else normalized.length
                        if (contentEnd > contentStart) {
                            val slice = normalized.substring(contentStart, contentEnd)
                                .replace(Regex("""^\*+|\*+$"""), "")
                                .replace(Regex("""\s+"""), " ")
                                .trim()
                            if (slice.length >= 6) chunks.add(slice)
                        }
                    }
                    if (chunks.size >= 2) {
                        return finalizeParsedSegments(chunks)
                    }
                }
            }

            // 2A. Numbered list per line (1. ..., 2) ..., **3.** ...)
            run {
                val chunks = mutableListOf<String>()
                var current: StringBuilder? = null
                var itemCount = 0
                for (line in lines) {
                    val trimmed = line.trim()
                    val match = NUMBERED_LINE_REGEX.matchEntire(line)
                    val num = match?.groupValues?.getOrNull(1)?.toIntOrNull()
                    if (match != null && num != null && num >= 1) {
                        itemCount++
                        current?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let { chunks.add(it) }
                        val body = match.groupValues[2]
                            .replace(Regex("""^\*+\s*"""), "")
                            .trim()
                        current = StringBuilder(body)
                    } else if (current != null && trimmed.isNotEmpty()) {
                        if (current.isNotEmpty()) current.append(" ")
                        current.append(trimmed)
                    }
                }
                current?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let { chunks.add(it) }
                if (itemCount >= 2 && chunks.size >= 2) {
                    return finalizeParsedSegments(chunks)
                }
            }

            // 2B. Inline sequential numbered prompts (e.g. "1. Pertama... 2. Kedua... 3. Ketiga...")
            run {
                val matches = INLINE_NUMBERED_REGEX.findAll(normalized).toList()
                val seqMatches = mutableListOf<MatchResult>()
                var expected = 1
                for (m in matches) {
                    val n = m.groupValues[1].toIntOrNull()
                    if (n == expected) {
                        seqMatches.add(m)
                        expected++
                    }
                }
                if (seqMatches.size >= 2) {
                    val chunks = mutableListOf<String>()
                    for (i in seqMatches.indices) {
                        val contentStart = seqMatches[i].range.last + 1
                        val contentEnd = if (i + 1 < seqMatches.size) seqMatches[i + 1].range.first else normalized.length
                        if (contentEnd > contentStart) {
                            val slice = normalized.substring(contentStart, contentEnd)
                                .replace(Regex("""\s+"""), " ")
                                .trim()
                            if (slice.length >= 10) chunks.add(slice)
                        }
                    }
                    if (chunks.size >= 2) {
                        return finalizeParsedSegments(chunks)
                    }
                }
            }

            // 3. Explicit divider lines (---, ===, ***)
            if (lines.any { DIVIDER_LINE_REGEX.matches(it) }) {
                val chunks = mutableListOf<String>()
                val buf = StringBuilder()
                for (line in lines) {
                    if (DIVIDER_LINE_REGEX.matches(line)) {
                        val s = buf.toString().replace(Regex("""\s+"""), " ").trim()
                        if (s.length >= 8) chunks.add(s)
                        buf.clear()
                    } else if (line.isNotBlank()) {
                        if (buf.isNotEmpty()) buf.append(" ")
                        buf.append(line.trim())
                    }
                }
                val tail = buf.toString().replace(Regex("""\s+"""), " ").trim()
                if (tail.length >= 8) chunks.add(tail)
                if (chunks.size >= 2) {
                    return finalizeParsedSegments(chunks)
                }
            }

            // 4. Bullet list (- ..., * ..., • ...)
            run {
                val chunks = mutableListOf<String>()
                var current: StringBuilder? = null
                var bulletCount = 0
                for (line in lines) {
                    val match = BULLET_LINE_REGEX.matchEntire(line)
                    if (match != null) {
                        bulletCount++
                        current?.toString()?.trim()?.takeIf { it.length >= 10 }?.let { chunks.add(it) }
                        current = StringBuilder(match.groupValues[1].trim())
                    } else if (current != null && line.isNotBlank()) {
                        current.append(" ").append(line.trim())
                    }
                }
                current?.toString()?.trim()?.takeIf { it.length >= 10 }?.let { chunks.add(it) }
                if (bulletCount >= 2 && chunks.size >= 2) {
                    return finalizeParsedSegments(chunks)
                }
            }

            // 5. Blank-line separated multi-paragraph prompts
            run {
                val paragraphs = normalized.split(Regex("""\n\s*\n+"""))
                    .map { it.replace(Regex("""\s+"""), " ").trim() }
                    .filter { it.length >= 15 }
                if (paragraphs.size >= 2) {
                    return finalizeParsedSegments(paragraphs)
                }
            }

            // 6. Distinct single-newline prompts (each line is a full sentence/prompt)
            run {
                val nonEmpty = lines.map { it.trim() }.filter { it.isNotEmpty() }
                val minLen = if (nonEmpty.size >= 3) 20 else 28
                val allDistinctSentences = nonEmpty.size >= 2 &&
                    nonEmpty.all { line ->
                        line.length >= minLen && line.first().let { it.isUpperCase() || it.isDigit() || it == '"' || it == '\'' }
                    }
                if (allDistinctSentences) {
                    return finalizeParsedSegments(nonEmpty)
                }
            }

            return emptyList()
        }

        private fun finalizeParsedSegments(rawChunks: List<String>): List<ParsedPromptSegment> =
            rawChunks
                .map {
                    it.replace(Regex("""^\*{1,2}|\*{1,2}$"""), "")
                        .replace(Regex("""\s+"""), " ")
                        .trim()
                }
                .filter { it.length >= 6 }
                .mapIndexed { idx, text ->
                    ParsedPromptSegment(
                        index = idx,
                        text = text,
                        mood = StoryMood.inferFromTextAndAction(
                            title = "",
                            visualPrompt = text,
                            narrationText = text,
                        ),
                        isSelected = true,
                    )
                }

        fun isMultiSentenceOrLongNarration(rawText: String): Boolean {
            val clean = rawText.replace(Regex("""\s+"""), " ").trim()
            if (clean.isBlank()) return false
            val sentences = clean.split(Regex("""(?<=[.!?])\s+|\n+"""))
                .map { it.trim() }
                .filter { it.isNotBlank() }
            if (sentences.size >= 2) return true
            return clean.split(" ").count { it.isNotBlank() } >= 14
        }

        fun splitNarrationIntoPanelSegments(rawText: String, targetCount: Int): List<String> {
            val safeTarget = targetCount.coerceAtLeast(1)
            val clean = rawText.replace("\r\n", "\n").replace("\r", "\n").trim()
            if (clean.isBlank()) return List(safeTarget) { "" }
            if (safeTarget == 1) return listOf(clean.replace(Regex("""\s+"""), " "))

            val multi = parseMultiPromptSegments(clean)
            if (multi.size >= 2) {
                val segTexts = multi.map { it.text }
                if (segTexts.size == safeTarget) return segTexts
                if (segTexts.size > safeTarget) {
                    return groupUnitsChronologically(segTexts, safeTarget)
                }
            }

            var units = clean.split(Regex("""(?<=[.!?])\s+|\n+"""))
                .map { it.replace(Regex("""\s+"""), " ").trim() }
                .filter { it.isNotBlank() }

            if (units.size < safeTarget) {
                val expanded = mutableListOf<String>()
                for (u in units) {
                    val wordCount = u.split(" ").count { it.isNotBlank() }
                    if (wordCount >= 7) {
                        val clauses = u.split(Regex("""(?<=[,;—–:])\s+"""))
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                        if (clauses.size >= 2) expanded.addAll(clauses) else expanded.add(u)
                    } else {
                        expanded.add(u)
                    }
                }
                units = expanded
            }

            if (units.size >= safeTarget) {
                return groupUnitsChronologically(units, safeTarget)
            }

            val words = clean.split(Regex("""\s+""")).filter { it.isNotBlank() }
            if (words.size >= safeTarget) {
                return (0 until safeTarget).map { i ->
                    val start = (i * words.size) / safeTarget
                    val end = ((i + 1) * words.size) / safeTarget
                    words.subList(start, end.coerceAtLeast(start + 1)).joinToString(" ")
                }
            }

            return (0 until safeTarget).map { i ->
                if (words.isEmpty()) "" else words[i.coerceAtMost(words.lastIndex)]
            }
        }

        private fun groupUnitsChronologically(units: List<String>, targetCount: Int): List<String> {
            if (units.size <= targetCount) return units
            val totalWeight = units.sumOf { it.length.coerceAtLeast(1) }.toDouble()
            val result = mutableListOf<String>()
            var cursor = 0
            for (bucketIdx in 0 until targetCount) {
                val remainingBuckets = targetCount - bucketIdx
                if (bucketIdx == targetCount - 1) {
                    result.add(units.subList(cursor, units.size).joinToString(" "))
                    break
                }
                val remainingUnits = units.size - cursor
                val maxTake = (remainingUnits - remainingBuckets + 1).coerceAtLeast(1)
                val targetEndWeight = ((bucketIdx + 1).toDouble() / targetCount.toDouble()) * totalWeight
                val buf = mutableListOf<String>()
                while (cursor < units.size && buf.size < maxTake) {
                    buf.add(units[cursor])
                    cursor++
                    val consumedWeight = units.subList(0, cursor).sumOf { it.length.coerceAtLeast(1) }.toDouble()
                    if (consumedWeight >= targetEndWeight && (units.size - cursor) >= remainingBuckets - 1) {
                        break
                    }
                }
                result.add(buf.joinToString(" "))
            }
            return result
        }

        fun resolveIsAccountDisabled(
            userEmail: String?,
            memberRecords: List<MemberAccessRecord>,
        ): Boolean {
            if (AdminConfig.isSuperAdminEmail(userEmail)) return false
            return memberRecords.any { !it.accountEnabled }
        }

        fun resolveHasProAccess(
            userEmail: String?,
            appConfig: AppStudioConfig,
            memberRecords: List<MemberAccessRecord>,
        ): Boolean {
            if (AdminConfig.isSuperAdminEmail(userEmail)) return true
            return !memberRecords.any { !it.accountEnabled }
        }
    }
}
