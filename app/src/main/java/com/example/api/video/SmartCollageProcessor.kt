package com.example.api.video

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.util.Log
import com.example.model.HistoricalScene
import com.example.model.ImportedSceneMedia
import com.example.model.SceneEnvironment
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private const val TAG = "SmartCollageProcessor"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class CollageSplitOutcome(
    val mediaItems: List<ImportedSceneMedia>,
    val wasCollage: Boolean,
    val detectedPanelCount: Int,
    val detectionMethod: String,
)

data class StoryMediaMatchOutcome(
    val orderedMediaPerScene: List<ImportedSceneMedia>,
    val updatedMediaLibrary: List<ImportedSceneMedia>,
    val usedGeminiVision: Boolean,
    val summaryNote: String,
)

private data class DetectedPanelBox(
    val rect: Rect,
    val summary: String = "",
)

class SmartCollageProcessor {

    private val collageSchema = Schema.obj(
        properties = mapOf(
            "isCollage" to Schema.boolean(
                description = "true jika gambar terdiri dari 2 atau lebih panel/bingkai foto berbeda; false jika 1 foto tunggal."
            ),
            "panels" to Schema.array(
                description = "Daftar kotak pembatas panel kolase dari kiri-atas ke kanan-bawah",
                items = Schema.obj(
                    properties = mapOf(
                        "ymin" to Schema.integer(description = "Batas atas 0..1000"),
                        "xmin" to Schema.integer(description = "Batas kiri 0..1000"),
                        "ymax" to Schema.integer(description = "Batas bawah 0..1000"),
                        "xmax" to Schema.integer(description = "Batas kanan 0..1000"),
                        "summary" to Schema.string(description = "Deskripsi singkat isi visual panel (maks 80 karakter)"),
                    )
                )
            )
        )
    )

    private val storyMatchSchema = Schema.obj(
        properties = mapOf(
            "panelDescriptions" to Schema.array(
                description = "Ringkasan singkat isi visual untuk setiap gambar impor",
                items = Schema.obj(
                    properties = mapOf(
                        "mediaIndex" to Schema.integer(description = "Indeks gambar 0-based"),
                        "summary" to Schema.string(description = "Deskripsi singkat adegan di gambar (maks 70 karakter)"),
                    )
                )
            ),
            "sceneMatches" to Schema.array(
                description = "Pemetaan setiap adegan cerita ke gambar yang paling cocok dengan alur cerita",
                items = Schema.obj(
                    properties = mapOf(
                        "sceneIndex" to Schema.integer(description = "Indeks adegan cerita 0-based"),
                        "mediaIndex" to Schema.integer(description = "Indeks gambar yang paling cocok 0-based"),
                        "reason" to Schema.string(description = "Alasan singkat kecocokan gambar dengan alur cerita"),
                    )
                )
            )
        )
    )

    private fun buildModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema,
        tokens: Int = 4096,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = tokens
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
    )

    private val primaryCollageModel by lazy {
        buildModel("gemini-4-hydrogen", ThinkingLevel.LOW, collageSchema)
    }

    private val fallbackCollageModel by lazy {
        buildModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, collageSchema)
    }

    private val primaryMatchModel by lazy {
        buildModel("gemini-4-hydrogen", ThinkingLevel.LOW, storyMatchSchema, tokens = 6144)
    }

    private val fallbackMatchModel by lazy {
        buildModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, storyMatchSchema, tokens = 6144)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun runVisionWithFallback(
        economyMode: Boolean,
        primary: GenerativeModel,
        fallback: GenerativeModel,
        promptContent: com.google.firebase.ai.type.Content,
    ): String {
        suspend fun streamFrom(model: GenerativeModel): String {
            val sb = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) sb.append(delta)
            }
            return sb.toString()
        }

        if (economyMode) {
            return withTimeout(FALLBACK_TIMEOUT_MS) { streamFrom(fallback) }
        }

        return try {
            withTimeout(PRIMARY_TIMEOUT_MS) { streamFrom(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary vision model timed out; falling back", e)
            withTimeout(FALLBACK_TIMEOUT_MS) { streamFrom(fallback) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary vision model hit transient error; falling back", e)
            withTimeout(FALLBACK_TIMEOUT_MS) { streamFrom(fallback) }
        }
    }

    /**
     * Analyzes an imported image file. If it is a collage (bordered grid, asymmetric split,
     * or borderless multi-panel layout), automatically crops each panel into its own image file.
     */
    suspend fun splitCollageIfNeeded(
        rawMedia: ImportedSceneMedia,
        outputDir: File,
        economyMode: Boolean,
    ): CollageSplitOutcome = withContext(Dispatchers.Default) {
        if (rawMedia.isVideo) {
            return@withContext CollageSplitOutcome(
                mediaItems = listOf(rawMedia),
                wasCollage = false,
                detectedPanelCount = 1,
                detectionMethod = "video",
            )
        }

        val uprightBitmap = decodeUprightBitmap(rawMedia.localPath, maxDim = 2048)
            ?: return@withContext CollageSplitOutcome(
                mediaItems = listOf(rawMedia),
                wasCollage = false,
                detectedPanelCount = 1,
                detectionMethod = "decode_fallback",
            )

        try {
            // 1. Fast pixel-level recursive XY-cut gutter/border detector
            val gutterBoxes = detectPixelCollageRegions(uprightBitmap)
            if (gutterBoxes.size >= 2) {
                val croppedItems = saveCroppedPanels(
                    sourceBitmap = uprightBitmap,
                    boxes = gutterBoxes.map { DetectedPanelBox(it) },
                    sourceMedia = rawMedia,
                    outputDir = outputDir,
                )
                if (croppedItems.size >= 2) {
                    return@withContext CollageSplitOutcome(
                        mediaItems = croppedItems,
                        wasCollage = true,
                        detectedPanelCount = croppedItems.size,
                        detectionMethod = "pixel_gutter_grid",
                    )
                }
            }

            // 2. Multimodal Gemini Vision detector for borderless or irregular collages
            val visionBoxes = runCatching {
                detectCollageWithGeminiVision(uprightBitmap, economyMode)
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Gemini collage detection skipped/failed, checking edge valleys", err)
            }.getOrNull()

            if (visionBoxes != null && visionBoxes.size >= 2) {
                val refined = visionBoxes.map { box ->
                    val trimmed = trimSolidBorderMargins(uprightBitmap, box.rect)
                    box.copy(rect = trimmed)
                }.filter { it.rect.width() >= 72 && it.rect.height() >= 72 }

                if (refined.size >= 2) {
                    val croppedItems = saveCroppedPanels(
                        sourceBitmap = uprightBitmap,
                        boxes = refined,
                        sourceMedia = rawMedia,
                        outputDir = outputDir,
                    )
                    if (croppedItems.size >= 2) {
                        return@withContext CollageSplitOutcome(
                            mediaItems = croppedItems,
                            wasCollage = true,
                            detectedPanelCount = croppedItems.size,
                            detectionMethod = "gemini_vision_crop",
                        )
                    }
                }
            }

            // 3. Borderless uniform grid fallback (e.g. crisp sharp horizontal/vertical seam line)
            val seamBoxes = detectSharpSeamCollage(uprightBitmap)
            if (seamBoxes.size >= 2) {
                val croppedItems = saveCroppedPanels(
                    sourceBitmap = uprightBitmap,
                    boxes = seamBoxes.map { DetectedPanelBox(it) },
                    sourceMedia = rawMedia,
                    outputDir = outputDir,
                )
                if (croppedItems.size >= 2) {
                    return@withContext CollageSplitOutcome(
                        mediaItems = croppedItems,
                        wasCollage = true,
                        detectedPanelCount = croppedItems.size,
                        detectionMethod = "sharp_seam_grid",
                    )
                }
            }

            val singleSummary = visionBoxes?.firstOrNull()?.summary.orEmpty()
            CollageSplitOutcome(
                mediaItems = listOf(
                    if (singleSummary.isNotBlank()) rawMedia.copy(visualSummary = singleSummary) else rawMedia
                ),
                wasCollage = false,
                detectedPanelCount = 1,
                detectionMethod = "single_image",
            )
        } finally {
            if (!uprightBitmap.isRecycled) uprightBitmap.recycle()
        }
    }

    /**
     * Matches imported/cropped images to the story scenes so every episode receives
     * the panel that best fits its narrative plot & setting ("menyesuaikan gambar dngn alur ceritanya").
     */
    suspend fun matchMediaToStoryScenes(
        scenes: List<HistoricalScene>,
        media: List<ImportedSceneMedia>,
        economyMode: Boolean,
    ): StoryMediaMatchOutcome = withContext(Dispatchers.Default) {
        if (scenes.isEmpty() || media.isEmpty()) {
            return@withContext StoryMediaMatchOutcome(
                orderedMediaPerScene = emptyList(),
                updatedMediaLibrary = media,
                usedGeminiVision = false,
                summaryNote = "",
            )
        }

        if (media.size == 1) {
            val single = media.first().copy(
                matchedSceneIndex = 0,
                matchedSceneReason = "Gambar utama dipakai untuk rangkaian adegan",
            )
            return@withContext StoryMediaMatchOutcome(
                orderedMediaPerScene = scenes.map { single },
                updatedMediaLibrary = listOf(single),
                usedGeminiVision = false,
                summaryNote = "1 gambar diselaraskan ke ${scenes.size} adegan.",
            )
        }

        val visionOutcome = runCatching {
            matchWithGeminiVision(scenes, media, economyMode)
        }.onFailure { err ->
            if (err is CancellationException) throw err
            Log.w(TAG, "Gemini story-media matching failed, falling back to visual heuristic", err)
        }.getOrNull()

        if (visionOutcome != null) {
            return@withContext visionOutcome
        }

        matchWithVisualHeuristics(scenes, media)
    }

    private suspend fun detectCollageWithGeminiVision(
        bitmap: Bitmap,
        economyMode: Boolean,
    ): List<DetectedPanelBox> {
        val analysisBmp = scaleDownForVision(bitmap, maxDim = 960)
        try {
            val prompt = content {
                image(analysisBmp)
                text(
                    "Analisis apakah gambar ini merupakan KOLASE foto (terdiri dari 2 atau lebih panel/bingkai gambar berbeda " +
                        "seperti grid 2x2, 2x3, 3x2, 3x3, komik strip, atau susunan foto gabungan). " +
                        "Jika YA (isCollage=true), kembalikan koordinat kotak pembatas tiap panel dalam skala 0..1000 " +
                        "(ymin, xmin, ymax, xmax) berurutan dari kiri-atas ke kanan-bawah tanpa memotong subjek utama, " +
                        "dan tulis deskripsi singkat isi visual tiap panel dalam bahasa Indonesia. " +
                        "Jika ini hanya 1 foto tunggal utuh (bukan kolase), set isCollage=false."
                )
            }
            val jsonStr = runVisionWithFallback(
                economyMode = economyMode,
                primary = primaryCollageModel,
                fallback = fallbackCollageModel,
                promptContent = prompt,
            )
            if (jsonStr.isBlank()) return emptyList()

            val root = JSONObject(jsonStr)
            val isCollage = root.optBoolean("isCollage", false)
            val arr = root.optJSONArray("panels") ?: return emptyList()
            val w = bitmap.width
            val h = bitmap.height

            val parsed = mutableListOf<DetectedPanelBox>()
            for (i in 0 until arr.length().coerceAtMost(20)) {
                val obj = arr.optJSONObject(i) ?: continue
                val ymin = obj.optInt("ymin", 0).coerceIn(0, 980)
                val xmin = obj.optInt("xmin", 0).coerceIn(0, 980)
                val ymax = obj.optInt("ymax", 1000).coerceIn(ymin + 40, 1000)
                val xmax = obj.optInt("xmax", 1000).coerceIn(xmin + 40, 1000)
                val summary = obj.optString("summary", "").trim().take(90)
                val rect = Rect(
                    (xmin * w) / 1000,
                    (ymin * h) / 1000,
                    (xmax * w) / 1000,
                    (ymax * h) / 1000,
                )
                if (rect.width() >= (w * 0.14f) && rect.height() >= (h * 0.14f)) {
                    parsed.add(DetectedPanelBox(rect = rect, summary = summary))
                }
            }

            if (!isCollage && parsed.size < 2) {
                val summary = parsed.firstOrNull()?.summary.orEmpty()
                return if (summary.isNotBlank()) {
                    listOf(DetectedPanelBox(Rect(0, 0, w, h), summary))
                } else {
                    emptyList()
                }
            }

            // Sort top-to-bottom (row-grouped), left-to-right
            val rowTolerance = (h * 0.12f).toInt().coerceAtLeast(24)
            return parsed.sortedWith(
                compareBy<DetectedPanelBox> { it.rect.top / rowTolerance }
                    .thenBy { it.rect.left }
            )
        } finally {
            if (analysisBmp !== bitmap && !analysisBmp.isRecycled) {
                analysisBmp.recycle()
            }
        }
    }

    private suspend fun matchWithGeminiVision(
        scenes: List<HistoricalScene>,
        media: List<ImportedSceneMedia>,
        economyMode: Boolean,
    ): StoryMediaMatchOutcome {
        val candidateLimit = media.size.coerceAtMost(16)
        val thumbs = mutableListOf<Bitmap>()
        try {
            val prompt = content {
                text(
                    "Anda adalah editor film pintar. Cocokkan potongan gambar kolase berikut dengan urutan alur cerita adegan video di bawah ini. " +
                        "Setiap gambar punya GAMBAR_ID (0..${candidateLimit - 1}). Pilih gambar yang PALING SESUAI dengan suasana, tokoh, aksi, dan latar cerita di tiap adegan. " +
                        if (candidateLimit >= scenes.size) {
                            "Karena jumlah gambar cukup, usahakan setiap adegan mendapat gambar yang BERBEDA sesuai urutan kronologis cerita."
                        } else {
                            "Jika jumlah gambar lebih sedikit dari jumlah adegan, ulangi gambar yang paling relevan secara alami."
                        }
                )
                for (i in 0 until candidateLimit) {
                    val item = media[i]
                    val thumb = loadMediaThumbnail(item, maxDim = 288)
                    if (thumb != null) {
                        thumbs.add(thumb)
                        text("GAMBAR_ID=$i (${item.displayName}${if (item.visualSummary.isNotBlank()) " - ${item.visualSummary}" else ""}):")
                        image(thumb)
                    } else {
                        text("GAMBAR_ID=$i (${item.displayName})")
                    }
                }
                val scenesPrompt = buildString {
                    appendLine("\nDAFTAR ALUR ADEGAN CERITA (${scenes.size} adegan berurutan):")
                    scenes.forEachIndexed { idx, sc ->
                        appendLine(
                            "ADEGAN $idx: Judul=\"${sc.title}\" | Latar=${sc.sceneEnvironment.id} | " +
                                "Aksi=${sc.characterAction.id} | Visual=\"${sc.visualPrompt}\" | Narasi=\"${sc.narrationText}\""
                        )
                    }
                    appendLine("Tugas: Kembalikan panelDescriptions untuk tiap GAMBAR_ID, dan sceneMatches untuk SEMUA ${scenes.size} adegan (sceneIndex 0..${scenes.size - 1}).")
                }
                text(scenesPrompt)
            }

            val jsonStr = runVisionWithFallback(
                economyMode = economyMode,
                primary = primaryMatchModel,
                fallback = fallbackMatchModel,
                promptContent = prompt,
            )
            if (jsonStr.isBlank()) {
                throw IllegalStateException("Respons pencocokan gambar kosong.")
            }

            val root = JSONObject(jsonStr)
            val descMap = mutableMapOf<Int, String>()
            val descArray = root.optJSONArray("panelDescriptions")
            if (descArray != null) {
                for (i in 0 until descArray.length()) {
                    val obj = descArray.optJSONObject(i) ?: continue
                    val mIdx = obj.optInt("mediaIndex", -1)
                    val summary = obj.optString("summary", "").trim().take(80)
                    if (mIdx in media.indices && summary.isNotBlank()) {
                        descMap[mIdx] = summary
                    }
                }
            }

            val sceneAssignments = mutableMapOf<Int, Pair<Int, String>>()
            val matchArray = root.optJSONArray("sceneMatches")
            if (matchArray != null) {
                for (i in 0 until matchArray.length()) {
                    val obj = matchArray.optJSONObject(i) ?: continue
                    val sIdx = obj.optInt("sceneIndex", -1)
                    val mIdx = obj.optInt("mediaIndex", -1)
                    val reason = obj.optString("reason", "").trim().take(90)
                    if (sIdx in scenes.indices && mIdx in media.indices) {
                        sceneAssignments[sIdx] = mIdx to reason
                    }
                }
            }

            if (sceneAssignments.isEmpty()) {
                throw IllegalStateException("Tidak ada hasil pencocokan sceneMatches dari Gemini.")
            }

            val firstMatchedForMedia = mutableMapOf<Int, Pair<Int, String>>()
            val orderedForScenes = scenes.indices.map { sIdx ->
                val assigned = sceneAssignments[sIdx]
                val chosenMediaIdx = assigned?.first ?: (sIdx % media.size)
                val reason = assigned?.second.orEmpty().ifBlank { "Diselaraskan dengan Adegan ${sIdx + 1}" }
                firstMatchedForMedia.putIfAbsent(chosenMediaIdx, sIdx to reason)
                val base = media[chosenMediaIdx]
                base.copy(
                    visualSummary = descMap[chosenMediaIdx] ?: base.visualSummary,
                    matchedSceneIndex = sIdx,
                    matchedSceneReason = reason,
                )
            }

            val updatedLibrary = media.mapIndexed { mIdx, item ->
                val match = firstMatchedForMedia[mIdx]
                item.copy(
                    visualSummary = descMap[mIdx] ?: item.visualSummary,
                    matchedSceneIndex = match?.first,
                    matchedSceneReason = match?.second,
                )
            }

            return StoryMediaMatchOutcome(
                orderedMediaPerScene = orderedForScenes,
                updatedMediaLibrary = updatedLibrary,
                usedGeminiVision = true,
                summaryNote = "Gemini Vision menyesuaikan ${media.size} gambar ke ${scenes.size} adegan alur cerita.",
            )
        } finally {
            thumbs.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    private fun matchWithVisualHeuristics(
        scenes: List<HistoricalScene>,
        media: List<ImportedSceneMedia>,
    ): StoryMediaMatchOutcome {
        data class MediaFeatures(
            val index: Int,
            val blueRatio: Float,
            val greenRatio: Float,
            val warmRatio: Float,
            val brightness: Float,
        )

        val features = media.mapIndexed { idx, item ->
            val thumb = loadMediaThumbnail(item, maxDim = 96)
            if (thumb == null) {
                MediaFeatures(idx, 0.33f, 0.33f, 0.33f, 0.5f)
            } else {
                var blueDom = 0
                var greenDom = 0
                var warmDom = 0
                var lumSum = 0.0
                val total = (thumb.width * thumb.height).coerceAtLeast(1)
                val px = IntArray(total)
                thumb.getPixels(px, 0, thumb.width, 0, 0, thumb.width, thumb.height)
                thumb.recycle()
                for (c in px) {
                    val r = Color.red(c)
                    val g = Color.green(c)
                    val b = Color.blue(c)
                    lumSum += (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
                    if (b > r + 18 && b >= g) blueDom++
                    if (g > r + 12 && g > b + 6) greenDom++
                    if (r > b + 22 && r >= g) warmDom++
                }
                MediaFeatures(
                    index = idx,
                    blueRatio = blueDom.toFloat() / total,
                    greenRatio = greenDom.toFloat() / total,
                    warmRatio = warmDom.toFloat() / total,
                    brightness = (lumSum / total).toFloat(),
                )
            }
        }

        val usedIndices = mutableSetOf<Int>()
        val firstMatchForMedia = mutableMapOf<Int, Pair<Int, String>>()
        val orderedForScenes = scenes.mapIndexed { sIdx, scene ->
            val available = if (usedIndices.size < media.size) {
                features.filter { it.index !in usedIndices }
            } else {
                features
            }
            val best = available.maxByOrNull { feat ->
                val envScore = when (scene.sceneEnvironment) {
                    SceneEnvironment.OCEAN,
                    SceneEnvironment.HARBOR -> feat.blueRatio * 3.0f
                    SceneEnvironment.FOREST,
                    SceneEnvironment.VILLAGE -> feat.greenRatio * 2.8f + feat.brightness * 0.4f
                    SceneEnvironment.KINGDOM -> feat.warmRatio * 2.8f
                }
                val keywordScore = computeSummaryKeywordScore(
                    summary = media[feat.index].visualSummary,
                    scene = scene,
                )
                val orderProximity = 1f - (abs(feat.index.toFloat() / media.size - sIdx.toFloat() / scenes.size))
                envScore + keywordScore + orderProximity * 0.6f
            } ?: features[sIdx % features.size]

            usedIndices.add(best.index)
            val reason = "Cocok warna & suasana ${scene.sceneEnvironment.name.lowercase()} (${scene.title.take(24)})"
            firstMatchForMedia.putIfAbsent(best.index, sIdx to reason)
            media[best.index].copy(
                matchedSceneIndex = sIdx,
                matchedSceneReason = reason,
            )
        }

        val updatedLibrary = media.mapIndexed { idx, item ->
            val match = firstMatchForMedia[idx]
            item.copy(
                matchedSceneIndex = match?.first,
                matchedSceneReason = match?.second,
            )
        }

        return StoryMediaMatchOutcome(
            orderedMediaPerScene = orderedForScenes,
            updatedMediaLibrary = updatedLibrary,
            usedGeminiVision = false,
            summaryNote = "Gambar disesuaikan secara otomatis dengan suasana tiap adegan.",
        )
    }

    private fun computeSummaryKeywordScore(summary: String, scene: HistoricalScene): Float {
        if (summary.isBlank()) return 0f
        val sTokens = summary.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 3 }.toSet()
        val sceneTokens = "${scene.title} ${scene.visualPrompt} ${scene.narrationText}"
            .lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 }
            .toSet()
        val overlap = sTokens.intersect(sceneTokens).size
        return overlap * 0.85f
    }

    /**
     * Recursive XY-cut collage panel detector using uniform gutter bands (white, black, or solid dividers).
     */
    private fun detectPixelCollageRegions(bitmap: Bitmap): List<Rect> {
        val sampleMax = 640
        val scale = min(1f, sampleMax.toFloat() / max(bitmap.width, bitmap.height).coerceAtLeast(1))
        val sw = (bitmap.width * scale).toInt().coerceAtLeast(32)
        val sh = (bitmap.height * scale).toInt().coerceAtLeast(32)
        val small = Bitmap.createScaledBitmap(bitmap, sw, sh, true)
        val pixels = IntArray(sw * sh)
        small.getPixels(pixels, 0, sw, 0, 0, sw, sh)
        if (small !== bitmap) small.recycle()

        val root = Rect(0, 0, sw, sh)
        val smallRegions = splitRectRecursively(pixels, sw, sh, root, depth = 0)
        if (smallRegions.size < 2) return emptyList()

        val invScaleX = bitmap.width.toFloat() / sw.toFloat()
        val invScaleY = bitmap.height.toFloat() / sh.toFloat()

        val rowTol = (bitmap.height * 0.10f).toInt().coerceAtLeast(20)
        return smallRegions.map { r ->
            val fullRect = Rect(
                (r.left * invScaleX).toInt().coerceIn(0, bitmap.width - 1),
                (r.top * invScaleY).toInt().coerceIn(0, bitmap.height - 1),
                (r.right * invScaleX).toInt().coerceIn(1, bitmap.width),
                (r.bottom * invScaleY).toInt().coerceIn(1, bitmap.height),
            )
            trimSolidBorderMargins(bitmap, fullRect)
        }.filter {
            it.width() >= (bitmap.width * 0.13f) &&
                it.height() >= (bitmap.height * 0.13f)
        }.sortedWith(
            compareBy<Rect> { it.top / rowTol }.thenBy { it.left }
        )
    }

    private fun splitRectRecursively(
        pixels: IntArray,
        imgW: Int,
        imgH: Int,
        region: Rect,
        depth: Int,
    ): List<Rect> {
        if (depth >= 4) return listOf(region)
        val minW = (imgW * 0.13f).toInt().coerceAtLeast(34)
        val minH = (imgH * 0.13f).toInt().coerceAtLeast(34)
        if (region.width() < minW * 2 && region.height() < minH * 2) return listOf(region)

        val hCuts = if (region.height() >= minH * 2) {
            findUniformBands(pixels, imgW, region, horizontal = true, minSegment = minH)
        } else {
            emptyList()
        }
        if (hCuts.isNotEmpty()) {
            val subRects = sliceByCuts(region, hCuts, horizontal = true, minSegment = minH)
            if (subRects.size >= 2) {
                return subRects.flatMap { splitRectRecursively(pixels, imgW, imgH, it, depth + 1) }
            }
        }

        val vCuts = if (region.width() >= minW * 2) {
            findUniformBands(pixels, imgW, region, horizontal = false, minSegment = minW)
        } else {
            emptyList()
        }
        if (vCuts.isNotEmpty()) {
            val subRects = sliceByCuts(region, vCuts, horizontal = false, minSegment = minW)
            if (subRects.size >= 2) {
                return subRects.flatMap { splitRectRecursively(pixels, imgW, imgH, it, depth + 1) }
            }
        }

        return listOf(region)
    }

    private fun findUniformBands(
        pixels: IntArray,
        imgW: Int,
        region: Rect,
        horizontal: Boolean,
        minSegment: Int,
    ): List<IntRange> {
        val primaryStart = if (horizontal) region.top else region.left
        val primaryEnd = if (horizontal) region.bottom else region.right
        val crossStart = if (horizontal) region.left else region.top
        val crossEnd = if (horizontal) region.right else region.bottom
        val crossLen = (crossEnd - crossStart).coerceAtLeast(1)
        val primaryLen = primaryEnd - primaryStart
        if (primaryLen < minSegment * 2) return emptyList()

        val uniformLines = BooleanArray(primaryLen)

        for (i in 0 until primaryLen) {
            val coord = primaryStart + i
            var sumR = 0.0
            var sumG = 0.0
            var sumB = 0.0
            var count = 0
            val step = (crossLen / 72).coerceAtLeast(1)
            var c = crossStart + (crossLen * 0.03f).toInt()
            val limit = crossEnd - (crossLen * 0.03f).toInt()
            while (c < limit) {
                val px = if (horizontal) pixels[coord * imgW + c] else pixels[c * imgW + coord]
                sumR += Color.red(px)
                sumG += Color.green(px)
                sumB += Color.blue(px)
                count++
                c += step
            }
            if (count == 0) continue
            val mR = (sumR / count).toFloat()
            val mG = (sumG / count).toFloat()
            val mB = (sumB / count).toFloat()

            var diffSum = 0.0
            var outlierCount = 0
            c = crossStart + (crossLen * 0.03f).toInt()
            while (c < limit) {
                val px = if (horizontal) pixels[coord * imgW + c] else pixels[c * imgW + coord]
                val dr = abs(Color.red(px) - mR)
                val dg = abs(Color.green(px) - mG)
                val db = abs(Color.blue(px) - mB)
                val dist = dr + dg + db
                diffSum += dist
                if (dist > 44f) outlierCount++
                c += step
            }
            val meanDist = diffSum / count
            val outlierRatio = outlierCount.toFloat() / count.toFloat()
            uniformLines[i] = meanDist < 24.0 && outlierRatio < 0.11f
        }

        val rawBands = mutableListOf<IntRange>()
        var inBand = false
        var bandStart = 0
        for (i in 0 until primaryLen) {
            if (uniformLines[i]) {
                if (!inBand) {
                    inBand = true
                    bandStart = i
                }
            } else if (inBand) {
                inBand = false
                rawBands.add((primaryStart + bandStart)..(primaryStart + i - 1))
            }
        }
        if (inBand) {
            rawBands.add((primaryStart + bandStart)..(primaryEnd - 1))
        }

        // Keep only interior separator bands whose width is reasonable (<10% of region) and bordered by textured content
        val maxBandWidth = (primaryLen * 0.10f).toInt().coerceAtLeast(18)
        return rawBands.filter { band ->
            val bandW = band.last - band.first + 1
            val offsetFromStart = band.first - primaryStart
            val offsetFromEnd = primaryEnd - 1 - band.last
            bandW <= maxBandWidth &&
                offsetFromStart >= minSegment &&
                offsetFromEnd >= minSegment &&
                hasTexturedContentOnBothSides(pixels, imgW, region, band, horizontal)
        }
    }

    private fun hasTexturedContentOnBothSides(
        pixels: IntArray,
        imgW: Int,
        region: Rect,
        band: IntRange,
        horizontal: Boolean,
    ): Boolean {
        fun sampleSideVariance(posStart: Int, posEnd: Int): Float {
            val crossStart = if (horizontal) region.left else region.top
            val crossEnd = if (horizontal) region.right else region.bottom
            val step = ((crossEnd - crossStart) / 36).coerceAtLeast(1)
            var sum = 0.0
            var sumSq = 0.0
            var n = 0
            for (p in posStart..posEnd step 2) {
                var c = crossStart
                while (c < crossEnd) {
                    val px = if (horizontal) pixels[p * imgW + c] else pixels[c * imgW + p]
                    val lum = 0.299 * Color.red(px) + 0.587 * Color.green(px) + 0.114 * Color.blue(px)
                    sum += lum
                    sumSq += lum * lum
                    n++
                    c += step
                }
            }
            if (n < 4) return 0f
            val mean = sum / n
            return ((sumSq / n) - mean * mean).toFloat()
        }

        val beforeStart = (band.first - 14).coerceAtLeast(if (horizontal) region.top else region.left)
        val beforeEnd = (band.first - 3).coerceAtLeast(beforeStart)
        val afterStart = (band.last + 3).coerceAtMost((if (horizontal) region.bottom else region.right) - 1)
        val afterEnd = (band.last + 14).coerceAtMost((if (horizontal) region.bottom else region.right) - 1)

        val varBefore = sampleSideVariance(beforeStart, beforeEnd)
        val varAfter = sampleSideVariance(afterStart, afterEnd)
        return varBefore > 36f && varAfter > 36f
    }

    /**
     * Fallback for borderless grid collages (2x2, 3x3, 3x4, 4x4, up to 5x5) where adjacent photos touch directly:
     * detects repeating full-span sharp discontinuity lines at equal grid fractions 1/n..n-1/n.
     */
    private fun detectSharpSeamCollage(bitmap: Bitmap): List<Rect> {
        val sampleMax = 480
        val scale = min(1f, sampleMax.toFloat() / max(bitmap.width, bitmap.height).coerceAtLeast(1))
        val sw = (bitmap.width * scale).toInt().coerceAtLeast(48)
        val sh = (bitmap.height * scale).toInt().coerceAtLeast(48)
        val small = Bitmap.createScaledBitmap(bitmap, sw, sh, true)
        val pixels = IntArray(sw * sh)
        small.getPixels(pixels, 0, sw, 0, 0, sw, sh)
        if (small !== bitmap) small.recycle()

        val vSeams = findBestGridSharpSeams(pixels, sw, sh, horizontal = false)
        val hSeams = findBestGridSharpSeams(pixels, sw, sh, horizontal = true)
        if (vSeams.isEmpty() && hSeams.isEmpty()) return emptyList()

        val xSplits = (listOf(0) + vSeams + listOf(sw)).distinct().sorted()
        val ySplits = (listOf(0) + hSeams + listOf(sh)).distinct().sorted()
        if ((xSplits.size - 1) * (ySplits.size - 1) < 2) return emptyList()

        val invX = bitmap.width.toFloat() / sw
        val invY = bitmap.height.toFloat() / sh
        val rects = mutableListOf<Rect>()
        for (yi in 0 until ySplits.lastIndex) {
            for (xi in 0 until xSplits.lastIndex) {
                val r = Rect(
                    (xSplits[xi] * invX).toInt(),
                    (ySplits[yi] * invY).toInt(),
                    (xSplits[xi + 1] * invX).toInt(),
                    (ySplits[yi + 1] * invY).toInt(),
                )
                if (r.width() >= bitmap.width * 0.13f && r.height() >= bitmap.height * 0.13f) {
                    rects.add(trimSolidBorderMargins(bitmap, r))
                }
            }
        }
        return if (rects.size >= 2) rects else emptyList()
    }

    private fun findBestGridSharpSeams(
        pixels: IntArray,
        w: Int,
        h: Int,
        horizontal: Boolean,
    ): List<Int> {
        val len = if (horizontal) h else w
        val cross = if (horizontal) w else h
        if (len < 60) return emptyList()

        val diffs = FloatArray(len)
        val crossStart = (cross * 0.03f).toInt()
        val crossEnd = (cross * 0.97f).toInt()
        for (i in 2 until len - 2) {
            var sum = 0.0
            var cnt = 0
            for (c in crossStart until crossEnd step 2) {
                val p1 = if (horizontal) pixels[(i - 1) * w + c] else pixels[c * w + (i - 1)]
                val p2 = if (horizontal) pixels[i * w + c] else pixels[c * w + i]
                val d = abs(Color.red(p1) - Color.red(p2)) +
                    abs(Color.green(p1) - Color.green(p2)) +
                    abs(Color.blue(p1) - Color.blue(p2))
                sum += d
                cnt++
            }
            diffs[i] = if (cnt > 0) (sum / cnt).toFloat() else 0f
        }

        // Evaluate candidate grid counts n = 5, 4, 3, 2 (prefer higher grid count when every seam k/n is strongly confirmed)
        var bestCuts: List<Int> = emptyList()
        var bestScore = 0f

        for (n in 5 downTo 2) {
            val cuts = mutableListOf<Int>()
            var scoreSum = 0f
            var allValid = true
            val tol = (len * 0.042f).toInt().coerceAtLeast(4)

            for (k in 1 until n) {
                val target = ((len * k.toFloat()) / n.toFloat()).toInt()
                val lo = max(6, target - tol)
                val hi = min(len - 7, target + tol)
                var localBestPos = -1
                var localBestRatio = 0f
                for (i in lo..hi) {
                    val neighbors = (max(2, i - 8)..min(len - 3, i + 8))
                        .filter { abs(it - i) >= 3 }
                        .map { diffs[it] }
                    val neighborAvg = if (neighbors.isNotEmpty()) {
                        neighbors.average().toFloat().coerceAtLeast(2f)
                    } else {
                        12f
                    }
                    val ratio = diffs[i] / neighborAvg
                    val minDiffNeeded = if (n >= 3) 34f else 48f
                    val minRatioNeeded = if (n >= 3) 2.35f else 3.4f
                    if (diffs[i] > minDiffNeeded && ratio > minRatioNeeded && ratio > localBestRatio) {
                        localBestRatio = ratio
                        localBestPos = i
                    }
                }
                if (localBestPos < 0) {
                    allValid = false
                    break
                }
                cuts.add(localBestPos)
                scoreSum += localBestRatio
            }

            if (allValid && cuts.size == n - 1) {
                val weightedScore = scoreSum + n * 1.4f
                if (weightedScore > bestScore) {
                    bestScore = weightedScore
                    bestCuts = cuts
                }
            }
        }
        return bestCuts
    }

    private fun sliceByCuts(
        region: Rect,
        cuts: List<IntRange>,
        horizontal: Boolean,
        minSegment: Int,
    ): List<Rect> {
        val result = mutableListOf<Rect>()
        var cursor = if (horizontal) region.top else region.left
        val end = if (horizontal) region.bottom else region.right

        cuts.forEach { band ->
            if (band.first - cursor >= minSegment) {
                result.add(
                    if (horizontal) Rect(region.left, cursor, region.right, band.first)
                    else Rect(cursor, region.top, band.first, region.bottom)
                )
            }
            cursor = band.last + 1
        }
        if (end - cursor >= minSegment) {
            result.add(
                if (horizontal) Rect(region.left, cursor, region.right, end)
                else Rect(cursor, region.top, end, region.bottom)
            )
        }
        return result
    }

    private fun trimSolidBorderMargins(bitmap: Bitmap, rect: Rect): Rect {
        var left = rect.left.coerceIn(0, bitmap.width - 2)
        var top = rect.top.coerceIn(0, bitmap.height - 2)
        var right = rect.right.coerceIn(left + 2, bitmap.width)
        var bottom = rect.bottom.coerceIn(top + 2, bitmap.height)

        val maxTrimX = ((right - left) * 0.06f).toInt()
        val maxTrimY = ((bottom - top) * 0.06f).toInt()

        fun isUniformRow(y: Int): Boolean {
            val step = ((right - left) / 24).coerceAtLeast(1)
            val first = bitmap.getPixel(left + 2, y)
            val fr = Color.red(first)
            val fg = Color.green(first)
            val fb = Color.blue(first)
            var x = left
            while (x < right) {
                val p = bitmap.getPixel(x, y)
                if (abs(Color.red(p) - fr) + abs(Color.green(p) - fg) + abs(Color.blue(p) - fb) > 28) {
                    return false
                }
                x += step
            }
            return true
        }

        fun isUniformCol(x: Int): Boolean {
            val step = ((bottom - top) / 24).coerceAtLeast(1)
            val first = bitmap.getPixel(x, top + 2)
            val fr = Color.red(first)
            val fg = Color.green(first)
            val fb = Color.blue(first)
            var y = top
            while (y < bottom) {
                val p = bitmap.getPixel(x, y)
                if (abs(Color.red(p) - fr) + abs(Color.green(p) - fg) + abs(Color.blue(p) - fb) > 28) {
                    return false
                }
                y += step
            }
            return true
        }

        var trimmed = 0
        while (trimmed < maxTrimY && bottom - top > 40 && isUniformRow(top)) {
            top++
            trimmed++
        }
        trimmed = 0
        while (trimmed < maxTrimY && bottom - top > 40 && isUniformRow(bottom - 1)) {
            bottom--
            trimmed++
        }
        trimmed = 0
        while (trimmed < maxTrimX && right - left > 40 && isUniformCol(left)) {
            left++
            trimmed++
        }
        trimmed = 0
        while (trimmed < maxTrimX && right - left > 40 && isUniformCol(right - 1)) {
            right--
            trimmed++
        }
        return Rect(left, top, right, bottom)
    }

    private fun saveCroppedPanels(
        sourceBitmap: Bitmap,
        boxes: List<DetectedPanelBox>,
        sourceMedia: ImportedSceneMedia,
        outputDir: File,
    ): List<ImportedSceneMedia> {
        if (!outputDir.exists()) outputDir.mkdirs()
        val results = mutableListOf<ImportedSceneMedia>()
        val baseTs = System.currentTimeMillis()
        boxes.forEachIndexed { idx, box ->
            val r = box.rect
            val safeX = r.left.coerceIn(0, sourceBitmap.width - 2)
            val safeY = r.top.coerceIn(0, sourceBitmap.height - 2)
            val safeW = r.width().coerceIn(2, sourceBitmap.width - safeX)
            val safeH = r.height().coerceIn(2, sourceBitmap.height - safeY)
            runCatching {
                val crop = Bitmap.createBitmap(sourceBitmap, safeX, safeY, safeW, safeH)
                val panelId = "${sourceMedia.id}_p${idx + 1}_$baseTs"
                val panelFile = File(outputDir, "$panelId.jpg")
                FileOutputStream(panelFile).use { fos ->
                    crop.compress(Bitmap.CompressFormat.JPEG, 92, fos)
                }
                if (crop !== sourceBitmap && !crop.isRecycled) crop.recycle()
                results.add(
                    ImportedSceneMedia(
                        id = panelId,
                        localPath = panelFile.absolutePath,
                        isVideo = false,
                        displayName = "Panel ${idx + 1}",
                        visualSummary = box.summary,
                        sourceCollageName = sourceMedia.displayName,
                    )
                )
            }
        }
        return results
    }

    private fun decodeUprightBitmap(path: String, maxDim: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var sample = 1
        while (opts.outWidth / sample > maxDim * 2 || opts.outHeight / sample > maxDim * 2) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return null

        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return decoded
        }

        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    private fun scaleDownForVision(src: Bitmap, maxDim: Int): Bitmap {
        val longest = max(src.width, src.height)
        if (longest <= maxDim) return src
        val ratio = maxDim.toFloat() / longest.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    fun loadMediaThumbnail(media: ImportedSceneMedia, maxDim: Int = 288): Bitmap? {
        if (media.isVideo) {
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(media.localPath)
                val frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L)
                    ?: return null
                val scaled = scaleDownForVision(frame, maxDim)
                if (scaled !== frame) frame.recycle()
                scaled
            } catch (_: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
        val decoded = decodeUprightBitmap(media.localPath, maxDim) ?: return null
        val scaled = scaleDownForVision(decoded, maxDim)
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }
}
