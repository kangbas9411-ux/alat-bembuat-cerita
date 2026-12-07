package com.example.service

import android.content.Context
import com.example.model.BatchOutputMode
import com.example.model.CaptionBoxStyleOption
import com.example.model.CaptionFontOption
import com.example.model.CaptionPositionOption
import com.example.model.CaptionTextShape
import com.example.model.CharacterAction
import com.example.model.CharacterRole
import com.example.model.GeneratedScriptResult
import com.example.model.HistoricalScene
import com.example.model.ImportedSceneMedia
import com.example.model.NarrationMusicMood
import com.example.model.NarrationVoiceOption
import com.example.model.SceneEnvironment
import com.example.model.StoryMood
import com.example.model.SubtitleCue
import com.example.model.VideoAspectRatio
import com.example.model.VideoProject
import com.example.model.VideoTemplate
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class PendingGenerationJob(
    val jobId: String,
    val userId: String,
    val rawPrompt: String,
    val templateId: String,
    val batchModeId: String,
    val targetVideoCount: Int,
    val aspectRatioId: String,
    val animateImagesAsGif: Boolean,
    val musicMoodId: String,
    val musicVolume: Float,
    val voiceId: String,
    val selectedCustomVoiceId: String?,
    val captionFontId: String,
    val captionPositionId: String,
    val captionSizeSp: Int,
    val captionColorHex: String,
    val captionBoxStyleId: String,
    val captionTextShapeId: String,
    val captionPosX: Float,
    val captionPosY: Float,
    val economyMode: Boolean,
    val readyDraft: GeneratedScriptResult? = null,
    val selectedMultiSegments: List<String> = emptyList(),
    val importedMedia: List<ImportedSceneMedia> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis(),
) {
    fun resolveTemplate(): VideoTemplate = VideoTemplate.fromId(templateId)
    fun resolveBatchMode(): BatchOutputMode = BatchOutputMode.fromId(batchModeId)
    fun resolveAspectRatio(): VideoAspectRatio = VideoAspectRatio.fromId(aspectRatioId)
    fun resolveMusicMood(): NarrationMusicMood = NarrationMusicMood.fromId(musicMoodId)
    fun resolveVoice(): NarrationVoiceOption = NarrationVoiceOption.fromId(voiceId)
    fun resolveCaptionFont(): CaptionFontOption = CaptionFontOption.fromId(captionFontId)
    fun resolveCaptionPosition(): CaptionPositionOption = CaptionPositionOption.fromId(captionPositionId)
    fun resolveCaptionBoxStyle(): CaptionBoxStyleOption = CaptionBoxStyleOption.fromId(captionBoxStyleId)
    fun resolveCaptionTextShape(): CaptionTextShape = CaptionTextShape.fromId(captionTextShapeId)
}

class PendingGenerationStore(private val context: Context) {

    private fun jobsDir(): File = File(context.filesDir, "bg_jobs").apply {
        if (!exists()) mkdirs()
    }

    private fun safeUserKey(userId: String): String =
        userId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "default" }

    private fun pendingJobFile(userId: String): File =
        File(jobsDir(), "pending_job_${safeUserKey(userId)}.json")

    private fun pendingDeliveryFile(userId: String): File =
        File(jobsDir(), "pending_delivery_${safeUserKey(userId)}.json")

    private fun latestBatchFile(userId: String): File =
        File(jobsDir(), "latest_batch_${safeUserKey(userId)}.json")

    fun savePendingJob(job: PendingGenerationJob) {
        runCatching {
            val obj = JSONObject().apply {
                put("jobId", job.jobId)
                put("userId", job.userId)
                put("rawPrompt", job.rawPrompt)
                put("templateId", job.templateId)
                put("batchModeId", job.batchModeId)
                put("targetVideoCount", job.targetVideoCount)
                put("aspectRatioId", job.aspectRatioId)
                put("animateImagesAsGif", job.animateImagesAsGif)
                put("musicMoodId", job.musicMoodId)
                put("musicVolume", job.musicVolume.toDouble())
                put("voiceId", job.voiceId)
                put("selectedCustomVoiceId", job.selectedCustomVoiceId.orEmpty())
                put("captionFontId", job.captionFontId)
                put("captionPositionId", job.captionPositionId)
                put("captionSizeSp", job.captionSizeSp)
                put("captionColorHex", job.captionColorHex)
                put("captionBoxStyleId", job.captionBoxStyleId)
                put("captionTextShapeId", job.captionTextShapeId)
                put("captionPosX", job.captionPosX.toDouble())
                put("captionPosY", job.captionPosY.toDouble())
                put("economyMode", job.economyMode)
                put("createdAtMs", job.createdAtMs)
                put("selectedMultiSegments", JSONArray(job.selectedMultiSegments))
                job.readyDraft?.let { draft ->
                    put("readyDraft", encodeScriptDraft(draft))
                }
                put("importedMedia", encodeImportedMedia(job.importedMedia))
            }
            pendingJobFile(job.userId).writeText(obj.toString())
        }
    }

    fun loadPendingJob(userId: String): PendingGenerationJob? {
        val file = pendingJobFile(userId)
        if (!file.exists()) return null
        return runCatching {
            val obj = JSONObject(file.readText())
            val segArr = obj.optJSONArray("selectedMultiSegments") ?: JSONArray()
            val multiSegs = buildList {
                for (i in 0 until segArr.length()) {
                    segArr.optString(i, "").takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
            val draftObj = obj.optJSONObject("readyDraft")
            val mediaArr = obj.optJSONArray("importedMedia") ?: JSONArray()
            PendingGenerationJob(
                jobId = obj.getString("jobId"),
                userId = obj.getString("userId"),
                rawPrompt = obj.optString("rawPrompt", ""),
                templateId = obj.optString("templateId", VideoTemplate.SINEMATIK.id),
                batchModeId = obj.optString("batchModeId", BatchOutputMode.COMBINED_ONE.id),
                targetVideoCount = obj.optInt("targetVideoCount", 5).coerceAtLeast(1),
                aspectRatioId = obj.optString("aspectRatioId", VideoAspectRatio.LANDSCAPE_16_9.id),
                animateImagesAsGif = obj.optBoolean("animateImagesAsGif", true),
                musicMoodId = obj.optString("musicMoodId", NarrationMusicMood.AUTO_CERITA.id),
                musicVolume = obj.optDouble("musicVolume", 0.26).toFloat().coerceIn(0.05f, 0.70f),
                voiceId = obj.optString("voiceId", NarrationVoiceOption.NARATOR_WIBAWA.id),
                selectedCustomVoiceId = obj.optString("selectedCustomVoiceId", "").takeIf { it.isNotBlank() },
                captionFontId = obj.optString("captionFontId", CaptionFontOption.CINZEL.id),
                captionPositionId = obj.optString("captionPositionId", CaptionPositionOption.BOTTOM.id),
                captionSizeSp = obj.optInt("captionSizeSp", 18).coerceIn(8, 32),
                captionColorHex = obj.optString("captionColorHex", "#FFF7E6").ifBlank { "#FFF7E6" },
                captionBoxStyleId = obj.optString("captionBoxStyleId", CaptionBoxStyleOption.MINIMAL_SHADOW.id),
                captionTextShapeId = obj.optString("captionTextShapeId", CaptionTextShape.NORMAL.id),
                captionPosX = obj.optDouble("captionPosX", 0.5).toFloat().coerceIn(0.02f, 0.98f),
                captionPosY = obj.optDouble("captionPosY", 0.84).toFloat().coerceIn(0.02f, 0.98f),
                economyMode = obj.optBoolean("economyMode", true),
                readyDraft = draftObj?.let { decodeScriptDraft(it) },
                selectedMultiSegments = multiSegs,
                importedMedia = decodeImportedMedia(mediaArr),
                createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
            )
        }.getOrNull()
    }

    fun clearPendingJob(userId: String) {
        runCatching { pendingJobFile(userId).delete() }
    }

    fun savePendingDeliveries(userId: String, projects: List<VideoProject>) {
        if (projects.isEmpty()) return
        runCatching {
            val existing = loadPendingDeliveries(userId)
            val combined = (existing + projects)
                .distinctBy { it.localFileName.ifBlank { it.title } }
                .takeLast(30)
            pendingDeliveryFile(userId).writeText(encodeProjects(combined).toString())
        }
    }

    fun loadPendingDeliveries(userId: String): List<VideoProject> {
        val file = pendingDeliveryFile(userId)
        if (!file.exists()) return emptyList()
        return runCatching { decodeProjects(JSONArray(file.readText())) }.getOrDefault(emptyList())
    }

    fun clearPendingDeliveries(userId: String) {
        runCatching { pendingDeliveryFile(userId).delete() }
    }

    fun saveLatestBatch(userId: String, projects: List<VideoProject>) {
        runCatching {
            if (projects.isEmpty()) {
                latestBatchFile(userId).delete()
            } else {
                latestBatchFile(userId).writeText(encodeProjects(projects.take(30)).toString())
            }
        }
    }

    fun loadLatestBatch(userId: String): List<VideoProject> {
        val file = latestBatchFile(userId)
        if (!file.exists()) return emptyList()
        return runCatching { decodeProjects(JSONArray(file.readText())) }.getOrDefault(emptyList())
    }

    private fun encodeScriptDraft(draft: GeneratedScriptResult): JSONObject = JSONObject().apply {
        put("title", draft.title)
        put("eraLabel", draft.eraLabel)
        put("fullNarration", draft.fullNarration)
        put("source", draft.source)
        put("enhancedPrompt", draft.enhancedPrompt)
        val scenesArr = JSONArray()
        draft.scenes.forEach { sc ->
            scenesArr.put(
                JSONObject().apply {
                    put("index", sc.index)
                    put("title", sc.title)
                    put("visualPrompt", sc.visualPrompt)
                    put("narrationText", sc.narrationText)
                    put("eraTag", sc.eraTag)
                    put("durationMs", sc.durationMs)
                    put("characterRole", sc.characterRole.id)
                    put("characterAction", sc.characterAction.id)
                    put("sceneEnvironment", sc.sceneEnvironment.id)
                    put("sceneMood", sc.sceneMood.id)
                }
            )
        }
        put("scenes", scenesArr)
        put("subtitles", encodeSubtitles(draft.subtitles))
    }

    private fun decodeScriptDraft(obj: JSONObject): GeneratedScriptResult {
        val scenesArr = obj.optJSONArray("scenes") ?: JSONArray()
        val scenes = buildList {
            for (i in 0 until scenesArr.length()) {
                val s = scenesArr.optJSONObject(i) ?: continue
                add(
                    HistoricalScene(
                        index = s.optInt("index", i),
                        title = s.optString("title", "Bagian ${i + 1}"),
                        visualPrompt = s.optString("visualPrompt", ""),
                        narrationText = s.optString("narrationText", ""),
                        eraTag = s.optString("eraTag", "Nusantara"),
                        durationMs = s.optLong("durationMs", 6000L),
                        characterRole = CharacterRole.fromId(s.optString("characterRole", CharacterRole.TRAVELER.id)),
                        characterAction = CharacterAction.fromId(s.optString("characterAction", CharacterAction.WALKING.id)),
                        sceneEnvironment = SceneEnvironment.fromId(s.optString("sceneEnvironment", SceneEnvironment.VILLAGE.id)),
                        sceneMood = StoryMood.fromId(s.optString("sceneMood", StoryMood.CALM.id)),
                    )
                )
            }
        }
        return GeneratedScriptResult(
            title = obj.optString("title", "Kisah Sejarah"),
            eraLabel = obj.optString("eraLabel", "Nusantara"),
            fullNarration = obj.optString("fullNarration", ""),
            scenes = scenes,
            subtitles = decodeSubtitles(obj.optJSONArray("subtitles") ?: JSONArray()),
            source = obj.optString("source", "saved_draft"),
            enhancedPrompt = obj.optString("enhancedPrompt", ""),
        )
    }

    private fun encodeImportedMedia(media: List<ImportedSceneMedia>): JSONArray = JSONArray().apply {
        media.forEach { item ->
            put(
                JSONObject().apply {
                    put("id", item.id)
                    put("localPath", item.localPath)
                    put("isVideo", item.isVideo)
                    put("displayName", item.displayName)
                    put("visualSummary", item.visualSummary)
                    put("sourceCollageName", item.sourceCollageName.orEmpty())
                    item.matchedSceneIndex?.let { put("matchedSceneIndex", it) }
                    put("matchedSceneReason", item.matchedSceneReason.orEmpty())
                }
            )
        }
    }

    private fun decodeImportedMedia(arr: JSONArray): List<ImportedSceneMedia> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val path = o.optString("localPath", "")
            if (path.isBlank() || !File(path).exists()) continue
            add(
                ImportedSceneMedia(
                    id = o.optString("id", "imp_$i"),
                    localPath = path,
                    isVideo = o.optBoolean("isVideo", false),
                    displayName = o.optString("displayName", "Gambar ${i + 1}"),
                    visualSummary = o.optString("visualSummary", ""),
                    sourceCollageName = o.optString("sourceCollageName", "").takeIf { it.isNotBlank() },
                    matchedSceneIndex = if (o.has("matchedSceneIndex")) o.optInt("matchedSceneIndex") else null,
                    matchedSceneReason = o.optString("matchedSceneReason", "").takeIf { it.isNotBlank() },
                )
            )
        }
    }

    private fun encodeProjects(list: List<VideoProject>): JSONArray = JSONArray().apply {
        list.forEach { p ->
            put(
                JSONObject().apply {
                    put("id", p.id)
                    put("userId", p.userId)
                    put("title", p.title)
                    put("prompt", p.prompt)
                    put("eraLabel", p.eraLabel)
                    put("templateId", p.templateId)
                    put("narrationScript", p.narrationScript)
                    put("subtitles", encodeSubtitles(p.subtitles))
                    put("captionFont", p.captionFont)
                    put("captionPosition", p.captionPosition)
                    put("captionSizeSp", p.captionSizeSp)
                    put("captionColorHex", p.captionColorHex)
                    put("captionBoxStyle", p.captionBoxStyle)
                    put("durationMs", p.durationMs)
                    put("localFileName", p.localFileName)
                    put("generationSource", p.generationSource)
                }
            )
        }
    }

    private fun decodeProjects(arr: JSONArray): List<VideoProject> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                VideoProject(
                    id = o.optString("id", ""),
                    userId = o.optString("userId", ""),
                    title = o.optString("title", "Kisah Sejarah"),
                    prompt = o.optString("prompt", ""),
                    eraLabel = o.optString("eraLabel", ""),
                    templateId = o.optString("templateId", VideoTemplate.SINEMATIK.id),
                    narrationScript = o.optString("narrationScript", ""),
                    subtitles = decodeSubtitles(o.optJSONArray("subtitles") ?: JSONArray()),
                    captionFont = o.optString("captionFont", CaptionFontOption.CINZEL.id),
                    captionPosition = o.optString("captionPosition", CaptionPositionOption.BOTTOM.id),
                    captionSizeSp = o.optLong("captionSizeSp", 18L),
                    captionColorHex = o.optString("captionColorHex", "#FFF7E6"),
                    captionBoxStyle = o.optString("captionBoxStyle", CaptionBoxStyleOption.MINIMAL_SHADOW.id),
                    durationMs = o.optLong("durationMs", 12000L),
                    localFileName = o.optString("localFileName", ""),
                    generationSource = o.optString("generationSource", "gemini_ai"),
                )
            )
        }
    }

    private fun encodeSubtitles(cues: List<SubtitleCue>): JSONArray = JSONArray().apply {
        cues.forEach { c ->
            put(
                JSONObject().apply {
                    put("startMs", c.startMs)
                    put("endMs", c.endMs)
                    put("text", c.text)
                }
            )
        }
    }

    private fun decodeSubtitles(arr: JSONArray): List<SubtitleCue> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                SubtitleCue(
                    startMs = o.optLong("startMs", 0L),
                    endMs = o.optLong("endMs", 2000L),
                    text = o.optString("text", ""),
                )
            )
        }
    }
}
