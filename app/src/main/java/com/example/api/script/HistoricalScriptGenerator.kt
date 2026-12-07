package com.example.api.script

import android.util.Log
import com.example.model.CharacterAction
import com.example.model.CharacterRole
import com.example.model.GeneratedScriptResult
import com.example.model.HistoricalScene
import com.example.model.SceneEnvironment
import com.example.model.StoryMood
import com.example.model.SubtitleCue
import com.example.model.VideoTemplate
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
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiScriptGen"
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

interface HistoricalScriptGenerator {
    suspend fun generateScript(
        prompt: String,
        template: VideoTemplate,
        economyMode: Boolean,
        sceneCount: Int = 5,
    ): GeneratedScriptResult

    suspend fun assistPromptAndDraft(
        rawPrompt: String,
        template: VideoTemplate,
        economyMode: Boolean,
        sceneCount: Int = 5,
        mediaThumbnails: List<Pair<Int, android.graphics.Bitmap>> = emptyList(),
    ): GeneratedScriptResult
}

class GeminiHistoricalScriptGenerator : HistoricalScriptGenerator {

    private val scriptSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Judul singkat dramatis untuk seri kisah sejarah"),
            "eraLabel" to Schema.string(description = "Label era, abad, atau asal daerah sejarah"),
            "enhancedPrompt" to Schema.string(description = "Prompt utama sinematik lengkap dalam bahasa Indonesia untuk keseluruhan serial episode bersambung"),
            "scenes" to Schema.array(
                description = "Daftar prompt adegan bersambung (Bagian 1 sampai selesai) sesuai jumlah episode yang diminta",
                items = Schema.obj(
                    properties = mapOf(
                        "sceneTitle" to Schema.string(description = "Judul adegan singkat bagian ini (mis. Bagian 1: Perpisahan di Pantai)"),
                        "visualPrompt" to Schema.string(description = "Prompt visual detail & bersambung dalam bahasa Indonesia yang menyebut tokoh, ekspresi, aksi, dan latar berwarna alami"),
                        "narrationLine" to Schema.string(description = "Narasi bahasa Indonesia 1-2 kalimat yang menyambung mulus dengan adegan sebelum & sesudahnya (12-22 kata)"),
                        "eraTag" to Schema.string(description = "Tag tempat/suasana singkat"),
                        "durationSeconds" to Schema.integer(description = "Durasi adegan dalam detik, antara 4 dan 6"),
                        "characterRole" to Schema.enumeration(
                            values = listOf("TRAVELER", "MALIN_SAILOR", "MOTHER_ELDER", "WARRIOR", "KING_QUEEN"),
                            description = "Peran tokoh utama pada adegan ini",
                        ),
                        "characterAction" to Schema.enumeration(
                            values = listOf("WALKING", "SAILING", "KNEELING", "BATTLE", "SPEECH", "ROYAL_COURT"),
                            description = "Aksi animasi karakter pada adegan ini",
                        ),
                        "sceneEnvironment" to Schema.enumeration(
                            values = listOf("VILLAGE", "HARBOR", "OCEAN", "KINGDOM", "FOREST"),
                            description = "Latar tempat alami yang paling cocok untuk adegan ini",
                        ),
                        "sceneMood" to Schema.enumeration(
                            values = listOf("HAPPY", "SAD", "EPIC", "TENSE", "CALM"),
                            description = "Suasana emosi cerita pada adegan ini (HAPPY=ceria/senang, SAD=sedih/haru, EPIC=megah/heroik, TENSE=tegang/konflik, CALM=tenang/damai)",
                        ),
                    )
                )
            )
        )
    )

    private fun buildConfig(level: ThinkingLevel, tokens: Int = 4096) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = scriptSchema
        maxOutputTokens = tokens
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val systemPrompt = content {
        text(
            "Anda adalah sutradara serial animasi sejarah & legenda Nusantara bergaya kartun 3D Stickman yang berwarna alami, hidup, dan ekspresif. " +
                "Setiap cerita WAJIB disusun menjadi jumlah prompt adegan berurutan sesuai yang diminta pengguna yang saling bersambung ceritanya dari awal, perjalanan, konflik, puncak, hingga akhir, " +
                "dengan narasi bahasa Indonesia yang mengalir berkesinambungan."
        )
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW, tokens = 8192),
            systemInstruction = systemPrompt,
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL, tokens = 8192),
            systemInstruction = systemPrompt,
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun generateJsonStream(
        model: GenerativeModel,
        userContent: com.google.firebase.ai.type.Content,
    ): String {
        val buffer = StringBuilder()
        model.generateContentStream(userContent).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
        }
        return buffer.toString()
    }

    override suspend fun assistPromptAndDraft(
        rawPrompt: String,
        template: VideoTemplate,
        economyMode: Boolean,
        sceneCount: Int,
        mediaThumbnails: List<Pair<Int, android.graphics.Bitmap>>,
    ): GeneratedScriptResult {
        val count = sceneCount.coerceAtLeast(1)
        val cleaned = rawPrompt.trim()
        val effectiveTopic = if (cleaned.isBlank()) {
            if (mediaThumbnails.isNotEmpty()) {
                "Rangkai kisah sejarah atau legenda Nusantara yang paling cocok dengan rangkaian gambar yang dikirim pengguna"
            } else {
                "Pilih salah satu kisah sejarah atau legenda Nusantara yang terkenal (misalnya Gajah Mada, Laksamana Malahayati, Ratu Kalinyamat, atau Cut Nyak Dien)"
            }
        } else {
            cleaned
        }
        val assistPrompt = buildString {
            appendLine("Mode Asisten Prompt & Penulis Serial $count Episode Gemini.")
            appendLine("Input pengguna: $effectiveTopic")
            appendLine("Template visual dipilih: ${template.title} (${template.subtitle})")
            if (mediaThumbnails.isNotEmpty()) {
                appendLine("Pengguna sudah mengirim ${mediaThumbnails.size} potongan gambar/panel kolase. Sesuaikan alur cerita, adegan, dan narasi agar cocok dengan isi gambar tersebut!")
            }
            appendLine(
                "Tugas: Perkaya input pengguna menjadi 'enhancedPrompt' utama, lalu susun TEPAT $count prompt adegan berurutan yang saling bersambung " +
                    "(Bagian 1 sampai Bagian $count dari awal kisah, pengembaraan, kejayaan/ujian, konflik puncak, hingga akhir & pesan moral), " +
                    "lengkap dengan narasi bersambung, characterRole, characterAction, dan sceneEnvironment berwarna cerah alami."
            )
        }
        val multimodalRequest = if (mediaThumbnails.isNotEmpty()) {
            content {
                mediaThumbnails.take(12).forEach { (idx, bmp) ->
                    text("Gambar/Panel #${idx + 1}:")
                    image(bmp)
                }
                text(assistPrompt)
            }
        } else {
            content { text(assistPrompt) }
        }
        return executeScriptGeneration(
            userRequestContent = multimodalRequest,
            fallbackTitle = cleaned.ifBlank { "Kisah Nusantara" },
            economyMode = economyMode,
            targetCount = count,
        )
    }

    override suspend fun generateScript(
        prompt: String,
        template: VideoTemplate,
        economyMode: Boolean,
        sceneCount: Int,
    ): GeneratedScriptResult {
        val count = sceneCount.coerceAtLeast(1)
        val userRequest = buildString {
            appendLine("Tema / Prompt Sejarah: ${prompt.trim()}")
            appendLine("Gaya Template Visual: ${template.title} (${template.subtitle})")
            appendLine("Tugas: Buat TEPAT $count episode/adegan bersambung (Bagian 1 sampai Bagian $count) lengkap dengan visualPrompt tiap bagian, narasi bahasa Indonesia yang nyambung, characterRole, characterAction, dan sceneEnvironment.")
        }
        return executeScriptGeneration(
            userRequestContent = content { text(userRequest) },
            fallbackTitle = prompt.trim(),
            economyMode = economyMode,
            targetCount = count,
        )
    }

    private suspend fun executeScriptGeneration(
        userRequestContent: com.google.firebase.ai.type.Content,
        fallbackTitle: String,
        economyMode: Boolean,
        targetCount: Int,
    ): GeneratedScriptResult {
        val count = targetCount.coerceAtLeast(1)
        val jsonText = if (economyMode) {
            withTimeout(FALLBACK_TIMEOUT_MS) {
                generateJsonStream(fallbackModel, userRequestContent)
            }
        } else {
            try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    generateJsonStream(primaryModel, userRequestContent)
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model timed out; falling back to gemini-3.5-flash-lite", e)
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    generateJsonStream(fallbackModel, userRequestContent)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) throw e
                Log.w(TAG, "Primary model hit transient error; failing over to gemini-3.5-flash-lite", e)
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    generateJsonStream(fallbackModel, userRequestContent)
                }
            }
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("Gemini mengembalikan respons kosong.")
        }

        val root = JSONObject(jsonText)
        val title = root.optString("title", fallbackTitle).take(150).ifBlank { fallbackTitle }
        val eraLabel = root.optString("eraLabel", "Kisah Sejarah").take(80)
        val enhancedPrompt = root.optString("enhancedPrompt", title).take(480)
        val scenesJson = root.optJSONArray("scenes")
            ?: throw IllegalStateException("Struktur adegan tidak ditemukan dalam respons Gemini.")

        val scenes = mutableListOf<HistoricalScene>()
        val subtitles = mutableListOf<SubtitleCue>()
        var cursorMs = 0L

        val parsedLimit = scenesJson.length().coerceAtMost(count)
        for (i in 0 until parsedLimit) {
            val item = scenesJson.getJSONObject(i)
            val sceneTitle = item.optString("sceneTitle", "Bagian ${i + 1}")
            val visualPrompt = item.optString("visualPrompt", "$title - $sceneTitle")
            val narrationLine = item.optString("narrationLine", "").trim()
                .ifBlank { "Kisah $title berlanjut pada bagian ke-${i + 1}." }
            val eraTag = item.optString("eraTag", eraLabel)
            val durationSec = item.optInt("durationSeconds", 4).coerceIn(3, 6)
            val durationMs = durationSec * 1000L
            val role = CharacterRole.fromId(item.optString("characterRole", "TRAVELER"))
            val action = CharacterAction.fromId(item.optString("characterAction", "WALKING"))
            val env = SceneEnvironment.fromId(item.optString("sceneEnvironment", "VILLAGE"))
            val rawMood = item.optString("sceneMood", "").trim()
            val mood = if (rawMood.isNotBlank()) {
                StoryMood.fromId(rawMood)
            } else {
                StoryMood.inferFromTextAndAction(sceneTitle, visualPrompt, narrationLine, action, env)
            }

            scenes.add(
                HistoricalScene(
                    index = i,
                    title = sceneTitle,
                    visualPrompt = visualPrompt,
                    narrationText = narrationLine,
                    eraTag = eraTag,
                    durationMs = durationMs,
                    characterRole = role,
                    characterAction = action,
                    sceneEnvironment = env,
                    sceneMood = mood,
                )
            )
            subtitles.add(
                SubtitleCue(
                    startMs = cursorMs,
                    endMs = cursorMs + durationMs,
                    text = narrationLine,
                )
            )
            cursorMs += durationMs
        }

        // Guarantee exact connected count if Gemini returns fewer than requested
        val actionCycle = CharacterAction.entries
        val envCycle = SceneEnvironment.entries
        while (scenes.isNotEmpty() && scenes.size < count) {
            val idx = scenes.size
            val templateBase = scenes[idx % scenes.size]
            val extraDur = 4000L
            val nextAction = actionCycle[idx % actionCycle.size]
            val nextEnv = envCycle[idx % envCycle.size]
            val extraNarration = "Kelanjutan kisah $title memasuki babak ke-${idx + 1} dari $count bagian."
            scenes.add(
                templateBase.copy(
                    index = idx,
                    title = "Bagian ${idx + 1}: Babak Lanjutan",
                    visualPrompt = "${templateBase.visualPrompt} (kelanjutan adegan ${idx + 1}/$count dengan suasana baru)",
                    narrationText = extraNarration,
                    durationMs = extraDur,
                    characterAction = nextAction,
                    sceneEnvironment = nextEnv,
                    sceneMood = StoryMood.inferFromTextAndAction(
                        "Bagian ${idx + 1}: Babak Lanjutan",
                        templateBase.visualPrompt,
                        extraNarration,
                        nextAction,
                        nextEnv,
                    ),
                )
            )
            subtitles.add(SubtitleCue(startMs = cursorMs, endMs = cursorMs + extraDur, text = extraNarration))
            cursorMs += extraDur
        }

        if (scenes.isEmpty()) {
            throw IllegalStateException("Daftar adegan kosong.")
        }

        val fullNarration = scenes.joinToString(" ") { it.narrationText }
        return GeneratedScriptResult(
            title = title,
            eraLabel = eraLabel,
            fullNarration = fullNarration,
            scenes = scenes,
            subtitles = subtitles,
            source = if (economyMode) "fallback_hemat" else "gemini_ai",
            enhancedPrompt = enhancedPrompt,
        )
    }
}
