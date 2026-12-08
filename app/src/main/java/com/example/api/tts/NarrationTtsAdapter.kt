package com.example.api.tts

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.model.CustomVoiceEntry
import com.example.model.LocalApiConfig
import com.example.model.NarrationMusicMood
import com.example.model.NarrationVoiceOption
import com.example.model.TtsProviderOption
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.SpeechMetadata
import com.google.firebase.ai.type.Voice as GeminiVoice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAG = "NarrationTtsAdapter"
private const val GEMINI_TTS_PRIMARY_MODEL = "gemini-3.8-flash-tts"
private const val GEMINI_TTS_FALLBACK_MODEL = "gemini-3.8-flash-lite-tts"
private const val GEMINI_TTS_TIMEOUT_MS = 24_000L

private val TRANSIENT_TTS_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_TTS_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_TTS_PHRASES = listOf(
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

data class GeminiTtsVoiceSpec(
    val voiceName: String,
    val style: String,
)

data class VoiceAcousticProfile(
    val medianF0Hz: Float,
    val preferMale: Boolean,
    val speechPaceFactor: Float,
    val warmthScore: Float,
)

data class TtsSynthesisResult(
    val wavFile: File,
    val usedFallback: Boolean,
    val providerLabel: String,
    val durationMs: Long,
    val notice: String? = null,
    val newlyClonedElevenLabsVoiceId: String? = null,
)

interface NarrationTtsAdapter {
    suspend fun synthesizeNarration(
        text: String,
        targetDurationMs: Long,
        config: LocalApiConfig,
        outputWavFile: File,
        sceneIndex: Int = 0,
    ): TtsSynthesisResult

    fun previewVoiceSample(voice: NarrationVoiceOption)

    fun previewCustomVoice(entry: CustomVoiceEntry)

    fun testNarrationSpeech(text: String, config: LocalApiConfig)

    fun previewMusicMood(mood: NarrationMusicMood, volume: Float = 0.28f)

    fun stopPreview()
}

class ModularNarrationTtsAdapter(
    private val context: Context,
) : NarrationTtsAdapter {

    private var previewTts: TextToSpeech? = null
    private var previewMediaPlayer: MediaPlayer? = null
    private var previewJob: Job? = null
    private val previewScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pinnedVoiceNameByKey = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val calibratedBaseF0ByVoice = java.util.concurrent.ConcurrentHashMap<String, Float>()
    private val cachedSpectralEnvelopeByKey = java.util.concurrent.ConcurrentHashMap<String, FloatArray>()
    private val cachedClonedElevenIdByProfileKey = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val geminiTtsModelCache = java.util.concurrent.ConcurrentHashMap<String, GenerativeModel>()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .build()
    }

    override suspend fun synthesizeNarration(
        text: String,
        targetDurationMs: Long,
        config: LocalApiConfig,
        outputWavFile: File,
        sceneIndex: Int,
    ): TtsSynthesisResult = withContext(Dispatchers.IO) {
        val selectedCustom = config.selectedCustomVoice
        if (selectedCustom != null) {
            return@withContext synthesizeWithCustomVoiceProfile(
                text = text,
                targetDurationMs = targetDurationMs,
                config = config,
                customVoice = selectedCustom,
                outputWavFile = outputWavFile,
                sceneIndex = sceneIndex,
            )
        }

        val voice = config.narrationVoice
        val poolTtsCandidates = config.activeTtsCreditKeys
            .sortedByDescending { it.credits }
            .mapNotNull { entry ->
                entry.platform.ttsProvider?.let { tp -> Triple(tp, entry.apiKey, entry.endpoint) }
            }
        val legacyTtsCandidate = if (config.ttsProvider != TtsProviderOption.ANDROID_NATIVE && config.ttsApiKey.isNotBlank()) {
            listOf(Triple(config.ttsProvider, config.ttsApiKey, config.ttsEndpoint))
        } else {
            emptyList()
        }
        val ttsCandidates = (poolTtsCandidates + legacyTtsCandidate).distinctBy { it.second }

        val shouldTryExternalTts = ttsCandidates.isNotEmpty() &&
            (!config.economyMode || config.ttsProvider != TtsProviderOption.ANDROID_NATIVE || poolTtsCandidates.isNotEmpty())
        var externalErrorNotice: String? = null
        if (shouldTryExternalTts) {
            var lastErr: Throwable? = null
            for ((candProvider, candKey, candEndpoint) in ttsCandidates) {
                val rawEndpoint = candEndpoint.ifBlank { candProvider.defaultEndpoint }
                val endpoint = if (candProvider == TtsProviderOption.ELEVENLABS &&
                    rawEndpoint == TtsProviderOption.ELEVENLABS.defaultEndpoint
                ) {
                    "https://api.elevenlabs.io/v1/text-to-speech/${voice.elevenLabsVoiceId}"
                } else {
                    rawEndpoint
                }
                val apiResult = runCatching {
                    callExternalTtsApi(
                        provider = candProvider,
                        endpoint = endpoint,
                        apiKey = candKey,
                        voice = voice,
                        text = text,
                        tempAudioFile = File(outputWavFile.parentFile, "ext_${outputWavFile.nameWithoutExtension}.mp3"),
                        outputWavFile = outputWavFile,
                    )
                }
                if (apiResult.isSuccess) {
                    val dur = readWavDurationMs(outputWavFile).coerceAtLeast(targetDurationMs)
                    return@withContext TtsSynthesisResult(
                        wavFile = outputWavFile,
                        usedFallback = false,
                        providerLabel = "${candProvider.label} (${voice.label})",
                        durationMs = dur,
                    )
                } else {
                    lastErr = apiResult.exceptionOrNull()
                    Log.w(TAG, "External TTS key failed, rotating if available", lastErr)
                }
            }
            externalErrorNotice = "API TTS eksternal gagal (${lastErr?.message ?: "error"}); beralih ke Gemini Studio TTS (${voice.label})."
        }

        // Primary built-in neural voice via Firebase AI Logic (Gemini 3.8 Flash TTS)
        val spec = resolveGeminiTtsVoiceAndStyle(voice, null)
        val geminiOk = synthesizeWithGeminiTts(
            text = text,
            voiceName = spec.voiceName,
            style = spec.style,
            outputWavFile = outputWavFile,
        )
        if (geminiOk) {
            val dur = readWavDurationMs(outputWavFile).coerceAtLeast(targetDurationMs)
            return@withContext TtsSynthesisResult(
                wavFile = outputWavFile,
                usedFallback = externalErrorNotice != null,
                providerLabel = "Gemini Studio TTS (${voice.label})",
                durationMs = dur,
                notice = externalErrorNotice,
            )
        }

        val fallback = synthesizeWithAndroidTts(text, targetDurationMs, voice, outputWavFile)
        return@withContext if (externalErrorNotice != null && fallback.notice == null) {
            fallback.copy(notice = externalErrorNotice)
        } else {
            fallback
        }
    }

    private suspend fun synthesizeWithCustomVoiceProfile(
        text: String,
        targetDurationMs: Long,
        config: LocalApiConfig,
        customVoice: CustomVoiceEntry,
        outputWavFile: File,
        sceneIndex: Int = 0,
    ): TtsSynthesisResult {
        var clonedId = customVoice.elevenLabsClonedVoiceId
        var newlyClonedId: String? = null

        val elevenLabsKeys = buildList {
            config.activeTtsCreditKeys
                .filter { it.platform.ttsProvider == TtsProviderOption.ELEVENLABS && it.apiKey.isNotBlank() }
                .sortedByDescending { it.credits }
                .forEach { add(it.apiKey) }
            if (config.ttsProvider == TtsProviderOption.ELEVENLABS && config.ttsApiKey.isNotBlank()) {
                add(config.ttsApiKey)
            }
        }.distinct()

        // 1. Real neural voice cloning via ElevenLabs across all active ElevenLabs keys (even when economyMode is true)
        var elevenLabsNotice: String? = null
        if (elevenLabsKeys.isNotEmpty()) {
            val cloneErrors = mutableListOf<String>()
            for ((keyIdx, apiKey) in elevenLabsKeys.withIndex()) {
                val perKeyCacheKey = "${customVoice.id}::${apiKey.takeLast(6)}"
                var candidateVoiceId = cachedClonedElevenIdByProfileKey[perKeyCacheKey]
                    ?: if (keyIdx == 0) clonedId else null

                val attempt = runCatching {
                    if (candidateVoiceId.isNullOrBlank()) {
                        candidateVoiceId = findExistingElevenLabsVoiceId(apiKey, customVoice.label)
                    }
                    if (candidateVoiceId.isNullOrBlank()) {
                        val sourceFile = File(customVoice.audioFilePath)
                        if (sourceFile.exists() && sourceFile.length() > 44L) {
                            candidateVoiceId = cloneVoiceOnElevenLabs(
                                apiKey = apiKey,
                                voiceName = "KisahLayar_${customVoice.label}",
                                sampleWavFile = sourceFile,
                            )
                        }
                    }
                    val activeVoiceId = candidateVoiceId
                        ?: throw IllegalStateException("ID suara ElevenLabs kosong")

                    cachedClonedElevenIdByProfileKey[perKeyCacheKey] = activeVoiceId
                    if (keyIdx == 0 && activeVoiceId != customVoice.elevenLabsClonedVoiceId) {
                        newlyClonedId = activeVoiceId
                    }

                    callExternalTtsApi(
                        provider = TtsProviderOption.ELEVENLABS,
                        endpoint = "https://api.elevenlabs.io/v1/text-to-speech/$activeVoiceId",
                        apiKey = apiKey,
                        voice = config.narrationVoice,
                        text = text,
                        tempAudioFile = File(outputWavFile.parentFile, "ext_${outputWavFile.nameWithoutExtension}.mp3"),
                        outputWavFile = outputWavFile,
                    )
                }
                if (attempt.isSuccess && outputWavFile.exists() && outputWavFile.length() > 44L) {
                    val dur = readWavDurationMs(outputWavFile).coerceAtLeast(targetDurationMs)
                    return TtsSynthesisResult(
                        wavFile = outputWavFile,
                        usedFallback = false,
                        providerLabel = "Kloning Suara ElevenLabs (${customVoice.label})",
                        durationMs = dur,
                        newlyClonedElevenLabsVoiceId = newlyClonedId,
                    )
                } else {
                    val msg = attempt.exceptionOrNull()?.message ?: "HTTP error"
                    cloneErrors.add("Kunci #${keyIdx + 1}: $msg")
                    Log.w(TAG, "ElevenLabs custom cloning key #${keyIdx + 1} failed", attempt.exceptionOrNull())
                }
            }
            if (cloneErrors.isNotEmpty()) {
                elevenLabsNotice = "ElevenLabs (${cloneErrors.joinToString("; ")}); memakai Gemini Studio + Profil Akustik ${customVoice.label}."
            }
        }

        // 2. Unified Gemini 3.8 Flash TTS (or Android offline fallback) + F0 & 6-Band Spectral Envelope Transfer
        val synth = synthesizeCustomVoiceWithCalibratedTts(
            text = text,
            targetDurationMs = targetDurationMs,
            customVoice = customVoice,
            outputWavFile = outputWavFile,
            newlyClonedId = newlyClonedId,
            extraNotice = elevenLabsNotice,
        )
        if (synth != null) {
            return synth
        }

        // 3. Fallback when device is offline and has zero offline TTS engines
        val sourceWav = File(customVoice.audioFilePath)
        if (sceneIndex == 0 && sourceWav.exists() && sourceWav.length() > 44L) {
            runCatching {
                writeSingleIntroSamplePaddedWav(
                    sourceWav = sourceWav,
                    targetDurationMs = targetDurationMs,
                    outputWavFile = outputWavFile,
                )
                return TtsSynthesisResult(
                    wavFile = outputWavFile,
                    usedFallback = true,
                    providerLabel = "Sambutan Suara Asli + Musik (${customVoice.label})",
                    durationMs = targetDurationMs,
                    notice = "TTS teks tidak aktif; suara sambutan asli \"${customVoice.label}\" disisipkan di pembukaan.",
                )
            }
        }

        writeSilentWav(outputWavFile, durationMs = targetDurationMs, sampleRate = 44100)
        return TtsSynthesisResult(
            wavFile = outputWavFile,
            usedFallback = true,
            providerLabel = "Mode Hemat (Tanpa TTS Offline)",
            durationMs = targetDurationMs,
            notice = "Mesin TTS tidak tersedia untuk membacakan \"${customVoice.label}\"; periksa internet atau pasang Google TTS Bahasa Indonesia.",
        )
    }

    private suspend fun synthesizeCustomVoiceWithCalibratedTts(
        text: String,
        targetDurationMs: Long,
        customVoice: CustomVoiceEntry,
        outputWavFile: File,
        newlyClonedId: String? = null,
        extraNotice: String? = null,
    ): TtsSynthesisResult? {
        val baseVoice = if (customVoice.preferMale) {
            NarrationVoiceOption.NARATOR_WIBAWA
        } else {
            NarrationVoiceOption.KISAH_HANGAT
        }
        val spec = resolveGeminiTtsVoiceAndStyle(baseVoice, customVoice)
        val geminiSuccess = synthesizeWithGeminiTts(
            text = text,
            voiceName = spec.voiceName,
            style = spec.style,
            outputWavFile = outputWavFile,
        )

        var usedGemini = geminiSuccess && outputWavFile.exists() && outputWavFile.length() > 44L
        var outcome = AndroidTtsSynthOutcome(
            success = usedGemini,
            matchedNativeGender = true,
            chosenVoiceName = if (usedGemini) "gemini_${spec.voiceName}" else null,
        )

        if (!usedGemini) {
            val profileKey = "custom_${customVoice.id}_${customVoice.preferMale}"
            val pace = customVoice.speechPaceFactor.coerceIn(0.84f, 1.14f)

            outcome = withTimeoutOrNull(18_000L) {
                runAndroidTtsToFile(
                    text = text,
                    voiceOption = baseVoice,
                    outputFile = outputWavFile,
                    speechRateOverride = pace,
                    neutralPitch = true,
                    allowVoiceOverride = true,
                    voicePinKey = profileKey,
                )
            } ?: AndroidTtsSynthOutcome(success = false, matchedNativeGender = false)

            if (!outcome.success || !outputWavFile.exists() || outputWavFile.length() <= 44L) {
                outcome = withTimeoutOrNull(14_000L) {
                    runAndroidTtsToFile(
                        text = text,
                        voiceOption = baseVoice,
                        outputFile = outputWavFile,
                        speechRateOverride = pace,
                        neutralPitch = true,
                        allowVoiceOverride = false,
                        voicePinKey = "${profileKey}_default",
                    )
                } ?: AndroidTtsSynthOutcome(success = false, matchedNativeGender = false)
            }
        }

        if (!outcome.success || !outputWavFile.exists() || outputWavFile.length() <= 44L) {
            return null
        }

        // Calibrate base TTS F0 ONCE per engine/voice signature so Tes Baca and every scene get identical shiftFactor
        val f0CacheKey = "${outcome.chosenVoiceName ?: "default"}_${outcome.matchedNativeGender}_${customVoice.preferMale}"
        val baseTtsF0 = calibratedBaseF0ByVoice.getOrPut(f0CacheKey) {
            val rawMeasured = estimateMedianF0Hz(outputWavFile)
            val plausibleRange = if (outcome.matchedNativeGender && customVoice.preferMale) {
                85f..175f
            } else {
                170f..290f
            }
            if (rawMeasured != null && rawMeasured in plausibleRange) {
                rawMeasured
            } else {
                if (outcome.matchedNativeGender && customVoice.preferMale) 128f else 220f
            }
        }

        val targetF0 = if (customVoice.preferMale) {
            customVoice.medianF0Hz.coerceIn(90f, 175f)
        } else {
            customVoice.medianF0Hz.coerceIn(175f, 295f)
        }
        val shiftFactor = when {
            usedGemini -> (targetF0 / baseTtsF0).coerceIn(0.84f, 1.22f)
            outcome.matchedNativeGender -> (targetF0 / baseTtsF0).coerceIn(0.82f, 1.26f)
            else -> (targetF0 / baseTtsF0).coerceIn(0.68f, 1.32f)
        }

        val refFile = File(customVoice.audioFilePath)
        val targetEnvelope = if (refFile.exists() && refFile.length() > 44L) {
            val envKey = "${refFile.absolutePath}:${refFile.length()}"
            cachedSpectralEnvelopeByKey.getOrPut(envKey) {
                computeSixBandSpectralEnvelopeFromFile(refFile)
            }
        } else {
            null
        }

        runCatching {
            applyCustomAcousticTransferToWav(
                wavFile = outputWavFile,
                shiftFactor = shiftFactor,
                warmthScore = customVoice.warmthScore,
                targetSpectralEnvelope = targetEnvelope,
            )
        }.onFailure { err ->
            Log.w(TAG, "Custom voice acoustic transfer failed, keeping clean TTS WAV", err)
        }
        val dur = readWavDurationMs(outputWavFile).coerceAtLeast(targetDurationMs)
        val engineTag = if (usedGemini) "Suara Studio Gemini + Profil" else "Narasi Suara Kiriman"
        return TtsSynthesisResult(
            wavFile = outputWavFile,
            usedFallback = !usedGemini,
            providerLabel = "$engineTag (${customVoice.label} • ${targetF0.roundToInt()} Hz)",
            durationMs = dur,
            notice = extraNotice,
            newlyClonedElevenLabsVoiceId = newlyClonedId,
        )
    }

    override fun previewCustomVoice(entry: CustomVoiceEntry) {
        stopPreview()
        val file = File(entry.audioFilePath)
        if (!file.exists() || file.length() <= 44L) return
        runCatching {
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener { player ->
                    runCatching { player.release() }
                    if (previewMediaPlayer === player) {
                        previewMediaPlayer = null
                    }
                }
                start()
            }
            previewMediaPlayer = mp
        }.onFailure { err ->
            Log.w(TAG, "Custom voice preview failed", err)
        }
    }

    override fun testNarrationSpeech(text: String, config: LocalApiConfig) {
        stopPreview()
        val cleanText = text.trim().ifBlank {
            val activeLabel = config.selectedCustomVoice?.label ?: config.narrationVoice.label
            "Salam sejarah Nusantara. Inilah tes pembacaan narasi menggunakan suara $activeLabel."
        }
        previewJob = previewScope.launch {
            val previewDir = File(context.cacheDir, "audio").apply { if (!exists()) mkdirs() }
            val testWav = File(previewDir, "test_narration_active.wav")
            val result = synthesizeNarration(
                text = cleanText,
                targetDurationMs = 2000L,
                config = config,
                outputWavFile = testWav,
                sceneIndex = 0,
            )
            if (result.providerLabel.startsWith("Mode Hemat") || !testWav.exists() || testWav.length() <= 44L) {
                if (config.selectedCustomVoice == null) {
                    withContext(Dispatchers.Main) {
                        speakDirectPreviewFallback(config.narrationVoice, cleanText)
                    }
                }
                return@launch
            }
            withContext(Dispatchers.Main) {
                runCatching {
                    val mp = MediaPlayer().apply {
                        setDataSource(testWav.absolutePath)
                        prepare()
                        setOnCompletionListener { player ->
                            runCatching { player.release() }
                            if (previewMediaPlayer === player) {
                                previewMediaPlayer = null
                            }
                        }
                        start()
                    }
                    previewMediaPlayer = mp
                }.onFailure { err ->
                    Log.w(TAG, "Test narration MediaPlayer failed", err)
                    if (config.selectedCustomVoice == null) {
                        speakDirectPreviewFallback(config.narrationVoice, cleanText)
                    }
                }
            }
        }
    }

    override fun previewVoiceSample(voice: NarrationVoiceOption) {
        stopPreview()
        val sampleText = if (voice.preferMale) {
            "Salam sejarah Nusantara. Inilah contoh suara pria ${voice.label}."
        } else {
            "Salam sejarah Nusantara. Inilah contoh suara wanita ${voice.label}."
        }
        previewJob = previewScope.launch {
            val previewDir = File(context.cacheDir, "audio").apply { if (!exists()) mkdirs() }
            val previewWav = File(previewDir, "preview_${voice.id}.wav")
            val spec = resolveGeminiTtsVoiceAndStyle(voice, null)
            val geminiOk = synthesizeWithGeminiTts(
                text = sampleText,
                voiceName = spec.voiceName,
                style = spec.style,
                outputWavFile = previewWav,
            )
            if (!geminiOk) {
                synthesizeWithAndroidTts(
                    text = sampleText,
                    targetDurationMs = 1800L,
                    voice = voice,
                    outputWavFile = previewWav,
                )
            }
            if (!previewWav.exists() || previewWav.length() <= 44L) {
                withContext(Dispatchers.Main) {
                    speakDirectPreviewFallback(voice, sampleText)
                }
                return@launch
            }
            withContext(Dispatchers.Main) {
                runCatching {
                    val mp = MediaPlayer().apply {
                        setDataSource(previewWav.absolutePath)
                        prepare()
                        setOnCompletionListener { player ->
                            runCatching { player.release() }
                            if (previewMediaPlayer === player) {
                                previewMediaPlayer = null
                            }
                        }
                        start()
                    }
                    previewMediaPlayer = mp
                }.onFailure { err ->
                    Log.w(TAG, "MediaPlayer preview failed, using direct TTS", err)
                    speakDirectPreviewFallback(voice, sampleText)
                }
            }
        }
    }

    private fun speakDirectPreviewFallback(voice: NarrationVoiceOption, sampleText: String) {
        var holder: TextToSpeech? = null
        holder = TextToSpeech(context.applicationContext) { status ->
            val tts = holder ?: return@TextToSpeech
            if (status == TextToSpeech.SUCCESS) {
                configureAndroidVoice(tts, voice)
                tts.speak(
                    sampleText,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "preview_${voice.id}",
                )
            } else {
                tts.shutdown()
            }
        }
        previewTts = holder
    }

    override fun previewMusicMood(mood: NarrationMusicMood, volume: Float) {
        stopPreview()
        if (mood == NarrationMusicMood.NONE) return
        previewJob = previewScope.launch {
            val previewDir = File(context.cacheDir, "audio").apply { if (!exists()) mkdirs() }
            val previewWav = File(previewDir, "preview_music_${mood.id}.wav")
            ProceduralMusicSynthesizer.writeSamplePreviewWav(
                mood = mood,
                volume = volume,
                outputWavFile = previewWav,
                durationMs = 4500L,
            )
            if (!previewWav.exists() || previewWav.length() <= 44L) return@launch
            withContext(Dispatchers.Main) {
                runCatching {
                    val mp = MediaPlayer().apply {
                        setDataSource(previewWav.absolutePath)
                        prepare()
                        setOnCompletionListener { player ->
                            runCatching { player.release() }
                            if (previewMediaPlayer === player) {
                                previewMediaPlayer = null
                            }
                        }
                        start()
                    }
                    previewMediaPlayer = mp
                }.onFailure { err ->
                    Log.w(TAG, "Music preview failed", err)
                }
            }
        }
    }

    override fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
        runCatching {
            previewMediaPlayer?.stop()
            previewMediaPlayer?.release()
        }
        previewMediaPlayer = null
        runCatching {
            previewTts?.stop()
            previewTts?.shutdown()
        }
        previewTts = null
    }

    @OptIn(PublicPreviewAPI::class)
    private fun getOrCreateGeminiTtsModel(modelName: String, voiceName: String): GenerativeModel {
        val key = "$modelName:$voiceName"
        return geminiTtsModelCache.getOrPut(key) {
            Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = modelName,
                generationConfig = generationConfig {
                    responseModalities = listOf(ResponseModality.AUDIO)
                    speechConfig = SpeechConfig(
                        voice = GeminiVoice(voiceName),
                        languageCode = "id-ID",
                    )
                },
            )
        }
    }

    private fun isTransientGeminiTtsFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_TTS_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_TTS_HTTP_REGEX.containsMatchIn(msg) ||
                TRANSIENT_TTS_PHRASES.any { it in msg }
        }
        return false
    }

    @OptIn(PublicPreviewAPI::class)
    private suspend fun synthesizeWithGeminiTts(
        text: String,
        voiceName: String,
        style: String,
        outputWavFile: File,
    ): Boolean {
        val cleanText = text.trim().replace('[', '(').replace(']', ')')
        if (cleanText.isBlank()) return false

        val prompt = content {
            text(cleanText, SpeechMetadata(speaker = null, style = style))
        }

        val audioBytes: ByteArray? = try {
            val primaryModel = getOrCreateGeminiTtsModel(GEMINI_TTS_PRIMARY_MODEL, voiceName)
            val response = try {
                withTimeout(GEMINI_TTS_TIMEOUT_MS) { primaryModel.generateContent(prompt) }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Gemini primary TTS timed out, failing over to lite TTS", e)
                val fallbackModel = getOrCreateGeminiTtsModel(GEMINI_TTS_FALLBACK_MODEL, voiceName)
                withTimeout(GEMINI_TTS_TIMEOUT_MS) { fallbackModel.generateContent(prompt) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientGeminiTtsFailure(e)) throw e
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Gemini primary TTS transient failure, failing over to lite TTS", e)
                val fallbackModel = getOrCreateGeminiTtsModel(GEMINI_TTS_FALLBACK_MODEL, voiceName)
                withTimeout(GEMINI_TTS_TIMEOUT_MS) { fallbackModel.generateContent(prompt) }
            }

            response.candidates.firstOrNull()?.content?.parts
                ?.filterIsInstance<InlineDataPart>()
                ?.firstOrNull { it.mimeType.startsWith("audio/") && it.inlineData.size > 44 }
                ?.inlineData
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Gemini 3.8 TTS unavailable, falling back to device TTS: ${e.message}")
            null
        }

        if (audioBytes == null || audioBytes.size <= 44) return false
        val tempRaw = File(outputWavFile.parentFile, "gemraw_${outputWavFile.nameWithoutExtension}.wav")
        return runCatching {
            tempRaw.writeBytes(audioBytes)
            convertAudioFileToNormalizedWav(tempRaw, outputWavFile)
            outputWavFile.exists() && outputWavFile.length() > 44L
        }.getOrElse { err ->
            Log.w(TAG, "Failed normalizing Gemini TTS WAV", err)
            false
        }.also {
            runCatching { tempRaw.delete() }
        }
    }

    private fun findExistingElevenLabsVoiceId(apiKey: String, label: String): String? {
        val req = Request.Builder()
            .url("https://api.elevenlabs.io/v1/voices")
            .addHeader("xi-api-key", apiKey)
            .get()
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val json = JSONObject(resp.body?.string().orEmpty())
                val arr = json.optJSONArray("voices") ?: return@use null
                val targetExact = "kisahlayar_$label".lowercase().trim()
                val targetLabel = label.lowercase().trim()
                var fallbackPartial: String? = null
                for (i in 0 until arr.length()) {
                    val v = arr.optJSONObject(i) ?: continue
                    val name = v.optString("name", "").lowercase().trim()
                    val vid = v.optString("voice_id", "")
                    if (vid.isBlank()) continue
                    if (name == targetExact || name == targetLabel) return@use vid
                    if (fallbackPartial == null && targetLabel.length >= 4 && targetLabel in name) {
                        fallbackPartial = vid
                    }
                }
                fallbackPartial
            }
        }.getOrNull()
    }

    private fun parseElevenLabsErrorMessage(rawBody: String, httpCode: Int): String {
        val parsed = runCatching {
            val obj = JSONObject(rawBody)
            val detail = obj.opt("detail")
            when (detail) {
                is JSONObject -> detail.optString("message").ifBlank { detail.optString("status") }
                is String -> detail
                else -> obj.optString("message")
            }
        }.getOrNull().orEmpty().trim()
        return if (parsed.isNotBlank()) "HTTP $httpCode ($parsed)" else "HTTP $httpCode"
    }

    private fun cloneVoiceOnElevenLabs(
        apiKey: String,
        voiceName: String,
        sampleWavFile: File,
    ): String {
        val isWav = sampleWavFile.extension.equals("wav", ignoreCase = true)
        val mediaType = (if (isWav) "audio/wav" else "audio/mpeg").toMediaType()
        val uploadName = if (isWav) "sample.wav" else "sample.mp3"
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("name", voiceName.take(40))
            .addFormDataPart("description", "Suara narasi kiriman KisahLayar")
            .addFormDataPart("files", uploadName, sampleWavFile.asRequestBody(mediaType))
            .build()
        val req = Request.Builder()
            .url("https://api.elevenlabs.io/v1/voices/add")
            .addHeader("xi-api-key", apiKey)
            .post(body)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(parseElevenLabsErrorMessage(raw, resp.code))
            }
            val json = JSONObject(raw)
            val id = json.optString("voice_id", "")
            if (id.isBlank()) throw IllegalStateException("voice_id tidak ditemukan")
            return id
        }
    }

    private fun callExternalTtsApi(
        provider: TtsProviderOption,
        endpoint: String,
        apiKey: String,
        voice: NarrationVoiceOption,
        text: String,
        tempAudioFile: File,
        outputWavFile: File,
    ) {
        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        val requestBuilder = Request.Builder().url(endpoint)

        val bodyJson = when (provider) {
            TtsProviderOption.ELEVENLABS -> {
                requestBuilder.addHeader("xi-api-key", apiKey)
                requestBuilder.addHeader("Accept", "audio/mpeg")
                JSONObject().apply {
                    put("text", text)
                    put("model_id", "eleven_multilingual_v2")
                    put(
                        "voice_settings",
                        JSONObject().apply {
                            put("stability", 0.45)
                            put("similarity_boost", 0.88)
                        },
                    )
                }.toString()
            }
            TtsProviderOption.OPENAI_COMPATIBLE,
            TtsProviderOption.ANDROID_NATIVE -> {
                requestBuilder.addHeader("Authorization", "Bearer $apiKey")
                JSONObject().apply {
                    put("model", "tts-1")
                    put("input", text)
                    put("voice", voice.openAiVoice)
                    put("speed", voice.speechRate.coerceIn(0.75f, 1.25f))
                    put("response_format", "mp3")
                }.toString()
            }
        }

        val request = requestBuilder.post(bodyJson.toRequestBody(jsonMedia)).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                if (provider == TtsProviderOption.ELEVENLABS) {
                    throw IllegalStateException(parseElevenLabsErrorMessage(errBody, response.code))
                }
                throw IllegalStateException("HTTP ${response.code}")
            }
            val bytes = response.body?.bytes()
                ?: throw IllegalStateException("Respons audio kosong")
            tempAudioFile.writeBytes(bytes)
        }

        decodeCompressedAudioToWav(tempAudioFile, outputWavFile)
        tempAudioFile.delete()
    }

    private data class AndroidTtsSynthOutcome(
        val success: Boolean,
        val matchedNativeGender: Boolean,
        val chosenVoiceName: String? = null,
    )

    private data class VoiceConfigOutcome(
        val matchedNativeGender: Boolean,
        val chosenVoiceName: String?,
    )

    private suspend fun synthesizeWithAndroidTts(
        text: String,
        targetDurationMs: Long,
        voice: NarrationVoiceOption,
        outputWavFile: File,
    ): TtsSynthesisResult {
        val outcome = withTimeoutOrNull(18_000L) {
            runAndroidTtsToFile(
                text = text,
                voiceOption = voice,
                outputFile = outputWavFile,
                voicePinKey = "builtin_${voice.id}",
            )
        } ?: AndroidTtsSynthOutcome(success = false, matchedNativeGender = false)

        if (outcome.success && outputWavFile.exists() && outputWavFile.length() > 44L) {
            // Jika perangkat tidak punya paket suara laki-laki bawaan (hanya ada suara perempuan),
            // turunkan formant & pitch suara secara bersih memakai WSOLA tanpa mengubah tempo bicara.
            if (voice.preferMale && !outcome.matchedNativeGender && voice.dspMaleShift < 0.98f) {
                runCatching {
                    applyMalePitchShiftToWav(outputWavFile, shiftFactor = voice.dspMaleShift)
                }.onFailure { err ->
                    Log.w(TAG, "Male DSP pitch shift failed, keeping raw TTS WAV", err)
                }
            }

            val dur = readWavDurationMs(outputWavFile).coerceAtLeast(targetDurationMs)
            return TtsSynthesisResult(
                wavFile = outputWavFile,
                usedFallback = true,
                providerLabel = "TTS Perangkat (${voice.label})",
                durationMs = dur,
            )
        }

        // If device/emulator has no TTS voice pack, write clean silent PCM WAV so MP4 muxing always succeeds
        writeSilentWav(outputWavFile, durationMs = targetDurationMs, sampleRate = 44100)
        return TtsSynthesisResult(
            wavFile = outputWavFile,
            usedFallback = true,
            providerLabel = "Mode Hemat (Audio Senyap Sinkron)",
            durationMs = targetDurationMs,
            notice = "Mesin TTS perangkat tidak tersedia di emulator; MP4 tetap dirakit dengan trek audio sinkron.",
        )
    }

    private fun isExplicitMaleVoice(v: Voice): Boolean =
        isExplicitMaleVoiceDescriptor("${v.name} ${v.features.orEmpty().joinToString(" ")}")

    private fun isExplicitFemaleVoice(v: Voice): Boolean =
        isExplicitFemaleVoiceDescriptor("${v.name} ${v.features.orEmpty().joinToString(" ")}")

    private fun configureAndroidVoice(
        tts: TextToSpeech,
        option: NarrationVoiceOption,
        speechRateOverride: Float? = null,
        neutralPitch: Boolean = false,
        allowVoiceOverride: Boolean = true,
        voicePinKey: String = "builtin_${option.id}",
    ): VoiceConfigOutcome {
        val idLocale = Locale.Builder().setLanguage("id").setRegion("ID").build()
        val idRes = tts.setLanguage(idLocale)
        if (idRes == TextToSpeech.LANG_MISSING_DATA || idRes == TextToSpeech.LANG_NOT_SUPPORTED) {
            val malayRes = tts.setLanguage(Locale.Builder().setLanguage("ms").setRegion("MY").build())
            if (malayRes == TextToSpeech.LANG_MISSING_DATA || malayRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.getDefault())
            }
        }

        var matchedNativeGender = !option.preferMale
        var chosenVoiceName: String? = null
        if (allowVoiceOverride) {
            runCatching {
                val candidates = tts.voices.orEmpty()
                    .filter { v ->
                        v.locale.language.equals("id", ignoreCase = true) ||
                            v.locale.language.equals("in", ignoreCase = true)
                    }
                    .sortedWith(compareBy<Voice>({ it.isNetworkConnectionRequired }, { it.name }))

                if (candidates.isNotEmpty()) {
                    val pinnedName = pinnedVoiceNameByKey[voicePinKey]
                    val pinnedMatch = pinnedName?.let { name -> candidates.firstOrNull { it.name == name } }
                    if (pinnedMatch != null) {
                        tts.voice = pinnedMatch
                        chosenVoiceName = pinnedMatch.name
                        matchedNativeGender = if (option.preferMale) {
                            isExplicitMaleVoice(pinnedMatch)
                        } else {
                            !isExplicitMaleVoice(pinnedMatch)
                        }
                    } else if (option.preferMale) {
                        val maleCandidates = candidates.filter { isExplicitMaleVoice(it) }
                        val bestMale = maleCandidates.firstOrNull { !it.isNetworkConnectionRequired }
                            ?: maleCandidates.firstOrNull()
                        if (bestMale != null) {
                            tts.voice = bestMale
                            chosenVoiceName = bestMale.name
                            pinnedVoiceNameByKey[voicePinKey] = bestMale.name
                            matchedNativeGender = true
                        } else {
                            val fallbackVoice = candidates.firstOrNull { !it.isNetworkConnectionRequired && !isExplicitFemaleVoice(it) }
                                ?: candidates.lastOrNull { !it.isNetworkConnectionRequired }
                                ?: candidates.last()
                            tts.voice = fallbackVoice
                            chosenVoiceName = fallbackVoice.name
                            pinnedVoiceNameByKey[voicePinKey] = fallbackVoice.name
                            matchedNativeGender = false
                        }
                    } else {
                        val femaleCandidates = candidates.filter { isExplicitFemaleVoice(it) }
                        val bestFemale = femaleCandidates.firstOrNull { !it.isNetworkConnectionRequired }
                            ?: femaleCandidates.firstOrNull()
                            ?: candidates.firstOrNull { !it.isNetworkConnectionRequired && !isExplicitMaleVoice(it) }
                            ?: candidates.first()
                        tts.voice = bestFemale
                        chosenVoiceName = bestFemale.name
                        pinnedVoiceNameByKey[voicePinKey] = bestFemale.name
                        matchedNativeGender = !isExplicitMaleVoice(bestFemale)
                    }
                }
            }
        } else {
            chosenVoiceName = runCatching { tts.voice?.name }.getOrNull()
        }

        val effectivePitch = when {
            neutralPitch -> 1.0f
            option.preferMale && matchedNativeGender -> (option.pitch / 0.85f).coerceIn(0.80f, 1.08f)
            option.preferMale && !matchedNativeGender -> 1.0f // WSOLA shifts F0 & formants cleanly afterward
            else -> option.pitch
        }
        tts.setPitch(effectivePitch)
        tts.setSpeechRate((speechRateOverride ?: option.speechRate).coerceIn(0.70f, 1.30f))
        return VoiceConfigOutcome(matchedNativeGender, chosenVoiceName)
    }

    private suspend fun runAndroidTtsToFile(
        text: String,
        voiceOption: NarrationVoiceOption,
        outputFile: File,
        speechRateOverride: Float? = null,
        neutralPitch: Boolean = false,
        allowVoiceOverride: Boolean = true,
        voicePinKey: String = "builtin_${voiceOption.id}",
    ): AndroidTtsSynthOutcome =
        suspendCancellableCoroutine { cont ->
            var ttsRef: TextToSpeech? = null
            var configOutcome = VoiceConfigOutcome(!voiceOption.preferMale, null)
            val utteranceId = UUID.randomUUID().toString()
            val listener = object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) {
                    if (id == utteranceId && cont.isActive) {
                        ttsRef?.shutdown()
                        cont.resume(
                            AndroidTtsSynthOutcome(
                                success = true,
                                matchedNativeGender = configOutcome.matchedNativeGender,
                                chosenVoiceName = configOutcome.chosenVoiceName,
                            )
                        )
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == utteranceId && cont.isActive) {
                        ttsRef?.shutdown()
                        cont.resume(
                            AndroidTtsSynthOutcome(
                                success = false,
                                matchedNativeGender = configOutcome.matchedNativeGender,
                                chosenVoiceName = configOutcome.chosenVoiceName,
                            )
                        )
                    }
                }
                override fun onError(id: String?, errorCode: Int) {
                    if (id == utteranceId && cont.isActive) {
                        ttsRef?.shutdown()
                        cont.resume(
                            AndroidTtsSynthOutcome(
                                success = false,
                                matchedNativeGender = configOutcome.matchedNativeGender,
                                chosenVoiceName = configOutcome.chosenVoiceName,
                            )
                        )
                    }
                }
            }

            ttsRef = TextToSpeech(context.applicationContext) { status ->
                val tts = ttsRef
                if (status != TextToSpeech.SUCCESS || tts == null) {
                    tts?.shutdown()
                    if (cont.isActive) cont.resume(AndroidTtsSynthOutcome(false, false))
                    return@TextToSpeech
                }
                configOutcome = configureAndroidVoice(
                    tts = tts,
                    option = voiceOption,
                    speechRateOverride = speechRateOverride,
                    neutralPitch = neutralPitch,
                    allowVoiceOverride = allowVoiceOverride,
                    voicePinKey = voicePinKey,
                )
                tts.setOnUtteranceProgressListener(listener)
                val params = Bundle()
                val res = tts.synthesizeToFile(text, params, outputFile, utteranceId)
                if (res != TextToSpeech.SUCCESS && cont.isActive) {
                    tts.shutdown()
                    cont.resume(
                        AndroidTtsSynthOutcome(
                            success = false,
                            matchedNativeGender = configOutcome.matchedNativeGender,
                            chosenVoiceName = configOutcome.chosenVoiceName,
                        )
                    )
                }
            }

            cont.invokeOnCancellation {
                runCatching { ttsRef?.stop(); ttsRef?.shutdown() }
            }
        }

    private fun applyCustomAcousticTransferToWav(
        wavFile: File,
        shiftFactor: Float,
        warmthScore: Float,
        targetSpectralEnvelope: FloatArray? = null,
    ) {
        if (!wavFile.exists() || wavFile.length() <= 44L) return
        val (mono, sampleRate) = readWavMonoFloats(wavFile) ?: return
        if (mono.size < sampleRate / 10) return

        val clampedShift = shiftFactor.coerceIn(0.60f, 1.45f)
        val pitched = if (abs(clampedShift - 1.0f) > 0.04f) {
            shiftFormantAndPitchWsola(mono, sampleRate, clampedShift)
        } else {
            mono
        }

        val eqShaped = if (targetSpectralEnvelope != null && targetSpectralEnvelope.size == SPECTRAL_BAND_CENTERS_HZ.size) {
            val synthEnv = computeSixBandSpectralEnvelope(pitched, sampleRate)
            applySixBandSpectralMatch(
                samples = pitched,
                sampleRate = sampleRate,
                synthEnvelope = synthEnv,
                targetEnvelope = targetSpectralEnvelope,
            )
        } else {
            val res = FloatArray(pitched.size)
            var warmState = 0f
            var prevSample = 0f
            val warmMix = ((warmthScore - 0.5f) * 0.42f).coerceIn(-0.18f, 0.28f)
            for (i in pitched.indices) {
                val s = pitched[i]
                warmState = warmState * 0.80f + s * 0.20f
                val highDetail = s - prevSample
                prevSample = s
                res[i] = if (warmMix >= 0f) {
                    s * (1f - warmMix * 0.4f) + warmState * warmMix
                } else {
                    s + highDetail * (-warmMix * 0.55f)
                }
            }
            res
        }

        // Prevent clipping after EQ/WSOLA
        var peak = 1f
        for (s in eqShaped) {
            val a = abs(s)
            if (a > peak) peak = a
        }
        val normScale = if (peak > 30500f) (30500f / peak) else 1f
        val outBytes = ByteArray(eqShaped.size * 2)
        val outBb = ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (i in eqShaped.indices) {
            outBb.putShort(
                (eqShaped[i] * normScale)
                    .roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            )
        }
        writePcm16Wav(wavFile, outBytes, sampleRate, 1)
    }

    private fun applyMalePitchShiftToWav(wavFile: File, shiftFactor: Float) {
        applyCustomAcousticTransferToWav(wavFile, shiftFactor.coerceIn(0.62f, 0.90f), warmthScore = 0.78f)
    }

    private fun shiftFormantAndPitchWsola(
        input: FloatArray,
        sampleRate: Int,
        shiftFactor: Float,
    ): FloatArray {
        val n = input.size
        val winSize = ((sampleRate * 0.024).toInt() and 0xFFFE).coerceIn(256, 2048)
        val ha = winSize / 2
        val hs = (ha / shiftFactor).roundToInt().coerceIn(16, winSize * 2)
        val tol = (sampleRate * 0.007).toInt().coerceIn(8, ha)
        val win = FloatArray(winSize) { k ->
            (0.5 * (1.0 - cos(2.0 * PI * k / winSize))).toFloat()
        }

        val compressedLen = (n * shiftFactor).roundToInt().coerceAtLeast(winSize + ha)
        val compressed = FloatArray(compressedLen)
        val normAcc = FloatArray(compressedLen)

        var outPos = 0
        var nomInPos = 0
        var prevBestInPos = 0

        while (outPos + winSize <= compressedLen && nomInPos + winSize <= n) {
            val chosenIn = if (outPos == 0) {
                0
            } else {
                val naturalContinuation = (prevBestInPos + ha).coerceIn(0, n - winSize)
                val minSearch = (nomInPos - tol).coerceIn(0, n - winSize)
                val maxSearch = (nomInPos + tol).coerceIn(minSearch, n - winSize)
                var bestOffset = nomInPos.coerceIn(minSearch, maxSearch)
                var bestScore = Float.NEGATIVE_INFINITY
                var candidate = minSearch
                while (candidate <= maxSearch) {
                    var dot = 0f
                    var normA = 1e-6f
                    var normB = 1e-6f
                    var k = 0
                    while (k < ha) {
                        val a = input[naturalContinuation + k]
                        val b = input[candidate + k]
                        dot += a * b
                        normA += a * a
                        normB += b * b
                        k += 4
                    }
                    val score = dot / sqrt(normA * normB)
                    if (score > bestScore) {
                        bestScore = score
                        bestOffset = candidate
                    }
                    candidate += 2
                }
                bestOffset
            }

            for (k in 0 until winSize) {
                val w = win[k]
                compressed[outPos + k] += input[chosenIn + k] * w
                normAcc[outPos + k] += w
            }

            prevBestInPos = chosenIn
            outPos += ha
            nomInPos += hs
        }

        for (i in 0 until compressedLen) {
            if (normAcc[i] > 0.05f) {
                compressed[i] /= normAcc[i]
            }
        }

        // Resample compressed back to original length n: matches target F0 & vocal formants while keeping speaking speed exact
        val validEnd = outPos.coerceIn(2, compressedLen)
        val output = FloatArray(n)
        for (i in 0 until n) {
            val pos = (i.toDouble() * (validEnd - 1)) / (n - 1).coerceAtLeast(1)
            val i0 = pos.toInt().coerceIn(0, validEnd - 1)
            val i1 = (i0 + 1).coerceIn(0, validEnd - 1)
            val frac = (pos - i0).toFloat()
            output[i] = compressed[i0] * (1f - frac) + compressed[i1] * frac
        }
        return output
    }

    companion object {
        private val SPECTRAL_BAND_CENTERS_HZ = floatArrayOf(180f, 420f, 900f, 1800f, 3400f, 5600f)

        fun resolveGeminiTtsVoiceAndStyle(
            voice: NarrationVoiceOption,
            customVoice: CustomVoiceEntry?,
        ): GeminiTtsVoiceSpec {
            if (customVoice != null) {
                return when (customVoice.id) {
                    "bundled_salma_1" -> GeminiTtsVoiceSpec(
                        voiceName = "Sulafat",
                        style = "warm, friendly, natural Indonesian female storyteller",
                    )
                    "bundled_salma_2" -> GeminiTtsVoiceSpec(
                        voiceName = "Laomedeia",
                        style = "bright, cheerful, upbeat, expressive young Indonesian female narrator",
                    )
                    "bundled_salma_3" -> GeminiTtsVoiceSpec(
                        voiceName = "Achernar",
                        style = "soft, gentle, soothing, calm Indonesian female narrator",
                    )
                    "bundled_suara_sambutan" -> GeminiTtsVoiceSpec(
                        voiceName = "Callirrhoe",
                        style = "welcoming, warm, conversational Indonesian female narrator",
                    )
                    "bundled_perawi_griyo" -> GeminiTtsVoiceSpec(
                        voiceName = "Gacrux",
                        style = "calm, mature, poised Indonesian female storyteller",
                    )
                    "bundled_suaraku_utama" -> GeminiTtsVoiceSpec(
                        voiceName = "Achird",
                        style = "warm, natural, friendly Indonesian male narrator",
                    )
                    "bundled_suaramu_hangat" -> GeminiTtsVoiceSpec(
                        voiceName = "Umbriel",
                        style = "relaxed, warm, sincere Indonesian male storyteller",
                    )
                    "bundled_suarami_mantap" -> GeminiTtsVoiceSpec(
                        voiceName = "Alnilam",
                        style = "firm, confident, clear Indonesian male narrator",
                    )
                    "bundled_susrasu_wibawa" -> GeminiTtsVoiceSpec(
                        voiceName = "Charon",
                        style = "authoritative, deep, informative Indonesian historical narrator",
                    )
                    "bundled_suaraku_studio_1" -> GeminiTtsVoiceSpec(
                        voiceName = "Iapetus",
                        style = "clear, articulate studio Indonesian male narrator",
                    )
                    "bundled_suaraku_studio_2" -> GeminiTtsVoiceSpec(
                        voiceName = "Schedar",
                        style = "even, steady, measured Indonesian male narrator",
                    )
                    "bundled_suaraku_studio_3" -> GeminiTtsVoiceSpec(
                        voiceName = "Orus",
                        style = "resonant, firm Indonesian male storyteller",
                    )
                    else -> if (customVoice.preferMale) {
                        val vName = if (customVoice.medianF0Hz < 125f) "Charon" else "Achird"
                        GeminiTtsVoiceSpec(
                            voiceName = vName,
                            style = "natural, clear, expressive Indonesian male narrator",
                        )
                    } else {
                        val vName = when {
                            customVoice.warmthScore < 0.46f -> "Zephyr"
                            customVoice.warmthScore > 0.62f -> "Sulafat"
                            else -> "Laomedeia"
                        }
                        GeminiTtsVoiceSpec(
                            voiceName = vName,
                            style = "natural, clear, expressive Indonesian female narrator",
                        )
                    }
                }
            }

            return when (voice) {
                NarrationVoiceOption.NARATOR_WIBAWA -> GeminiTtsVoiceSpec("Charon", "authoritative, deep, resonant Indonesian historical narrator")
                NarrationVoiceOption.DALANG_EPIK -> GeminiTtsVoiceSpec("Orus", "dramatic, solemn, epic Indonesian storyteller")
                NarrationVoiceOption.PANGLIMA_TEGAS -> GeminiTtsVoiceSpec("Alnilam", "firm, bold, energetic Indonesian commander narrator")
                NarrationVoiceOption.PRIA_DOKUMENTER -> GeminiTtsVoiceSpec("Iapetus", "clear, crisp documentary TV Indonesian male presenter")
                NarrationVoiceOption.PEMUDA_PETUALANG -> GeminiTtsVoiceSpec("Puck", "upbeat, lively, adventurous young Indonesian male narrator")
                NarrationVoiceOption.TETUA_BIJAK -> GeminiTtsVoiceSpec("Charon", "slow, wise, deep elderly Indonesian storyteller")
                NarrationVoiceOption.RAJA_KERATON -> GeminiTtsVoiceSpec("Schedar", "dignified, regal, calm royal Indonesian narrator")
                NarrationVoiceOption.PENCERITA_SERU -> GeminiTtsVoiceSpec("Fenrir", "excitable, enthusiastic, dynamic Indonesian male narrator")
                NarrationVoiceOption.KISAH_HANGAT -> GeminiTtsVoiceSpec("Sulafat", "warm, gentle, expressive Indonesian female narrator")
                NarrationVoiceOption.PENUTUR_MUDA -> GeminiTtsVoiceSpec("Laomedeia", "bright, cheerful, dynamic young Indonesian female narrator")
                NarrationVoiceOption.PUITIS_SENJA -> GeminiTtsVoiceSpec("Vindemiatrix", "soft, poetic, emotional, unhurried Indonesian female narrator")
                NarrationVoiceOption.ARSIP_DOKUMENTER -> GeminiTtsVoiceSpec("Kore", "firm, clear, neutral archival documentary Indonesian female narrator")
                NarrationVoiceOption.PUTRI_DONGENG -> GeminiTtsVoiceSpec("Leda", "youthful, melodious, charming Indonesian fairytale female narrator")
                NarrationVoiceOption.IBU_BIJAK -> GeminiTtsVoiceSpec("Achernar", "soft, mature, comforting Indonesian motherly narrator")
            }
        }

        private fun computeSixBandSpectralEnvelopeFromFile(wavFile: File): FloatArray {
            val (mono, sampleRate) = readWavMonoFloats(wavFile)
                ?: return FloatArray(SPECTRAL_BAND_CENTERS_HZ.size) { 1f / SPECTRAL_BAND_CENTERS_HZ.size }
            return computeSixBandSpectralEnvelope(mono, sampleRate)
        }

        fun computeSixBandSpectralEnvelope(samples: FloatArray, sampleRate: Int): FloatArray {
            val bandCount = SPECTRAL_BAND_CENTERS_HZ.size
            if (samples.isEmpty() || sampleRate <= 0) {
                return FloatArray(bandCount) { 1f / bandCount }
            }
            val analyzeLen = samples.size.coerceAtMost(sampleRate * 12)
            val energies = DoubleArray(bandCount)
            val q = 1.6

            for (b in 0 until bandCount) {
                val fc = SPECTRAL_BAND_CENTERS_HZ[b].toDouble().coerceAtMost(sampleRate * 0.42)
                val w0 = 2.0 * PI * fc / sampleRate.toDouble()
                val sinW = sin(w0)
                val cosW = cos(w0)
                val alpha = sinW / (2.0 * q)
                val b0 = alpha
                val b1 = 0.0
                val b2 = -alpha
                val a0 = 1.0 + alpha
                val a1 = -2.0 * cosW
                val a2 = 1.0 - alpha
                val nb0 = b0 / a0
                val nb1 = b1 / a0
                val nb2 = b2 / a0
                val na1 = a1 / a0
                val na2 = a2 / a0

                var x1 = 0.0
                var x2 = 0.0
                var y1 = 0.0
                var y2 = 0.0
                var acc = 1e-6
                for (i in 0 until analyzeLen) {
                    val x = samples[i].toDouble()
                    val y = nb0 * x + nb1 * x1 + nb2 * x2 - na1 * y1 - na2 * y2
                    x2 = x1
                    x1 = x
                    y2 = y1
                    y1 = y
                    acc += y * y
                }
                energies[b] = acc / analyzeLen.toDouble()
            }

            val total = energies.sum().coerceAtLeast(1e-6)
            return FloatArray(bandCount) { idx -> (energies[idx] / total).toFloat() }
        }

        fun applySixBandSpectralMatch(
            samples: FloatArray,
            sampleRate: Int,
            synthEnvelope: FloatArray,
            targetEnvelope: FloatArray,
        ): FloatArray {
            val bandCount = SPECTRAL_BAND_CENTERS_HZ.size
            if (samples.isEmpty() || synthEnvelope.size != bandCount || targetEnvelope.size != bandCount) {
                return samples
            }
            val rawDb = FloatArray(bandCount) { b ->
                val ratio = ((targetEnvelope[b] + 1e-4f) / (synthEnvelope[b] + 1e-4f)).toDouble()
                (10.0 * log10(ratio)).toFloat().coerceIn(-4.5f, 4.5f)
            }
            val meanDb = rawDb.average().toFloat()
            val work = samples.copyOf()
            val q = 1.4

            for (b in 0 until bandCount) {
                val dbGain = (rawDb[b] - meanDb).coerceIn(-4.5f, 4.5f)
                if (abs(dbGain) < 0.35f) continue
                val fc = SPECTRAL_BAND_CENTERS_HZ[b].toDouble().coerceAtMost(sampleRate * 0.42)
                val amp = 10.0.pow(dbGain.toDouble() / 40.0)
                val w0 = 2.0 * PI * fc / sampleRate.toDouble()
                val sinW = sin(w0)
                val cosW = cos(w0)
                val alpha = sinW / (2.0 * q)
                val b0 = 1.0 + alpha * amp
                val b1 = -2.0 * cosW
                val b2 = 1.0 - alpha * amp
                val a0 = 1.0 + alpha / amp
                val a1 = -2.0 * cosW
                val a2 = 1.0 - alpha / amp

                val nb0 = b0 / a0
                val nb1 = b1 / a0
                val nb2 = b2 / a0
                val na1 = a1 / a0
                val na2 = a2 / a0

                var x1 = 0.0
                var x2 = 0.0
                var y1 = 0.0
                var y2 = 0.0
                for (i in work.indices) {
                    val x = work[i].toDouble()
                    val y = nb0 * x + nb1 * x1 + nb2 * x2 - na1 * y1 - na2 * y2
                    x2 = x1
                    x1 = x
                    y2 = y1
                    y1 = y
                    work[i] = y.toFloat()
                }
            }
            return work
        }

        fun isExplicitMaleVoiceDescriptor(rawDescriptor: String): Boolean {
            val descriptor = rawDescriptor.lowercase()
            if ("female" in descriptor || "smtf" in descriptor || "woman" in descriptor) return false
            return listOf(
                "male",
                "smtm",
                "m00",
                "ardi",
                "damar",
                "bima",
                "-idd",
                "-ide",
                "-idb",
                "-idm",
                "_m_",
                "-m-",
                "standard-b",
                "standard-c",
                "wavenet-b",
                "wavenet-c",
                "pria",
                "laki",
            ).any { it in descriptor }
        }

        fun isExplicitFemaleVoiceDescriptor(rawDescriptor: String): Boolean {
            val descriptor = rawDescriptor.lowercase()
            return listOf(
                "female",
                "smtf",
                "f00",
                "woman",
                "sari",
                "dewi",
                "putri",
                "salma",
                "siti",
                "-dfz",
                "-idc",
                "-ida",
                "-idf",
                "_f_",
                "-f-",
                "standard-a",
                "standard-d",
                "wavenet-a",
                "wavenet-d",
                "wanita",
                "perempuan",
            ).any { it in descriptor }
        }

        private fun readWavMonoFloats(wavFile: File): Pair<FloatArray, Int>? {
            if (!wavFile.exists() || wavFile.length() <= 44L) return null
            val bytes = wavFile.readBytes()
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val channels = bb.getShort(22).toInt().coerceIn(1, 2)
            val sampleRate = bb.getInt(24).coerceIn(8000, 96000)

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

            val frameCount = dataSize / (2 * channels)
            if (frameCount <= 0) return null
            val mono = FloatArray(frameCount)
            for (i in 0 until frameCount) {
                val idx = dataOffset + i * 2 * channels
                if (idx + 1 < bytes.size) {
                    mono[i] = if (channels == 2 && idx + 3 < bytes.size) {
                        (bb.getShort(idx).toFloat() + bb.getShort(idx + 2).toFloat()) * 0.5f
                    } else {
                        bb.getShort(idx).toFloat()
                    }
                }
            }
            return mono to sampleRate
        }

        fun estimateMedianF0Hz(wavFile: File): Float? {
            val (mono, sampleRate) = readWavMonoFloats(wavFile) ?: return null
            return estimateF0FromSamples(mono, sampleRate)
        }

        private fun estimateF0FromSamples(mono: FloatArray, sampleRate: Int): Float? {
            val frameLen = (sampleRate * 0.032).toInt().coerceIn(256, 2048)
            val hop = frameLen / 2
            val minLag = (sampleRate / 340f).toInt().coerceAtLeast(16)
            val maxLag = (sampleRate / 75f).toInt().coerceAtMost(frameLen - 4)
            if (mono.size < frameLen + hop || maxLag <= minLag) return null

            val f0Candidates = mutableListOf<Float>()
            val lagStep = 2
            val lagCount = ((maxLag - minLag) / lagStep) + 1
            val corrs = FloatArray(lagCount)
            var pos = 0
            while (pos + frameLen <= mono.size && f0Candidates.size < 140) {
                var energy = 0.0
                for (i in 0 until frameLen) {
                    val s = mono[pos + i]
                    energy += s * s
                }
                val rms = sqrt(energy / frameLen)
                if (rms > 350.0) {
                    var maxCorr = 0f
                    var k = 0
                    var lag = minLag
                    while (lag <= maxLag && k < lagCount) {
                        var num = 0.0
                        var denA = 1e-6
                        var denB = 1e-6
                        val limit = frameLen - lag
                        var i = 0
                        while (i < limit) {
                            val a = mono[pos + i].toDouble()
                            val b = mono[pos + i + lag].toDouble()
                            num += a * b
                            denA += a * a
                            denB += b * b
                            i += 2
                        }
                        val corr = (num / sqrt(denA * denB)).toFloat()
                        corrs[k] = corr
                        if (corr > maxCorr) maxCorr = corr
                        lag += lagStep
                        k++
                    }
                    if (maxCorr > 0.45f) {
                        val peakThreshold = (maxCorr * 0.88f).coerceAtLeast(0.45f)
                        var chosenLag = -1
                        var idx = 0
                        while (idx < k) {
                            if (corrs[idx] >= peakThreshold) {
                                // Advance to the top of this first peak
                                var peakIdx = idx
                                while (peakIdx + 1 < k && corrs[peakIdx + 1] >= corrs[peakIdx]) {
                                    peakIdx++
                                }
                                chosenLag = minLag + peakIdx * lagStep
                                break
                            }
                            idx++
                        }
                        if (chosenLag > 0) {
                            f0Candidates.add(sampleRate.toFloat() / chosenLag.toFloat())
                        }
                    }
                }
                pos += hop
            }
            if (f0Candidates.isEmpty()) return null
            val sorted = f0Candidates.sorted()
            return sorted[sorted.size / 2].coerceIn(80f, 320f)
        }

        fun analyzeVoiceAudioProfile(wavFile: File): VoiceAcousticProfile {
            val parsed = readWavMonoFloats(wavFile)
                ?: return VoiceAcousticProfile(145f, true, 1.0f, 0.5f)
            val (mono, sampleRate) = parsed
            val medianF0 = estimateF0FromSamples(mono, sampleRate) ?: 145f
            val preferMale = medianF0 < 165f

            // Estimate warmth (low-pass vs high-frequency ratio) and speaking pace
            var lowEnergy = 1e-6
            var highEnergy = 1e-6
            var lp = 0f
            var prev = 0f
            var syllables = 0
            var inVoicedBurst = false
            val stepWin = (sampleRate * 0.025).toInt().coerceAtLeast(128)
            var idx = 0
            var activeSeconds = 0.0
            while (idx + stepWin <= mono.size) {
                var winEnergy = 0.0
                for (k in 0 until stepWin) {
                    val s = mono[idx + k]
                    winEnergy += s * s
                    lp = lp * 0.88f + s * 0.12f
                    val hp = s - prev
                    prev = s
                    lowEnergy += lp * lp
                    highEnergy += hp * hp
                }
                val rms = sqrt(winEnergy / stepWin)
                if (rms > 500.0) {
                    activeSeconds += stepWin.toDouble() / sampleRate.toDouble()
                    if (!inVoicedBurst) {
                        inVoicedBurst = true
                        syllables++
                    }
                } else {
                    inVoicedBurst = false
                }
                idx += stepWin
            }

            val warmth = ((lowEnergy / (lowEnergy + highEnergy)) * 1.35)
                .toFloat()
                .coerceIn(0.15f, 0.95f)
            val burstsPerSec = if (activeSeconds > 0.3) (syllables / activeSeconds).toFloat() else 3.2f
            val paceFactor = (0.88f + (burstsPerSec - 2.6f) * 0.06f).coerceIn(0.84f, 1.12f)

            return VoiceAcousticProfile(
                medianF0Hz = medianF0,
                preferMale = preferMale,
                speechPaceFactor = paceFactor,
                warmthScore = warmth,
            )
        }
        fun convertAudioFileToNormalizedWav(sourceFile: File, outputWavFile: File): Long {
            val rawHeader = ByteArray(12)
            val isRiffWav = sourceFile.length() > 44L && runCatching {
                sourceFile.inputStream().use { it.read(rawHeader) } == 12 &&
                    String(rawHeader, 0, 4) == "RIFF" &&
                    String(rawHeader, 8, 4) == "WAVE"
            }.getOrDefault(false)

            val tempRawWav = if (isRiffWav) {
                sourceFile
            } else {
                val decoded = File(outputWavFile.parentFile, "${outputWavFile.nameWithoutExtension}_dec.wav")
                decodeCompressedAudioToWav(sourceFile, decoded)
                decoded
            }

            try {
                val bytes = tempRawWav.readBytes()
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

                val srcFrames = (dataSize / (2 * channels)).coerceAtLeast(1)
                val srcMono = ShortArray(srcFrames)
                for (i in 0 until srcFrames) {
                    val idx = dataOffset + i * 2 * channels
                    if (idx + 1 < bytes.size) {
                        srcMono[i] = if (channels == 2 && idx + 3 < bytes.size) {
                            ((bb.getShort(idx).toInt() + bb.getShort(idx + 2).toInt()) / 2).toShort()
                        } else {
                            bb.getShort(idx)
                        }
                    }
                }

                val targetRate = 44100
                val outFrames = ((srcFrames.toDouble() * targetRate) / srcRate.toDouble())
                    .roundToInt()
                    .coerceAtLeast(targetRate / 2)
                val outBytes = ByteArray(outFrames * 2)
                val outBb = ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN)
                val ratio = srcRate.toDouble() / targetRate.toDouble()
                for (i in 0 until outFrames) {
                    val srcPos = i * ratio
                    val i0 = srcPos.toInt().coerceIn(0, srcFrames - 1)
                    val i1 = (i0 + 1).coerceIn(0, srcFrames - 1)
                    val frac = srcPos - i0
                    val sample = srcMono[i0] * (1.0 - frac) + srcMono[i1] * frac
                    outBb.putShort(
                        sample.roundToInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            .toShort()
                    )
                }
                writePcm16Wav(outputWavFile, outBytes, targetRate, 1)
                return readWavDurationMs(outputWavFile).coerceAtLeast(1000L)
            } finally {
                if (tempRawWav != sourceFile) {
                    runCatching { tempRawWav.delete() }
                }
            }
        }

        fun sliceOrLoopWavSegment(
            sourceWav: File,
            segmentIndex: Int,
            targetDurationMs: Long,
            outputWavFile: File,
        ): Long {
            val bytes = sourceWav.readBytes()
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val channels = bb.getShort(22).toInt().coerceIn(1, 2)
            val sampleRate = bb.getInt(24).coerceIn(8000, 96000)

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

            val srcFrames = (dataSize / (2 * channels)).coerceAtLeast(1)
            val srcMono = ShortArray(srcFrames)
            for (i in 0 until srcFrames) {
                val idx = dataOffset + i * 2 * channels
                if (idx + 1 < bytes.size) {
                    srcMono[i] = bb.getShort(idx)
                }
            }

            val safeDurMs = targetDurationMs.coerceIn(4000L, 18_000L)
            val outFrames = ((safeDurMs * sampleRate) / 1000L).toInt().coerceAtLeast(sampleRate)
            val startFrame = if (srcFrames > outFrames) {
                ((segmentIndex.toLong() * outFrames) % srcFrames).toInt()
            } else {
                0
            }
            val fadeSamples = (sampleRate * 0.015).toInt().coerceIn(64, outFrames / 8)
            val outBytes = ByteArray(outFrames * 2)
            val outBb = ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until outFrames) {
                val srcIdx = (startFrame + i) % srcFrames
                var sample = srcMono[srcIdx].toFloat()
                if (i < fadeSamples) {
                    sample *= (i.toFloat() / fadeSamples.toFloat())
                } else if (i > outFrames - fadeSamples) {
                    sample *= ((outFrames - i).toFloat() / fadeSamples.toFloat())
                }
                outBb.putShort(
                    sample.roundToInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                )
            }
            writePcm16Wav(outputWavFile, outBytes, sampleRate, 1)
            return safeDurMs
        }

        private fun decodeCompressedAudioToWav(sourceFile: File, outputWavFile: File) {
            val extractor = MediaExtractor()
            extractor.setDataSource(sourceFile.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) {
                extractor.release()
                throw IllegalStateException("Track audio tidak ditemukan")
            }

            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1

            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val pcmOut = ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var sawInputEos = false
            var sawOutputEos = false

            try {
                while (!sawOutputEos) {
                    if (!sawInputEos) {
                        val inIdx = codec.dequeueInputBuffer(10_000)
                        if (inIdx >= 0) {
                            val buf = codec.getInputBuffer(inIdx)!!
                            val sampleSize = extractor.readSampleData(buf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawInputEos = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            val chunk = ByteArray(info.size)
                            outBuf.position(info.offset)
                            outBuf.get(chunk)
                            pcmOut.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEos = true
                        }
                    }
                }
            } finally {
                codec.stop()
                codec.release()
                extractor.release()
            }

            writePcm16Wav(outputWavFile, pcmOut.toByteArray(), sampleRate, channels)
        }
        fun readWavDurationMs(wavFile: File): Long {
            if (!wavFile.exists() || wavFile.length() <= 44L) return 0L
            return runCatching {
                val header = ByteArray(44)
                wavFile.inputStream().use { it.read(header) }
                val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                val channels = bb.getShort(22).toInt().coerceAtLeast(1)
                val sampleRate = bb.getInt(24).coerceAtLeast(8000)
                val bitsPerSample = bb.getShort(34).toInt().coerceAtLeast(16)
                val dataBytes = (wavFile.length() - 44L).coerceAtLeast(0L)
                val bytesPerSec = sampleRate.toLong() * channels * (bitsPerSample / 8)
                (dataBytes * 1000L) / bytesPerSec.coerceAtLeast(1L)
            }.getOrDefault(0L)
        }

        fun writeSingleIntroSamplePaddedWav(
            sourceWav: File,
            targetDurationMs: Long,
            outputWavFile: File,
        ) {
            val (mono, sampleRate) = readWavMonoFloats(sourceWav) ?: run {
                writeSilentWav(outputWavFile, targetDurationMs, 44100)
                return
            }
            val totalFrames = ((targetDurationMs * sampleRate) / 1000L).toInt().coerceAtLeast(sampleRate)
            val copyFrames = mono.size.coerceAtMost(totalFrames)
            val fadeSamples = (sampleRate * 0.04).toInt().coerceIn(64, (copyFrames / 4).coerceAtLeast(64))
            val outBytes = ByteArray(totalFrames * 2)
            val bb = ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until copyFrames) {
                var s = mono[i] * 1.15f
                if (i < fadeSamples) s *= i.toFloat() / fadeSamples.toFloat()
                if (i > copyFrames - fadeSamples) s *= (copyFrames - i).toFloat() / fadeSamples.toFloat()
                bb.putShort(s.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
            }
            writePcm16Wav(outputWavFile, outBytes, sampleRate, 1)
        }

        fun writeSilentWav(outputFile: File, durationMs: Long, sampleRate: Int = 44100) {
            val totalSamples = ((durationMs * sampleRate) / 1000L).toInt().coerceAtLeast(sampleRate)
            val pcmBytes = ByteArray(totalSamples * 2)
            writePcm16Wav(outputFile, pcmBytes, sampleRate, 1)
        }

        fun writePcm16Wav(outputFile: File, pcmData: ByteArray, sampleRate: Int, channels: Int) {
            val byteRate = sampleRate * channels * 2
            val blockAlign = channels * 2
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray())
                putInt(36 + pcmData.size)
                put("WAVE".toByteArray())
                put("fmt ".toByteArray())
                putInt(16)
                putShort(1.toShort())
                putShort(channels.toShort())
                putInt(sampleRate)
                putInt(byteRate)
                putShort(blockAlign.toShort())
                putShort(16.toShort())
                put("data".toByteArray())
                putInt(pcmData.size)
            }.array()

            FileOutputStream(outputFile).use { fos ->
                fos.write(header)
                fos.write(pcmData)
            }
        }
    }
}
