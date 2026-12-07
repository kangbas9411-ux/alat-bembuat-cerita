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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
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
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val TAG = "NarrationTtsAdapter"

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

        if (!config.economyMode && ttsCandidates.isNotEmpty()) {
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
            val fallback = synthesizeWithAndroidTts(text, targetDurationMs, voice, outputWavFile)
            return@withContext fallback.copy(
                usedFallback = true,
                notice = "Kuota/API TTS eksternal bermasalah (${lastErr?.message ?: "error"}); otomatis beralih ke TTS Perangkat (${voice.label}).",
            )
        }

        synthesizeWithAndroidTts(text, targetDurationMs, voice, outputWavFile)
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

        val elevenLabsApiKey = config.activeTtsCreditKeys
            .filter { it.platform.ttsProvider == TtsProviderOption.ELEVENLABS }
            .maxByOrNull { it.credits }
            ?.apiKey
            ?: config.ttsApiKey.takeIf { config.ttsProvider == TtsProviderOption.ELEVENLABS && it.isNotBlank() }

        // 1. Real neural voice cloning via ElevenLabs if user provided an ElevenLabs API key
        if (!config.economyMode && !elevenLabsApiKey.isNullOrBlank()) {
            val cloneAttempt = runCatching {
                if (clonedId.isNullOrBlank()) {
                    val sourceFile = File(customVoice.audioFilePath)
                    if (sourceFile.exists() && sourceFile.length() > 44L) {
                        clonedId = cloneVoiceOnElevenLabs(
                            apiKey = elevenLabsApiKey,
                            voiceName = "KisahLayar_${customVoice.label}",
                            sampleWavFile = sourceFile,
                        )
                        newlyClonedId = clonedId
                    }
                }
                val activeVoiceId = clonedId ?: throw IllegalStateException("ID kloning ElevenLabs kosong")
                callExternalTtsApi(
                    provider = TtsProviderOption.ELEVENLABS,
                    endpoint = "https://api.elevenlabs.io/v1/text-to-speech/$activeVoiceId",
                    apiKey = elevenLabsApiKey,
                    voice = config.narrationVoice,
                    text = text,
                    tempAudioFile = File(outputWavFile.parentFile, "ext_${outputWavFile.nameWithoutExtension}.mp3"),
                    outputWavFile = outputWavFile,
                )
            }
            if (cloneAttempt.isSuccess && outputWavFile.exists() && outputWavFile.length() > 44L) {
                val dur = readWavDurationMs(outputWavFile).coerceAtLeast(targetDurationMs)
                return TtsSynthesisResult(
                    wavFile = outputWavFile,
                    usedFallback = false,
                    providerLabel = "Kloning Suara ElevenLabs (${customVoice.label})",
                    durationMs = dur,
                    newlyClonedElevenLabsVoiceId = newlyClonedId,
                )
            } else {
                Log.w(TAG, "ElevenLabs voice cloning failed, falling back to acoustic TTS profile", cloneAttempt.exceptionOrNull())
            }
        }

        // 2. Unified Voice-Matched Android TTS + Calibrated WSOLA Transfer (identical in Preview & Scene 1..N)
        val synth = synthesizeCustomVoiceWithCalibratedTts(
            text = text,
            targetDurationMs = targetDurationMs,
            customVoice = customVoice,
            outputWavFile = outputWavFile,
            newlyClonedId = newlyClonedId,
        )
        if (synth != null) {
            return synth
        }

        // 3. Fallback when emulator/device has zero offline TTS engines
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
                    notice = "TTS teks perangkat tidak aktif; suara sambutan asli \"${customVoice.label}\" disisipkan di pembukaan (tambahkan kunci ElevenLabs untuk kloning narasi penuh).",
                )
            }
        }

        writeSilentWav(outputWavFile, durationMs = targetDurationMs, sampleRate = 44100)
        return TtsSynthesisResult(
            wavFile = outputWavFile,
            usedFallback = true,
            providerLabel = "Mode Hemat (Tanpa TTS Offline)",
            durationMs = targetDurationMs,
            notice = "Mesin TTS perangkat tidak tersedia untuk membacakan \"${customVoice.label}\"; pasang paket Bahasa Indonesia Google TTS atau tambahkan kunci ElevenLabs.",
        )
    }

    private suspend fun synthesizeCustomVoiceWithCalibratedTts(
        text: String,
        targetDurationMs: Long,
        customVoice: CustomVoiceEntry,
        outputWavFile: File,
        newlyClonedId: String? = null,
    ): TtsSynthesisResult? {
        val baseVoice = if (customVoice.preferMale) {
            NarrationVoiceOption.NARATOR_WIBAWA
        } else {
            NarrationVoiceOption.KISAH_HANGAT
        }
        val profileKey = "custom_${customVoice.id}_${customVoice.preferMale}"
        val pace = customVoice.speechPaceFactor.coerceIn(0.82f, 1.15f)

        var outcome = withTimeoutOrNull(18_000L) {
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

        if (!outcome.success || !outputWavFile.exists() || outputWavFile.length() <= 44L) {
            return null
        }

        // Calibrate base TTS F0 ONCE per actual Android voice engine signature so Preview and every scene get identical shiftFactor
        val f0CacheKey = "${outcome.chosenVoiceName ?: "default"}_${outcome.matchedNativeGender}_${customVoice.preferMale}"
        val baseTtsF0 = calibratedBaseF0ByVoice.getOrPut(f0CacheKey) {
            val rawMeasured = estimateMedianF0Hz(outputWavFile)
            val plausibleRange = if (outcome.matchedNativeGender && customVoice.preferMale) {
                85f..175f
            } else {
                170f..265f
            }
            if (rawMeasured != null && rawMeasured in plausibleRange) {
                rawMeasured
            } else {
                if (outcome.matchedNativeGender && customVoice.preferMale) 128f else 210f
            }
        }

        val targetF0 = if (customVoice.preferMale) {
            customVoice.medianF0Hz.coerceIn(95f, 170f)
        } else {
            customVoice.medianF0Hz.coerceIn(180f, 265f)
        }
        val shiftFactor = if (outcome.matchedNativeGender) {
            (targetF0 / baseTtsF0).coerceIn(0.88f, 1.16f)
        } else {
            (targetF0 / baseTtsF0).coerceIn(0.68f, 1.25f)
        }

        runCatching {
            applyCustomAcousticTransferToWav(
                wavFile = outputWavFile,
                shiftFactor = shiftFactor,
                warmthScore = customVoice.warmthScore,
            )
        }.onFailure { err ->
            Log.w(TAG, "Custom voice acoustic transfer failed, keeping clean TTS WAV", err)
        }
        val dur = readWavDurationMs(outputWavFile).coerceAtLeast(targetDurationMs)
        return TtsSynthesisResult(
            wavFile = outputWavFile,
            usedFallback = false,
            providerLabel = "Narasi Suara Kiriman (${customVoice.label} • ${targetF0.roundToInt()} Hz)",
            durationMs = dur,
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
            val result = synthesizeWithAndroidTts(
                text = sampleText,
                targetDurationMs = 1800L,
                voice = voice,
                outputWavFile = previewWav,
            )
            if (result.providerLabel.startsWith("Mode Hemat") || !previewWav.exists() || previewWav.length() <= 44L) {
                // Fallback direct speak if device TTS cannot synthesize to file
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

    private fun cloneVoiceOnElevenLabs(
        apiKey: String,
        voiceName: String,
        sampleWavFile: File,
    ): String {
        val wavMedia = "audio/wav".toMediaType()
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("name", voiceName.take(40))
            .addFormDataPart("description", "Suara narasi kiriman KisahLayar")
            .addFormDataPart("files", sampleWavFile.name, sampleWavFile.asRequestBody(wavMedia))
            .build()
        val req = Request.Builder()
            .url("https://api.elevenlabs.io/v1/voices/add")
            .addHeader("xi-api-key", apiKey)
            .post(body)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("ElevenLabs clone HTTP ${resp.code}")
            }
            val raw = resp.body?.string().orEmpty()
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

        val outBytes = ByteArray(pitched.size * 2)
        val outBb = ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN)
        var warmState = 0f
        var prevSample = 0f
        val warmMix = ((warmthScore - 0.5f) * 0.42f).coerceIn(-0.18f, 0.28f)
        for (i in pitched.indices) {
            val s = pitched[i]
            warmState = warmState * 0.80f + s * 0.20f
            val highDetail = s - prevSample
            prevSample = s
            val shaped = if (warmMix >= 0f) {
                s * (1f - warmMix * 0.4f) + warmState * warmMix
            } else {
                s + highDetail * (-warmMix * 0.55f)
            }
            outBb.putShort(
                shaped.roundToInt()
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
