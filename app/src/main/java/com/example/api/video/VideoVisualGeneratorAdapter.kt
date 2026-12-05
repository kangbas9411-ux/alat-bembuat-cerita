package com.example.api.video

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Log
import com.example.model.ApiKeyCreditEntry
import com.example.model.HistoricalScene
import com.example.model.ImportedSceneMedia
import com.example.model.IntegratedPlatform
import com.example.model.LocalApiConfig
import com.example.model.VidoGridModelOption
import com.example.model.VideoAspectRatio
import com.example.model.VideoProviderOption
import com.example.model.VideoTemplate
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val TAG = "VideoVisualAdapter"

data class SceneVisualAsset(
    val scene: HistoricalScene,
    val bitmap: Bitmap,
    val isAiRenderedImage: Boolean = false,
    val motionFrames: List<Bitmap>? = null,
    val isImportedCustomMedia: Boolean = false,
)

data class VisualGenerationResult(
    val assets: List<SceneVisualAsset>,
    val usedFallback: Boolean,
    val providerLabel: String,
    val notice: String? = null,
    val updatedCreditKeys: List<ApiKeyCreditEntry>? = null,
)

interface VideoVisualGeneratorAdapter {
    suspend fun prepareVisualAssets(
        scenes: List<HistoricalScene>,
        template: VideoTemplate,
        config: LocalApiConfig,
        workDir: File,
        importedMedia: List<ImportedSceneMedia> = emptyList(),
        matchedMediaPerScene: List<ImportedSceneMedia>? = null,
    ): VisualGenerationResult

    suspend fun fetchKieAiCreditBalance(apiKey: String): Result<Double>

    suspend fun fetchPlatformCreditBalance(
        platform: IntegratedPlatform,
        apiKey: String,
    ): Result<Double>
}

class ModularVideoVisualAdapter : VideoVisualGeneratorAdapter {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .build()
    }

    private val landscapeGeminiImageModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(AspectRatio.LANDSCAPE_16x9)
                    .setImageSize(ImageSize.SIZE_1K)
                    .build()
            }
        )
    }

    private val portraitGeminiImageModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(AspectRatio.PORTRAIT_9x16)
                    .setImageSize(ImageSize.SIZE_1K)
                    .build()
            }
        )
    }

    override suspend fun prepareVisualAssets(
        scenes: List<HistoricalScene>,
        template: VideoTemplate,
        config: LocalApiConfig,
        workDir: File,
        importedMedia: List<ImportedSceneMedia>,
        matchedMediaPerScene: List<ImportedSceneMedia>?,
    ): VisualGenerationResult = withContext(Dispatchers.Default) {
        val ratio = config.videoAspectRatio
        // Option 0: User-imported images/clips (including smartly cropped & story-matched collage panels)
        val effectiveMedia = matchedMediaPerScene?.takeIf { it.isNotEmpty() } ?: importedMedia
        if (effectiveMedia.isNotEmpty()) {
            val loadedAssets = loadImportedSceneAssets(scenes, template, effectiveMedia, ratio)
            if (loadedAssets.isNotEmpty()) {
                return@withContext VisualGenerationResult(
                    assets = loadedAssets,
                    usedFallback = false,
                    providerLabel = if (matchedMediaPerScene != null) {
                        "Panel Kolase & Visual Tersinkron Alur"
                    } else {
                        "Media Impor Galeri / Gemini"
                    },
                )
            }
        }

        // Option 1: Optional Gemini AI Image Generation (requires Firebase Blaze plan)
        if (!config.economyMode && config.useGeminiImageGen) {
            val activeModel = if (ratio == VideoAspectRatio.PORTRAIT_9_16) portraitGeminiImageModel else landscapeGeminiImageModel
            val aiW = if (ratio == VideoAspectRatio.PORTRAIT_9_16) 512 else 896
            val aiH = if (ratio == VideoAspectRatio.PORTRAIT_9_16) 896 else 512
            val aiAssets = mutableListOf<SceneVisualAsset>()
            for (scene in scenes) {
                val promptText = "${template.title} historical illustration (${ratio.apiValue}), dramatic Nusantara cinema lighting, mood ${scene.sceneMood.label}, characters in action: ${scene.visualPrompt}"
                val bmp = withTimeout(60_000L) {
                    val response = activeModel.generateContent(promptText)
                    val part = response.candidates.firstOrNull()
                        ?.content?.parts?.filterIsInstance<ImagePart>()
                        ?.firstOrNull()
                    part?.image
                } ?: throw IllegalStateException("Gemini Image (Nano Banana) tidak mengembalikan gambar untuk adegan ${scene.index + 1}.")
                val scaled = Bitmap.createScaledBitmap(bmp, aiW, aiH, true)
                if (scaled !== bmp) bmp.recycle()
                aiAssets.add(SceneVisualAsset(scene = scene, bitmap = scaled, isAiRenderedImage = true))
            }
            return@withContext VisualGenerationResult(
                assets = aiAssets,
                usedFallback = false,
                providerLabel = "Gemini Image (Nano Banana 2.1)",
            )
        }

        // Option 2: External Text-to-Video / Visual API Adapter with Multi-Key Credit Pool Routing
        if (!config.economyMode) {
            val poolResult = tryExternalCreditPoolRouting(
                scenes = scenes,
                template = template,
                config = config,
                workDir = workDir,
            )
            if (poolResult != null) {
                return@withContext poolResult
            }
        }

        // Option 3: Scenic backdrop + Live Frame-by-Frame Character Animator in Mp4VideoAssembler
        val scenicAssets = renderScenicBackdrops(scenes, template, ratio)
        VisualGenerationResult(
            assets = scenicAssets,
            usedFallback = true,
            providerLabel = VideoProviderOption.FALLBACK_CANVAS.label,
        )
    }

    override suspend fun fetchKieAiCreditBalance(apiKey: String): Result<Double> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("https://api.kie.ai/api/v1/chat/credit")
                    .addHeader("Authorization", "Bearer ${apiKey.trim()}")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("HTTP ${resp.code}")
                    }
                    val raw = resp.body?.string().orEmpty()
                    val json = JSONObject(raw)
                    val code = json.optInt("code", -1)
                    if (code != 200) {
                        throw IllegalStateException(json.optString("msg", "Kie.ai error $code"))
                    }
                    json.optDouble("data", 0.0).coerceAtLeast(0.0)
                }
            }
        }

    override suspend fun fetchPlatformCreditBalance(
        platform: IntegratedPlatform,
        apiKey: String,
    ): Result<Double> = when (platform) {
        IntegratedPlatform.KIE_AI -> fetchKieAiCreditBalance(apiKey)
        IntegratedPlatform.ELEVENLABS -> fetchElevenLabsRemainingCredits(apiKey)
        IntegratedPlatform.RUNWAY -> fetchRunwayCreditBalance(apiKey)
        else -> Result.failure(IllegalStateException("${platform.shortLabel} tidak memiliki endpoint cek saldo otomatis"))
    }

    private suspend fun fetchElevenLabsRemainingCredits(apiKey: String): Result<Double> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("https://api.elevenlabs.io/v1/user/subscription")
                    .addHeader("xi-api-key", apiKey.trim())
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("HTTP ${resp.code}")
                    }
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val limit = json.optDouble("character_limit", 0.0)
                    val used = json.optDouble("character_count", 0.0)
                    (limit - used).coerceAtLeast(0.0)
                }
            }
        }

    private suspend fun fetchRunwayCreditBalance(apiKey: String): Result<Double> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("https://api.dev.runwayml.com/v1/organization")
                    .addHeader("Authorization", "Bearer ${apiKey.trim()}")
                    .addHeader("X-Runway-Version", "2024-11-06")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("HTTP ${resp.code}")
                    }
                    val json = JSONObject(resp.body?.string().orEmpty())
                    json.optDouble("creditBalance", 0.0).coerceAtLeast(0.0)
                }
            }
        }

    private suspend fun tryExternalCreditPoolRouting(
        scenes: List<HistoricalScene>,
        template: VideoTemplate,
        config: LocalApiConfig,
        workDir: File,
    ): VisualGenerationResult? {
        val workingKeys = config.creditKeys.map { it.copy() }.toMutableList()
        val hasPoolKeys = workingKeys.any { it.isVideoPlatform && it.isActive && it.apiKey.isNotBlank() }
        val hasLegacyKey = config.videoProvider != VideoProviderOption.FALLBACK_CANVAS && config.videoApiKey.isNotBlank()
        if (!hasPoolKeys && !hasLegacyKey) return null

        // Case A: Only legacy single key configured (no credit pool entries yet)
        if (!hasPoolKeys && hasLegacyKey) {
            val endpoint = config.videoEndpoint.ifBlank { config.videoProvider.defaultEndpoint }
            val ratio = config.videoAspectRatio
            val externalAttempt = runCatching {
                if (config.videoProvider == VideoProviderOption.KIE_AI) {
                    scenes.map { sc ->
                        fetchKieAiVideoAsset(endpoint, config.videoApiKey, sc, template, workDir, ratio)
                    }
                } else {
                    fetchExternalKeyframesOrClip(
                        provider = config.videoProvider,
                        endpoint = endpoint,
                        apiKey = config.videoApiKey,
                        scenes = scenes,
                        template = template,
                        workDir = workDir,
                        vidogridModel = config.vidogridModel,
                        ratio = ratio,
                    )
                }
            }
            return if (externalAttempt.isSuccess && externalAttempt.getOrThrow().isNotEmpty()) {
                VisualGenerationResult(
                    assets = externalAttempt.getOrThrow(),
                    usedFallback = false,
                    providerLabel = config.videoProvider.label,
                )
            } else {
                Log.w(TAG, "External video API failed; falling back to local animator", externalAttempt.exceptionOrNull())
                VisualGenerationResult(
                    assets = renderScenicBackdrops(scenes, template, ratio),
                    usedFallback = true,
                    providerLabel = "Animasi Karakter 3D Lokal",
                    notice = "API Video eksternal belum merespons (${externalAttempt.exceptionOrNull()?.message ?: "fallback"}); memakai animasi kartun 3D lokal.",
                )
            }
        }

        // Case B: Multi-Key Credit Pool -> refresh live Kie.ai/Runway balances, verify sufficient credits or 0-credit VidoGrid (Veo 3 / Grok), and route automatically
        for (i in workingKeys.indices) {
            val entry = workingKeys[i]
            if (entry.isVideoPlatform && entry.isActive && entry.apiKey.isNotBlank() && entry.platform.supportsLiveBalanceSync) {
                fetchPlatformCreditBalance(entry.platform, entry.apiKey).onSuccess { liveCredits ->
                    workingKeys[i] = entry.copy(
                        credits = liveCredits,
                        lastSyncedAtMs = System.currentTimeMillis(),
                    )
                }
            }
        }

        val costPerScene = config.creditsPerScene.coerceAtLeast(1.0)
        val totalRequired = scenes.size * costPerScene
        val eligibleNow = workingKeys.filter {
            it.isVideoPlatform && it.isActive && it.apiKey.isNotBlank() && it.credits >= costPerScene
        }
        val spendableTotal = eligibleNow.sumOf { ((it.credits / costPerScene).toInt()) * costPerScene }
        val hasActiveVidoGrid = workingKeys.any {
            it.isVideoPlatform && it.isActive && it.apiKey.isNotBlank() && it.provider == VideoProviderOption.VIDOGRID_API
        }

        val ratio = config.videoAspectRatio
        if (!hasActiveVidoGrid && spendableTotal < totalRequired) {
            val totalRaw = workingKeys.filter { it.isVideoPlatform && it.isActive }.sumOf { it.credits }
            val formattedAvail = String.format(Locale.US, "%.1f", totalRaw).removeSuffix(".0")
            val formattedReq = String.format(Locale.US, "%.0f", totalRequired)
            return VisualGenerationResult(
                assets = renderScenicBackdrops(scenes, template, ratio),
                usedFallback = true,
                providerLabel = "Animasi Karakter 3D Lokal",
                notice = "Total kredit video aktif ($formattedAvail) belum mencukupi $formattedReq kredit untuk ${scenes.size} adegan; otomatis memakai animasi 3D lokal gratis.",
                updatedCreditKeys = workingKeys,
            )
        }

        val builtAssets = mutableListOf<SceneVisualAsset>()
        val usedKeyLabels = linkedSetOf<String>()
        val failedKeyIds = mutableSetOf<String>()

        for ((sceneIdx, scene) in scenes.withIndex()) {
            val remainingCost = (scenes.size - sceneIdx) * costPerScene
            var sceneAsset: SceneVisualAsset? = null
            var lastError: Throwable? = null

            while (sceneAsset == null) {
                // Pick an active video-platform key not yet failed
                val pickedIdx = workingKeys.indices
                    .filter { idx ->
                        val k = workingKeys[idx]
                        k.isVideoPlatform &&
                            k.isActive &&
                            k.apiKey.isNotBlank() &&
                            k.id !in failedKeyIds &&
                            (k.provider == VideoProviderOption.VIDOGRID_API || k.credits >= costPerScene)
                    }
                    .sortedWith(
                        compareByDescending<Int> { workingKeys[it].provider == config.videoProvider }
                            .thenByDescending {
                                val k = workingKeys[it]
                                k.provider == VideoProviderOption.VIDOGRID_API || k.credits >= remainingCost
                            }
                            .thenByDescending { workingKeys[it].credits >= costPerScene }
                            .thenByDescending { workingKeys[it].credits }
                    )
                    .firstOrNull() ?: break

                val chosen = workingKeys[pickedIdx]
                val attempt = runCatching {
                    val endpoint = chosen.endpoint.ifBlank { chosen.provider.defaultEndpoint }
                    if (chosen.provider == VideoProviderOption.KIE_AI) {
                        fetchKieAiVideoAsset(endpoint, chosen.apiKey, scene, template, workDir, ratio)
                    } else {
                        fetchExternalKeyframesOrClip(
                            provider = chosen.provider,
                            endpoint = endpoint,
                            apiKey = chosen.apiKey,
                            scenes = listOf(scene),
                            template = template,
                            workDir = workDir,
                            vidogridModel = config.vidogridModel,
                            ratio = ratio,
                        ).first()
                    }
                }

                if (attempt.isSuccess) {
                    sceneAsset = attempt.getOrThrow()
                    val labelWithMode = if (chosen.provider == VideoProviderOption.VIDOGRID_API && chosen.credits <= 0.0) {
                        "${chosen.label} (Gratis ${config.vidogridModel.shortName})"
                    } else {
                        chosen.label
                    }
                    usedKeyLabels.add(labelWithMode)

                    if (chosen.provider == VideoProviderOption.VIDOGRID_API) {
                        // VidoGrid Veo 3 / Grok free mode does not require credit deduction
                        workingKeys[pickedIdx] = chosen
                    } else {
                        val refreshed = if (chosen.provider == VideoProviderOption.KIE_AI) {
                            fetchKieAiCreditBalance(chosen.apiKey).getOrNull()
                        } else {
                            null
                        }
                        workingKeys[pickedIdx] = chosen.copy(
                            credits = (refreshed ?: (chosen.credits - costPerScene)).coerceAtLeast(0.0),
                            lastSyncedAtMs = if (refreshed != null) System.currentTimeMillis() else chosen.lastSyncedAtMs,
                        )
                    }
                } else {
                    lastError = attempt.exceptionOrNull()
                    Log.w(TAG, "Key '${chosen.label}' failed on scene ${sceneIdx + 1}, rotating if possible", lastError)
                    failedKeyIds.add(chosen.id)
                }
            }

            if (sceneAsset != null) {
                builtAssets.add(sceneAsset)
            } else {
                builtAssets.forEach { a ->
                    a.motionFrames?.forEach { if (!it.isRecycled) it.recycle() }
                    if (!a.bitmap.isRecycled) a.bitmap.recycle()
                }
                return VisualGenerationResult(
                    assets = renderScenicBackdrops(scenes, template, ratio),
                    usedFallback = true,
                    providerLabel = "Animasi Karakter 3D Lokal",
                    notice = "Gagal memproses API kredit (${lastError?.message ?: "error"}); otomatis beralih ke animasi 3D lokal.",
                    updatedCreditKeys = workingKeys,
                )
            }
        }

        return VisualGenerationResult(
            assets = builtAssets,
            usedFallback = false,
            providerLabel = "Kredit Multi-Kunci (${usedKeyLabels.joinToString(", ")})",
            notice = "Berhasil memproses visual otomatis via: ${usedKeyLabels.joinToString(", ")}.",
            updatedCreditKeys = workingKeys,
        )
    }

    private suspend fun fetchKieAiVideoAsset(
        endpoint: String,
        apiKey: String,
        scene: HistoricalScene,
        template: VideoTemplate,
        workDir: File,
        ratio: VideoAspectRatio = VideoAspectRatio.LANDSCAPE_16_9,
    ): SceneVisualAsset = withContext(Dispatchers.IO) {
        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        val submitPayload = JSONObject().apply {
            put("prompt", "${template.title}: ${scene.visualPrompt}")
            put("model", "veo3_fast")
            put("aspectRatio", ratio.apiValue)
            put("generationType", "TEXT_2_VIDEO")
        }.toString()

        val submitReq = Request.Builder()
            .url(endpoint.ifBlank { VideoProviderOption.KIE_AI.defaultEndpoint })
            .addHeader("Authorization", "Bearer $apiKey")
            .post(submitPayload.toRequestBody(jsonMedia))
            .build()

        val taskId = httpClient.newCall(submitReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code}")
            }
            val raw = resp.body?.string().orEmpty()
            val json = JSONObject(raw)
            val code = json.optInt("code", 200)
            if (code != 200) {
                throw IllegalStateException(json.optString("msg", "Kie.ai error $code"))
            }
            json.optJSONObject("data")?.optString("taskId").orEmpty()
        }
        if (taskId.isBlank()) {
            throw IllegalStateException("Kie.ai tidak mengembalikan taskId")
        }

        // Poll record-info up to ~60s
        var resultVideoUrl = ""
        for (attempt in 0 until 20) {
            delay(3_000L)
            val pollReq = Request.Builder()
                .url("https://api.kie.ai/api/v1/veo/record-info?taskId=$taskId")
                .addHeader("Authorization", "Bearer $apiKey")
                .get()
                .build()
            val doneUrl = httpClient.newCall(pollReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                val raw = resp.body?.string().orEmpty()
                val json = JSONObject(raw)
                val data = json.optJSONObject("data") ?: return@use ""
                val state = data.optString("state", "").lowercase()
                val successFlag = data.optInt("successFlag", -1)
                if (state == "fail" || successFlag == 2 || successFlag == 3) {
                    throw IllegalStateException(data.optString("errorMessage", "Kie.ai task gagal"))
                }
                if (state == "success" || successFlag == 1) {
                    val infoUrls = data.optJSONObject("info")?.optJSONArray("resultUrls")
                    val respUrls = data.optJSONObject("response")?.optJSONArray("resultUrls")
                    infoUrls?.optString(0)?.takeIf { it.isNotBlank() }
                        ?: respUrls?.optString(0)?.takeIf { it.isNotBlank() }
                        ?: data.optString("videoUrl", "")
                } else {
                    ""
                }
            }
            if (doneUrl.isNotBlank()) {
                resultVideoUrl = doneUrl
                break
            }
        }
        if (resultVideoUrl.isBlank()) {
            throw IllegalStateException("Timeout menunggu video Kie.ai")
        }

        val vidFile = File(workDir, "kie_scene_${scene.index}.mp4")
        val dlReq = Request.Builder().url(resultVideoUrl).build()
        httpClient.newCall(dlReq).execute().use { resp ->
            val bytes = resp.body?.bytes() ?: throw IllegalStateException("Video Kie.ai kosong")
            vidFile.writeBytes(bytes)
        }
        val frames = extractVideoMotionFrames(vidFile.absolutePath, targetCount = 14, ratio = ratio)
        if (frames.isEmpty()) {
            throw IllegalStateException("Gagal mengekstrak frame dari video Kie.ai")
        }
        SceneVisualAsset(
            scene = scene,
            bitmap = frames.first(),
            isAiRenderedImage = true,
            motionFrames = frames,
        )
    }

    private fun fetchExternalKeyframesOrClip(
        provider: VideoProviderOption,
        endpoint: String,
        apiKey: String,
        scenes: List<HistoricalScene>,
        template: VideoTemplate,
        workDir: File,
        vidogridModel: VidoGridModelOption = VidoGridModelOption.VEO_3,
        ratio: VideoAspectRatio = VideoAspectRatio.LANDSCAPE_16_9,
    ): List<SceneVisualAsset> {
        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        val payload = JSONObject().apply {
            if (provider == VideoProviderOption.VIDOGRID_API) {
                put("model", vidogridModel.apiModelId)
                put("duration", 5)
                put("resolution", "720p")
            }
            put("prompt", "${template.title}: ${scenes.firstOrNull()?.visualPrompt.orEmpty()}")
            put("aspect_ratio", ratio.apiValue)
        }.toString()
        val request = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer $apiKey")
            .post(payload.toRequestBody(jsonMedia))
            .build()

        httpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code}")
            }
            val raw = resp.body?.string().orEmpty()
            val json = JSONObject(raw)
            val videoUrl = json.optString("video_url", "")
                .ifBlank { json.optString("url", "") }
                .ifBlank { json.optJSONObject("assets")?.optString("video").orEmpty() }
            if (videoUrl.isNotBlank() && !videoUrl.endsWith(".png", true) && !videoUrl.endsWith(".jpg", true)) {
                val vidFile = File(workDir, "ext_video.mp4")
                val vidReq = Request.Builder().url(videoUrl).build()
                httpClient.newCall(vidReq).execute().use { vidResp ->
                    val bytes = vidResp.body?.bytes() ?: throw IllegalStateException("Video kosong")
                    vidFile.writeBytes(bytes)
                }
                val frames = extractVideoMotionFrames(vidFile.absolutePath, targetCount = 14, ratio = ratio)
                if (frames.isNotEmpty()) {
                    return scenes.mapIndexed { idx, scene ->
                        val bmpCopy = if (idx == 0) frames.first() else frames.first().copy(Bitmap.Config.ARGB_8888, false)
                        val listCopy = if (idx == 0) frames else frames.map { it.copy(Bitmap.Config.ARGB_8888, false) }
                        SceneVisualAsset(scene = scene, bitmap = bmpCopy, isAiRenderedImage = true, motionFrames = listCopy)
                    }
                }
            }

            val imageUrl = json.optString("image_url", "")
                .ifBlank { json.optString("thumbnail_url", "") }
            if (imageUrl.isBlank()) {
                throw IllegalStateException("Endpoint tidak mengembalikan keyframe/video siap pakai")
            }
            val imgReq = Request.Builder().url(imageUrl).build()
            httpClient.newCall(imgReq).execute().use { imgResp ->
                val bytes = imgResp.body?.bytes() ?: throw IllegalStateException("Keyframe kosong")
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: throw IllegalStateException("Gagal decode keyframe")
                val targetW = if (ratio == VideoAspectRatio.PORTRAIT_9_16) 512 else 896
                val targetH = if (ratio == VideoAspectRatio.PORTRAIT_9_16) 896 else 512
                val scaled = centerCropScale(decoded, targetW, targetH)
                if (scaled !== decoded) decoded.recycle()
                return scenes.mapIndexed { idx, scene ->
                    val copy = if (idx == 0) scaled else scaled.copy(Bitmap.Config.ARGB_8888, false)
                    SceneVisualAsset(scene, copy, isAiRenderedImage = true)
                }
            }
        }
    }

    private fun loadImportedSceneAssets(
        scenes: List<HistoricalScene>,
        template: VideoTemplate,
        importedMedia: List<ImportedSceneMedia>,
        ratio: VideoAspectRatio = VideoAspectRatio.LANDSCAPE_16_9,
    ): List<SceneVisualAsset> {
        val targetW = if (ratio == VideoAspectRatio.PORTRAIT_9_16) 512 else 896
        val targetH = if (ratio == VideoAspectRatio.PORTRAIT_9_16) 896 else 512
        val decodedCache = mutableMapOf<String, Pair<Bitmap, List<Bitmap>?>>()
        val usedKeys = mutableSetOf<String>()
        return scenes.mapIndexed { idx, scene ->
            val media = importedMedia[idx % importedMedia.size]
            val cached = decodedCache.getOrPut(media.localPath) {
                if (media.isVideo) {
                    val frames = extractVideoMotionFrames(media.localPath, targetCount = 14, ratio = ratio)
                    if (frames.isNotEmpty()) {
                        frames.first() to frames
                    } else {
                        val fallback = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                        drawScenicLayers(Canvas(fallback), targetW.toFloat(), targetH.toFloat(), idx, scene, template)
                        fallback to null
                    }
                } else {
                    val raw = decodeSampledBitmap(media.localPath, 1024, 1024)
                    val cropped = if (raw != null) {
                        val res = centerCropScale(raw, targetW, targetH)
                        if (res !== raw) raw.recycle()
                        res
                    } else {
                        Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).also {
                            drawScenicLayers(Canvas(it), targetW.toFloat(), targetH.toFloat(), idx, scene, template)
                        }
                    }
                    cropped to null
                }
            }
            val firstUse = usedKeys.add(media.localPath)
            val bmpCopy = if (firstUse) {
                cached.first
            } else {
                cached.first.copy(Bitmap.Config.ARGB_8888, false)
            }
            val framesCopy = cached.second?.let { list ->
                if (firstUse) list else list.map { f -> f.copy(Bitmap.Config.ARGB_8888, false) }
            }
            SceneVisualAsset(
                scene = scene,
                bitmap = bmpCopy,
                isAiRenderedImage = true,
                motionFrames = framesCopy,
                isImportedCustomMedia = !media.isVideo,
            )
        }
    }

    private fun extractVideoMotionFrames(
        videoPath: String,
        targetCount: Int,
        ratio: VideoAspectRatio = VideoAspectRatio.LANDSCAPE_16_9,
    ): List<Bitmap> {
        val retriever = MediaMetadataRetriever()
        val dstW = ratio.widthPx
        val dstH = ratio.heightPx
        return try {
            retriever.setDataSource(videoPath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(1000L) ?: 4000L
            val frames = mutableListOf<Bitmap>()
            val count = targetCount.coerceIn(4, 16)
            for (i in 0 until count) {
                val timeUs = ((durationMs * 1000L) * i) / count.coerceAtLeast(1)
                val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, dstW, dstH)
                } else {
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
                if (raw != null) {
                    val cropped = centerCropScale(raw, dstW, dstH)
                    if (cropped !== raw) raw.recycle()
                    frames.add(cropped)
                }
            }
            frames
        } catch (e: Exception) {
            Log.w(TAG, "Failed extracting frames from imported video $videoPath", e)
            emptyList()
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeSampledBitmap(path: String, reqW: Int, reqH: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var sample = 1
        while (opts.outWidth / sample > reqW * 2 || opts.outHeight / sample > reqH * 2) {
            sample *= 2
        }
        val loadOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(path, loadOpts)
    }

    private fun centerCropScale(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val srcRatio = src.width.toFloat() / src.height.coerceAtLeast(1)
        val dstRatio = targetW.toFloat() / targetH
        val (cropW, cropH) = if (srcRatio > dstRatio) {
            ((src.height * dstRatio).toInt().coerceAtLeast(1)) to src.height
        } else {
            src.width to ((src.width / dstRatio).toInt().coerceAtLeast(1))
        }
        val x = ((src.width - cropW) / 2).coerceAtLeast(0)
        val y = ((src.height - cropH) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(src, x, y, cropW, cropH)
        val scaled = Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
        if (scaled !== cropped) cropped.recycle()
        return scaled
    }

    private fun renderScenicBackdrops(
        scenes: List<HistoricalScene>,
        template: VideoTemplate,
        ratio: VideoAspectRatio = VideoAspectRatio.LANDSCAPE_16_9,
    ): List<SceneVisualAsset> {
        val width = if (ratio == VideoAspectRatio.PORTRAIT_9_16) 512 else 896
        val height = if (ratio == VideoAspectRatio.PORTRAIT_9_16) 896 else 512
        return scenes.mapIndexed { idx, scene ->
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawScenicLayers(canvas, width.toFloat(), height.toFloat(), idx, scene, template)
            SceneVisualAsset(scene = scene, bitmap = bmp, isAiRenderedImage = false)
        }
    }

    private fun drawScenicLayers(
        canvas: Canvas,
        w: Float,
        h: Float,
        idx: Int,
        scene: HistoricalScene? = null,
        template: VideoTemplate = VideoTemplate.SINEMATIK,
    ) {
        val env = scene?.sceneEnvironment ?: com.example.model.SceneEnvironment.VILLAGE

        // Natural, vibrant daytime / golden-hour / royal palettes instead of dark gold
        val skyColors: IntArray = when {
            env == com.example.model.SceneEnvironment.KINGDOM -> {
                intArrayOf(0xFF4A6FA5.toInt(), 0xFF8CB8E8.toInt(), 0xFFF5E6C8.toInt())
            }
            env == com.example.model.SceneEnvironment.OCEAN || env == com.example.model.SceneEnvironment.HARBOR -> {
                if (idx % 3 == 2) {
                    intArrayOf(0xFF2874C8.toInt(), 0xFF56B4E9.toInt(), 0xFFBBE8FF.toInt())
                } else {
                    intArrayOf(0xFF1F87E5.toInt(), 0xFF63C5F7.toInt(), 0xFFD9F3FF.toInt())
                }
            }
            env == com.example.model.SceneEnvironment.FOREST -> {
                intArrayOf(0xFF2F8FE0.toInt(), 0xFF7AD0F5.toInt(), 0xFFE2F7EA.toInt())
            }
            template == VideoTemplate.KLASIK -> {
                intArrayOf(0xFF3E8AD6.toInt(), 0xFF8FCBF4.toInt(), 0xFFFFE5B8.toInt())
            }
            else -> {
                intArrayOf(0xFF278CE3.toInt(), 0xFF6FC3F7.toInt(), 0xFFDCF4FF.toInt())
            }
        }

        val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, h * 0.78f, skyColors, floatArrayOf(0f, 0.58f, 1f), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w, h, skyPaint)

        // Bright natural sun with soft warm halo
        val sunX = w * (0.18f + 0.20f * (idx % 4))
        val sunY = h * 0.22f
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                sunX, sunY, w * 0.26f,
                intArrayOf(0xFFFFFCE0.toInt(), 0x88FFE99C.toInt(), Color.TRANSPARENT),
                floatArrayOf(0f, 0.35f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(sunX, sunY, w * 0.26f, glowPaint)
        canvas.drawCircle(sunX, sunY, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFF5B8.toInt() })

        // Distant layered natural hills (soft blue-green mountains & emerald hills)
        when (env) {
            com.example.model.SceneEnvironment.OCEAN -> {
                // Distant coastal sea cliffs
                drawRidgeLayer(canvas, w, h, baseY = h * 0.62f, amp = 42f, phase = idx * 1.1f, color = 0xFF5D7A8C.toInt())
            }
            com.example.model.SceneEnvironment.KINGDOM -> {
                // Palace courtyard horizon & sunlit mountain backdrop
                drawRidgeLayer(canvas, w, h, baseY = h * 0.56f, amp = 46f, phase = idx * 0.9f, color = 0xFF7B9AB8.toInt())
                drawRidgeLayer(canvas, w, h, baseY = h * 0.64f, amp = 28f, phase = idx * 1.6f, color = 0xFF4D8B55.toInt())
            }
            else -> {
                drawRidgeLayer(canvas, w, h, baseY = h * 0.56f, amp = 52f, phase = idx * 1.15f, color = 0xFF6B9EC2.toInt())
                drawRidgeLayer(canvas, w, h, baseY = h * 0.64f, amp = 32f, phase = idx * 1.85f + 0.8f, color = 0xFF4BA154.toInt())
            }
        }
    }

    private fun drawRidgeLayer(
        canvas: Canvas,
        w: Float,
        h: Float,
        baseY: Float,
        amp: Float,
        phase: Float,
        color: Int,
    ) {
        val path = Path().apply {
            moveTo(0f, h)
            lineTo(0f, baseY)
            var x = 0f
            while (x <= w) {
                val n = sin((x / w) * 4.5f + phase) * amp + cos((x / w) * 9.2f - phase) * (amp * 0.35f)
                lineTo(x, baseY - n)
                x += 24f
            }
            lineTo(w, h)
            close()
        }
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    }
}
