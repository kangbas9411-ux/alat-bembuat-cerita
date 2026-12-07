package com.example.service

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.R
import com.example.api.script.GeminiHistoricalScriptGenerator
import com.example.api.tts.ModularNarrationTtsAdapter
import com.example.api.tts.ProceduralMusicSynthesizer
import com.example.api.video.ModularVideoVisualAdapter
import com.example.api.video.SmartCollageProcessor
import com.example.data.SettingsDataStore
import com.example.data.VideoFileStorage
import com.example.data.VideoProjectRepository
import com.example.model.BatchOutputMode
import com.example.model.GeneratedScriptResult
import com.example.model.LocalApiConfig
import com.example.model.RenderProgress
import com.example.model.SubtitleCue
import com.example.model.VideoProject
import com.example.render.AnimatedGifExporter
import com.example.render.Mp4RenderSpec
import com.example.render.Mp4VideoAssembler
import com.example.viewmodel.StudioViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "VideoGenerationManager"

object VideoGenerationManager {
    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val runningJobs = ConcurrentHashMap<String, Job>()
    private val progressFlows = ConcurrentHashMap<String, MutableStateFlow<RenderProgress>>()
    private val activeProjectFlows = ConcurrentHashMap<String, MutableStateFlow<VideoProject?>>()
    private val latestBatchFlows = ConcurrentHashMap<String, MutableStateFlow<List<VideoProject>>>()
    private val statusBannerFlows = ConcurrentHashMap<String, MutableStateFlow<String?>>()

    private val _anyJobRunning = MutableStateFlow(false)
    val anyJobRunning: StateFlow<Boolean> = _anyJobRunning.asStateFlow()

    private val _foregroundNotice = MutableStateFlow("Memproses pembuatan video sejarah...")
    val foregroundNotice: StateFlow<String> = _foregroundNotice.asStateFlow()

    private val _foregroundFraction = MutableStateFlow(0.05f)
    val foregroundFraction: StateFlow<Float> = _foregroundFraction.asStateFlow()

    private val _completionNotificationText = MutableStateFlow<String?>(null)
    val completionNotificationText: StateFlow<String?> = _completionNotificationText.asStateFlow()

    fun renderProgressFlow(userId: String): StateFlow<RenderProgress> =
        mutableProgressFlow(userId).asStateFlow()

    fun activeProjectFlow(userId: String): StateFlow<VideoProject?> =
        mutableActiveProjectFlow(userId).asStateFlow()

    fun latestBatchFlow(userId: String): StateFlow<List<VideoProject>> =
        mutableLatestBatchFlow(userId).asStateFlow()

    fun statusBannerFlow(userId: String): StateFlow<String?> =
        mutableStatusFlow(userId).asStateFlow()

    fun consumeStatusBanner(userId: String) {
        mutableStatusFlow(userId).value = null
    }

    fun consumeCompletionNotification() {
        _completionNotificationText.value = null
    }

    fun isJobRunning(userId: String): Boolean = runningJobs[userId]?.isActive == true

    fun setActiveProject(userId: String, project: VideoProject?) {
        mutableActiveProjectFlow(userId).value = project
    }

    fun removeProjectFromBatch(userId: String, projectId: String) {
        val batchFlow = mutableLatestBatchFlow(userId)
        val filtered = batchFlow.value.filterNot { it.id == projectId }
        batchFlow.value = filtered
        val activeFlow = mutableActiveProjectFlow(userId)
        if (activeFlow.value?.id == projectId) {
            activeFlow.value = filtered.firstOrNull()
        }
    }

    private fun mutableProgressFlow(userId: String): MutableStateFlow<RenderProgress> =
        progressFlows.getOrPut(userId) { MutableStateFlow(RenderProgress.Idle) }

    private fun mutableActiveProjectFlow(userId: String): MutableStateFlow<VideoProject?> =
        activeProjectFlows.getOrPut(userId) { MutableStateFlow(null) }

    private fun mutableLatestBatchFlow(userId: String): MutableStateFlow<List<VideoProject>> =
        latestBatchFlows.getOrPut(userId) { MutableStateFlow(emptyList()) }

    private fun mutableStatusFlow(userId: String): MutableStateFlow<String?> =
        statusBannerFlows.getOrPut(userId) { MutableStateFlow(null) }

    fun enqueueAndRun(
        appContext: Context,
        job: PendingGenerationJob,
        config: LocalApiConfig,
    ) {
        if (runningJobs[job.userId]?.isActive == true) return
        val ctx = appContext.applicationContext
        val store = PendingGenerationStore(ctx)
        store.savePendingJob(job)

        publishProgress(
            userId = job.userId,
            progress = RenderProgress.Running(
                stageTitle = "1/4 Menyiapkan Proses Latar Belakang",
                stageDetail = "Video tetap diproses meski Anda keluar dari aplikasi...",
                progress = 0.05f,
            ),
        )
        launchJobWorker(ctx, job, config, store)
    }

    fun resumeOrSyncForUser(appContext: Context, userId: String) {
        if (userId.isBlank()) return
        val ctx = appContext.applicationContext
        managerScope.launch {
            val store = PendingGenerationStore(ctx)
            val savedBatch = store.loadLatestBatch(userId)
            if (savedBatch.isNotEmpty() && mutableLatestBatchFlow(userId).value.isEmpty()) {
                mutableLatestBatchFlow(userId).value = savedBatch
                if (mutableActiveProjectFlow(userId).value == null) {
                    mutableActiveProjectFlow(userId).value = savedBatch.firstOrNull()
                }
            }

            syncPendingDeliveriesInternal(ctx, userId, store)

            if (runningJobs[userId]?.isActive != true) {
                val pendingJob = store.loadPendingJob(userId)
                if (pendingJob != null) {
                    val baseConfig = SettingsDataStore(ctx).configFlow.first()
                    val mergedConfig = baseConfig.copy(
                        narrationVoice = pendingJob.resolveVoice(),
                        selectedCustomVoiceId = pendingJob.selectedCustomVoiceId ?: baseConfig.selectedCustomVoiceId,
                        batchOutputMode = pendingJob.resolveBatchMode(),
                        targetVideoCount = pendingJob.targetVideoCount.coerceAtLeast(1),
                        videoAspectRatio = pendingJob.resolveAspectRatio(),
                        animateUploadedImagesAsGif = pendingJob.animateImagesAsGif,
                        narrationMusic = pendingJob.resolveMusicMood(),
                        musicVolume = pendingJob.musicVolume.coerceIn(0.05f, 0.70f),
                        captionFont = pendingJob.resolveCaptionFont(),
                        captionPosition = pendingJob.resolveCaptionPosition(),
                        captionSizeSp = pendingJob.captionSizeSp.coerceIn(8, 32),
                        captionColorHex = pendingJob.captionColorHex,
                        captionBoxStyle = pendingJob.resolveCaptionBoxStyle(),
                        captionTextShape = pendingJob.resolveCaptionTextShape(),
                        captionPosX = pendingJob.captionPosX.coerceIn(0.02f, 0.98f),
                        captionPosY = pendingJob.captionPosY.coerceIn(0.02f, 0.98f),
                        economyMode = pendingJob.economyMode,
                    )
                    publishProgress(
                        userId = userId,
                        progress = RenderProgress.Running(
                            stageTitle = "Melanjutkan Pembuatan Video",
                            stageDetail = "Menyelesaikan video yang sempat tertunda di latar belakang...",
                            progress = 0.08f,
                        ),
                    )
                    launchJobWorker(ctx, pendingJob, mergedConfig, store)
                }
            }
        }
    }

    private fun launchJobWorker(
        ctx: Context,
        job: PendingGenerationJob,
        config: LocalApiConfig,
        store: PendingGenerationStore,
    ) {
        startForegroundServiceSafe(ctx, job.userId)
        val launched = managerScope.launch {
            _anyJobRunning.value = true
            try {
                executePipeline(ctx, job, config, store)
            } finally {
                runningJobs.remove(job.userId)
                _anyJobRunning.value = runningJobs.values.any { it.isActive }
            }
        }
        runningJobs[job.userId] = launched
    }

    private fun startForegroundServiceSafe(ctx: Context, userId: String) {
        runCatching {
            val intent = Intent(ctx, VideoGenerationService::class.java).apply {
                putExtra(VideoGenerationService.EXTRA_USER_ID, userId)
            }
            ContextCompat.startForegroundService(ctx, intent)
        }.onFailure { err ->
            Log.w(TAG, "Unable to start foreground service (continuing in managerScope)", err)
        }
    }

    private fun publishProgress(userId: String, progress: RenderProgress) {
        mutableProgressFlow(userId).value = progress
        if (progress is RenderProgress.Running) {
            _foregroundNotice.value = "${progress.stageTitle}: ${progress.stageDetail}"
            _foregroundFraction.value = progress.progress.coerceIn(0.02f, 0.99f)
        }
    }

    private suspend fun executePipeline(
        ctx: Context,
        job: PendingGenerationJob,
        initialConfig: LocalApiConfig,
        store: PendingGenerationStore,
    ) {
        val fileStorage = VideoFileStorage(ctx)
        val settingsDataStore = SettingsDataStore(ctx)
        val scriptGenerator = GeminiHistoricalScriptGenerator()
        val ttsAdapter = ModularNarrationTtsAdapter(ctx)
        val videoVisualAdapter = ModularVideoVisualAdapter()
        val mp4Assembler = Mp4VideoAssembler(ctx)
        val smartCollageProcessor = SmartCollageProcessor()

        val workDir = fileStorage.getWorkDir(job.jobId)
        val epWavFiles = mutableListOf<File>()
        val combinedWavFile = File(fileStorage.getAudioCacheDir(), "${job.jobId}_full.wav")
        val fallbackNotices = mutableListOf<String>()

        try {
            val template = job.resolveTemplate()
            val batchMode = job.resolveBatchMode()
            val activeVoice = job.resolveVoice()
            var activeConfig = initialConfig
            val activeVoiceLabel = activeConfig.selectedCustomVoice?.label ?: activeVoice.label
            val effectiveCount = job.targetVideoCount.coerceAtLeast(1)

            val script: GeneratedScriptResult = when {
                job.selectedMultiSegments.isNotEmpty() -> {
                    if (job.readyDraft != null && job.readyDraft.scenes.size == job.selectedMultiSegments.size) {
                        publishProgress(
                            job.userId,
                            RenderProgress.Running(
                                stageTitle = "1/4 Memakai ${job.selectedMultiSegments.size} Bagian Prompt Siap Pakai",
                                stageDetail = "Menyusun Bagian 1–${job.selectedMultiSegments.size} secara berurutan...",
                                progress = 0.12f,
                            ),
                        )
                        job.readyDraft
                    } else {
                        publishProgress(
                            job.userId,
                            RenderProgress.Running(
                                stageTitle = "1/4 Menata ${job.selectedMultiSegments.size} Prompt",
                                stageDetail = "Memotong setiap prompt menjadi adegan berurutan...",
                                progress = 0.12f,
                            ),
                        )
                        StudioViewModel.buildDraftFromTextChunks(
                            rawPrompt = job.rawPrompt,
                            chunks = job.selectedMultiSegments,
                            template = template,
                            sourceLabel = "multi-prompt-auto",
                        )
                    }
                }
                job.readyDraft != null &&
                    job.readyDraft.scenes.size == effectiveCount &&
                    (job.readyDraft.enhancedPrompt.trim() == job.rawPrompt ||
                        job.rawPrompt.contains(job.readyDraft.title, ignoreCase = true)) -> {
                    publishProgress(
                        job.userId,
                        RenderProgress.Running(
                            stageTitle = "1/4 Memakai $effectiveCount Prompt Siap Pakai",
                            stageDetail = "Menyiapkan ${job.readyDraft.scenes.size} adegan (${job.readyDraft.title})...",
                            progress = 0.12f,
                        ),
                    )
                    job.readyDraft
                }
                StudioViewModel.isMultiSentenceOrLongNarration(job.rawPrompt) && effectiveCount >= 2 -> {
                    publishProgress(
                        job.userId,
                        RenderProgress.Running(
                            stageTitle = "1/4 Menyelaraskan Narasi ke $effectiveCount Panel",
                            stageDetail = "Memotong kalimat narasi mengikuti tiap panel kolase...",
                            progress = 0.12f,
                        ),
                    )
                    val chunks = StudioViewModel.splitNarrationIntoPanelSegments(job.rawPrompt, effectiveCount)
                    StudioViewModel.buildDraftFromTextChunks(
                        rawPrompt = job.rawPrompt,
                        chunks = chunks,
                        template = template,
                        sourceLabel = "narration-panel-split",
                    )
                }
                else -> {
                    publishProgress(
                        job.userId,
                        RenderProgress.Running(
                            stageTitle = "1/4 Membuat $effectiveCount Prompt & Naskah Bersambung",
                            stageDetail = if (activeConfig.economyMode) {
                                "Menyusun $effectiveCount adegan cerita bersambung..."
                            } else {
                                "Menghubungi Gemini AI untuk merangkai $effectiveCount adegan..."
                            },
                            progress = 0.10f,
                        ),
                    )
                    scriptGenerator.generateScript(
                        prompt = job.rawPrompt,
                        template = template,
                        economyMode = activeConfig.economyMode,
                        sceneCount = effectiveCount,
                    )
                }
            }

            val scenes = script.scenes.take(effectiveCount)
            val totalParts = scenes.size.coerceAtLeast(1)

            val epDurations = mutableListOf<Long>()
            val epCuesList = mutableListOf<List<SubtitleCue>>()
            val audioNotices = linkedSetOf<String>()

            scenes.forEachIndexed { idx, scene ->
                val ttsFraction = 0.16f + (idx.toFloat() / totalParts.toFloat()) * 0.22f
                publishProgress(
                    job.userId,
                    RenderProgress.Running(
                        stageTitle = "2/4 Menyiapkan Suara Bagian ${idx + 1}/$totalParts",
                        stageDetail = "Suara $activeVoiceLabel membacakan: ${scene.title}...",
                        progress = ttsFraction,
                    ),
                )
                val epWav = File(fileStorage.getAudioCacheDir(), "${job.jobId}_ep${idx + 1}.wav")
                val epTargetMs = scene.durationMs.coerceIn(4500L, 15_000L)
                val ttsResult = ttsAdapter.synthesizeNarration(
                    text = scene.narrationText,
                    targetDurationMs = epTargetMs,
                    config = activeConfig,
                    outputWavFile = epWav,
                    sceneIndex = idx,
                )
                val newlyClonedId = ttsResult.newlyClonedElevenLabsVoiceId
                val curCustom = activeConfig.selectedCustomVoice
                if (!newlyClonedId.isNullOrBlank() && curCustom != null &&
                    curCustom.elevenLabsClonedVoiceId != newlyClonedId
                ) {
                    val latestCfg = settingsDataStore.configFlow.first()
                    val updatedVoices = latestCfg.customVoices.map { entry ->
                        if (entry.id == curCustom.id) entry.copy(elevenLabsClonedVoiceId = newlyClonedId) else entry
                    }
                    settingsDataStore.updateConfig(latestCfg.copy(customVoices = updatedVoices))
                    activeConfig = activeConfig.copy(customVoices = updatedVoices)
                }
                ttsResult.notice?.let { audioNotices.add(it) }
                val actualDur = ttsResult.durationMs.coerceIn(4500L, 18_000L)
                epWavFiles.add(ttsResult.wavFile)
                epDurations.add(actualDur)
                epCuesList.add(StudioViewModel.splitNarrationIntoCues(scene.narrationText, actualDur))
            }
            fallbackNotices.addAll(audioNotices)

            val customMedia = job.importedMedia.filter { File(it.localPath).exists() }
            val matchOutcome = if (customMedia.isNotEmpty()) {
                publishProgress(
                    job.userId,
                    RenderProgress.Running(
                        stageTitle = "3/4 Menyesuaikan Gambar ke Alur Cerita",
                        stageDetail = "Mencocokkan ${customMedia.size} gambar/panel ke $totalParts adegan...",
                        progress = 0.42f,
                    ),
                )
                smartCollageProcessor.matchMediaToStoryScenes(
                    scenes = scenes,
                    media = customMedia,
                    economyMode = activeConfig.economyMode,
                )
            } else {
                null
            }

            publishProgress(
                job.userId,
                RenderProgress.Running(
                    stageTitle = "3/4 Menyiapkan Visual $totalParts Adegan Bersambung",
                    stageDetail = "Membuat $totalParts visual bergaya ${template.title}...",
                    progress = 0.44f,
                ),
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
                val latestCfg = settingsDataStore.configFlow.first()
                settingsDataStore.updateConfig(latestCfg.copy(creditKeys = updatedKeys))
            }
            visualResult.notice?.let { fallbackNotices.add(it) }

            val durationSyncedAssets = visualResult.assets.mapIndexed { idx, asset ->
                val actualSceneDur = epDurations.getOrElse(idx) { asset.scene.durationMs }
                asset.copy(scene = asset.scene.copy(durationMs = actualSceneDur))
            }

            val fontOpt = job.resolveCaptionFont()
            val posOpt = job.resolveCaptionPosition()
            val boxOpt = job.resolveCaptionBoxStyle()
            val sizeSp = job.captionSizeSp.coerceIn(8, 32)
            val colorHex = job.captionColorHex.ifBlank { "#FFF7E6" }
            val shapeOpt = job.resolveCaptionTextShape()
            val dragX = job.captionPosX.coerceIn(0.02f, 0.98f)
            val dragY = job.captionPosY.coerceIn(0.02f, 0.98f)

            val includeSeparate = batchMode == BatchOutputMode.SEPARATE_FIVE || batchMode == BatchOutputMode.BOTH
            val includeCombined = batchMode == BatchOutputMode.COMBINED_ONE || batchMode == BatchOutputMode.BOTH
            val totalEncodeJobs = (if (includeSeparate) totalParts else 0) + (if (includeCombined) 1 else 0)
            var completedEncodeJobs = 0

            val separateProjects = mutableListOf<VideoProject>()
            var combinedProject: VideoProject? = null

            try {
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
                            publishProgress(
                                job.userId,
                                RenderProgress.Running(
                                    stageTitle = "4/4 Merakit Video ${idx + 1}/$totalParts",
                                    stageDetail = "${scene.title} • ${activeConfig.videoAspectRatio.id} • ${scene.sceneMood.label}...",
                                    progress = 0.48f + batchFrac * 0.44f,
                                ),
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

                        val savedSubtitles = StudioViewModel.compactSubtitlesForFirestore(epCues, epDur)
                        separateProjects.add(
                            VideoProject(
                                userId = job.userId,
                                title = epTitle,
                                prompt = (scene.visualPrompt.ifBlank { job.rawPrompt }).take(500),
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
                        )
                    }
                }

                if (includeCombined) {
                    StudioViewModel.combineWavsTo44100Mono(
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
                    val firestoreSubtitles = StudioViewModel.compactSubtitlesForFirestore(combinedCues, combinedDurationMs)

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
                        publishProgress(
                            job.userId,
                            RenderProgress.Running(
                                stageTitle = "4/4 Merakit Video Gabungan Utuh",
                                stageDetail = "Menyatukan $totalParts adegan (${activeConfig.videoAspectRatio.id}) + musik ${activeConfig.narrationMusic.label}...",
                                progress = 0.48f + batchFrac * 0.46f,
                            ),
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

                    combinedProject = VideoProject(
                        userId = job.userId,
                        title = combinedTitle,
                        prompt = job.rawPrompt.take(500),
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
                }
            } finally {
                visualResult.assets.forEach { asset ->
                    asset.motionFrames?.forEach { if (!it.isRecycled) it.recycle() }
                    if (!asset.bitmap.isRecycled) asset.bitmap.recycle()
                }
            }

            val rawBatchList = buildList {
                combinedProject?.let { add(it) }
                addAll(separateProjects)
            }

            val (savedBatch, deferredUnsaved) = persistCompletedBatchToAccount(ctx, job.userId, rawBatchList)
            if (deferredUnsaved.isNotEmpty()) {
                store.savePendingDeliveries(job.userId, deferredUnsaved)
            }

            val finalBatch = (savedBatch + deferredUnsaved)
            store.saveLatestBatch(job.userId, finalBatch)
            store.clearPendingJob(job.userId)

            mutableLatestBatchFlow(job.userId).value = finalBatch
            mutableActiveProjectFlow(job.userId).value = finalBatch.firstOrNull()

            val summaryMessage = when {
                deferredUnsaved.isNotEmpty() ->
                    "Video selesai dibuat! Masuk kembali dengan akun yang sama untuk sinkronisasi otomatis ke Galeri."
                batchMode == BatchOutputMode.BOTH ->
                    "$totalParts video bersambung + 1 video gabungan \"${script.title}\" berhasil dibuat!"
                batchMode == BatchOutputMode.SEPARATE_FIVE ->
                    "$totalParts Video Terpisah \"${script.title}\" berhasil dibuat!"
                else ->
                    "Video Komplit ($totalParts video jadi 1) \"${script.title}\" berhasil dibuat!"
            }

            publishProgress(
                job.userId,
                RenderProgress.Completed(
                    message = summaryMessage,
                    fallbackNote = fallbackNotices.takeIf { it.isNotEmpty() }?.joinToString("\n"),
                ),
            )
            _completionNotificationText.value = summaryMessage
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Background video generation failed", e)
            store.clearPendingJob(job.userId)
            publishProgress(
                job.userId,
                RenderProgress.Failed(e.localizedMessage ?: "Gagal membuat video sejarah."),
            )
            _completionNotificationText.value = "Pembuatan video gagal: ${e.localizedMessage ?: "coba lagi"}"
        } finally {
            workDir.deleteRecursively()
            epWavFiles.forEach { runCatching { it.delete() } }
            runCatching { combinedWavFile.delete() }
        }
    }

    private suspend fun persistCompletedBatchToAccount(
        ctx: Context,
        userId: String,
        projects: List<VideoProject>,
    ): Pair<List<VideoProject>, List<VideoProject>> {
        val currentAuthUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
        if (currentAuthUid != userId) {
            return emptyList<VideoProject>() to projects
        }
        val repo = runCatching {
            val dbId = ctx.getString(R.string.firestore_database_id)
            VideoProjectRepository(FirebaseFirestore.getInstance(dbId))
        }.getOrNull() ?: return emptyList<VideoProject>() to projects

        val saved = mutableListOf<VideoProject>()
        val failed = mutableListOf<VideoProject>()
        for (proj in projects) {
            val res = repo.createVideoProject(userId, proj)
            val savedId = res.getOrNull()
            if (!savedId.isNullOrBlank()) {
                saved.add(proj.copy(id = savedId))
            } else {
                failed.add(proj)
            }
        }
        return saved to failed
    }

    private suspend fun syncPendingDeliveriesInternal(
        ctx: Context,
        userId: String,
        store: PendingGenerationStore,
    ) {
        val pending = store.loadPendingDeliveries(userId)
        if (pending.isEmpty()) return

        val (saved, remaining) = persistCompletedBatchToAccount(ctx, userId, pending)
        if (saved.isNotEmpty()) {
            if (remaining.isEmpty()) {
                store.clearPendingDeliveries(userId)
            } else {
                store.clearPendingDeliveries(userId)
                store.savePendingDeliveries(userId, remaining)
            }
            val currentBatch = mutableLatestBatchFlow(userId).value
            val updatedBatch = (saved + currentBatch)
                .distinctBy { it.localFileName.ifBlank { it.id } }
                .take(30)
            store.saveLatestBatch(userId, updatedBatch)
            mutableLatestBatchFlow(userId).value = updatedBatch
            mutableActiveProjectFlow(userId).value = saved.firstOrNull() ?: updatedBatch.firstOrNull()
            mutableProgressFlow(userId).value = RenderProgress.Completed(
                message = "${saved.size} video yang selesai di latar belakang siap di akun Anda!"
            )
            mutableStatusFlow(userId).value =
                "${saved.size} video selesai dibuat saat Anda keluar dan kini tersedia di Galeri & Pratinjau."
        }
    }
}
