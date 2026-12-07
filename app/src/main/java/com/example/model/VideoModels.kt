package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class SubtitleCue(
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val text: String = "",
)

enum class VideoTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val primaryHex: Long,
    val accentHex: Long,
    val borderStyleName: String,
) {
    SINEMATIK(
        id = "sinematik",
        title = "Animasi 3D Natural",
        subtitle = "Kartun 3D berwarna cerah, langit biru & alami",
        primaryHex = 0xFF1F4E78,
        accentHex = 0xFF4BA3E3,
        borderStyleName = "Layar Natural 3D",
    ),
    KLASIK(
        id = "klasik",
        title = "Kartun Klasik",
        subtitle = "Ilustrasi cerita hangat & bingkai elegan",
        primaryHex = 0xFF281D15,
        accentHex = 0xFFD98A4E,
        borderStyleName = "Pigura Klasik",
    ),
    DOKUMENTER(
        id = "dokumenter",
        title = "Dokumenter Sejarah",
        subtitle = "Warna alami + penanda kronik waktu",
        primaryHex = 0xFF1E2930,
        accentHex = 0xFF8AB6D6,
        borderStyleName = "Arsip Kronik",
    ),
    WAYANG(
        id = "wayang",
        title = "Nusantara Cerah",
        subtitle = "Latar Nusantara berwarna & ornamen gunungan",
        primaryHex = 0xFF1D3B2A,
        accentHex = 0xFFF2C96B,
        borderStyleName = "Ornamen Nusantara",
    );

    companion object {
        fun fromId(id: String): VideoTemplate =
            entries.firstOrNull { it.id == id } ?: SINEMATIK
    }
}

enum class CaptionFontOption(val id: String, val label: String) {
    CINZEL("Cinzel", "Klasik Epik"),
    JAKARTA("Plus Jakarta Sans", "Modern Bulat"),
    MONO("JetBrains Mono", "Ketik Arsip");

    companion object {
        fun fromId(id: String): CaptionFontOption =
            entries.firstOrNull { it.id == id } ?: CINZEL
    }
}

enum class CaptionTextShape(val id: String, val label: String) {
    NORMAL("NORMAL", "Normal"),
    BOLD("BOLD", "Tebal Tegas"),
    ITALIC("ITALIC", "Miring Puitis"),
    UPPERCASE("UPPERCASE", "Kapital");

    companion object {
        fun fromId(id: String): CaptionTextShape =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: NORMAL
    }
}

enum class CaptionPositionOption(val id: String, val label: String) {
    BOTTOM("BOTTOM", "Bawah"),
    CENTER("CENTER", "Tengah"),
    TOP("TOP", "Atas");

    companion object {
        fun fromId(id: String): CaptionPositionOption =
            entries.firstOrNull { it.id == id } ?: BOTTOM
    }
}

enum class CaptionBoxStyleOption(val id: String, val label: String) {
    MINIMAL_SHADOW("MINIMAL_SHADOW", "Tanpa Kotak"),
    HIGHLIGHT_GOLD("HIGHLIGHT_GOLD", "Sorot Emas"),
    PILL_DARK("PILL_DARK", "Kotak Gelap");

    companion object {
        fun fromId(id: String): CaptionBoxStyleOption =
            entries.firstOrNull { it.id == id } ?: MINIMAL_SHADOW
    }
}

enum class TtsProviderOption(val id: String, val label: String, val defaultEndpoint: String) {
    ANDROID_NATIVE(
        id = "ANDROID_NATIVE",
        label = "TTS Perangkat Android (Gratis / Offline)",
        defaultEndpoint = "",
    ),
    ELEVENLABS(
        id = "ELEVENLABS",
        label = "ElevenLabs TTS API",
        defaultEndpoint = "https://api.elevenlabs.io/v1/text-to-speech/EXAVITQu4vr4xnSDxMaL",
    ),
    OPENAI_COMPATIBLE(
        id = "OPENAI_COMPATIBLE",
        label = "OpenAI / Custom TTS Endpoint",
        defaultEndpoint = "https://api.openai.com/v1/audio/speech",
    );

    companion object {
        fun fromId(id: String): TtsProviderOption =
            entries.firstOrNull { it.id == id } ?: ANDROID_NATIVE
    }
}

enum class VideoProviderOption(val id: String, val label: String, val defaultEndpoint: String) {
    FALLBACK_CANVAS(
        id = "FALLBACK_CANVAS",
        label = "Studio Kanvas Sejarah Lokal (Gratis / Tanpa Kuota)",
        defaultEndpoint = "",
    ),
    KIE_AI(
        id = "KIE_AI",
        label = "Kie.ai API (Veo 3.1 / Multi-Model)",
        defaultEndpoint = "https://api.kie.ai/api/v1/veo/generate",
    ),
    RUNWAY_COMPATIBLE(
        id = "RUNWAY_COMPATIBLE",
        label = "Runway-Compatible Text-to-Video API",
        defaultEndpoint = "https://api.dev.runwayml.com/v1/text_to_video",
    ),
    LUMA_COMPATIBLE(
        id = "LUMA_COMPATIBLE",
        label = "Luma / Custom Video Generation API",
        defaultEndpoint = "https://api.lumalabs.ai/dream-machine/v1/generations",
    ),
    VIDOGRID_API(
        id = "VIDOGRID_API",
        label = "VidoGrid Multi-Model API (Veo / Grok / Muse)",
        defaultEndpoint = "https://api.vidogrid.ai/v1/videos/generate",
    );

    companion object {
        fun fromId(id: String): VideoProviderOption =
            entries.firstOrNull { it.id == id } ?: FALLBACK_CANVAS
    }
}

enum class VidoGridModelOption(
    val id: String,
    val shortName: String,
    val label: String,
    val apiModelId: String,
) {
    VEO_3(
        id = "veo3",
        shortName = "Veo 3",
        label = "Veo 3 (Gratis walau 0 kredit)",
        apiModelId = "veo-3.1",
    ),
    GROK(
        id = "grok",
        shortName = "Grok",
        label = "Grok (Gratis walau 0 kredit)",
        apiModelId = "grok-video",
    );

    companion object {
        fun fromId(id: String): VidoGridModelOption =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: VEO_3
    }
}

enum class IntegratedPlatform(
    val id: String,
    val shortLabel: String,
    val displayName: String,
    val portalUrl: String,
    val videoProvider: VideoProviderOption? = null,
    val ttsProvider: TtsProviderOption? = null,
) {
    KIE_AI(
        id = "KIE_AI",
        shortLabel = "Kie.ai",
        displayName = "Kie.ai API (Veo 3.1)",
        portalUrl = "https://kie.ai/api-key",
        videoProvider = VideoProviderOption.KIE_AI,
    ),
    VIDOGRID(
        id = "VIDOGRID",
        shortLabel = "VidoGrid",
        displayName = "VidoGrid API (Veo 3 / Grok)",
        portalUrl = "https://vidogrid.ai/profile/integration",
        videoProvider = VideoProviderOption.VIDOGRID_API,
    ),
    RUNWAY(
        id = "RUNWAY",
        shortLabel = "Runway",
        displayName = "Runway API",
        portalUrl = "https://dev.runwayml.com/",
        videoProvider = VideoProviderOption.RUNWAY_COMPATIBLE,
    ),
    LUMA(
        id = "LUMA",
        shortLabel = "Luma",
        displayName = "Luma API",
        portalUrl = "https://platform.lumalabs.ai/",
        videoProvider = VideoProviderOption.LUMA_COMPATIBLE,
    ),
    ELEVENLABS(
        id = "ELEVENLABS",
        shortLabel = "ElevenLabs",
        displayName = "ElevenLabs TTS",
        portalUrl = "https://elevenlabs.io/app/settings/api-keys",
        ttsProvider = TtsProviderOption.ELEVENLABS,
    ),
    OPENAI_TTS(
        id = "OPENAI_TTS",
        shortLabel = "OpenAI",
        displayName = "OpenAI / Custom TTS",
        portalUrl = "https://platform.openai.com/api-keys",
        ttsProvider = TtsProviderOption.OPENAI_COMPATIBLE,
    );

    val defaultEndpoint: String
        get() = videoProvider?.defaultEndpoint ?: ttsProvider?.defaultEndpoint.orEmpty()

    val isVideoPlatform: Boolean
        get() = videoProvider != null

    val isTtsPlatform: Boolean
        get() = ttsProvider != null

    val supportsLiveBalanceSync: Boolean
        get() = this == KIE_AI || this == ELEVENLABS || this == RUNWAY

    companion object {
        fun fromId(id: String, fallbackProvider: VideoProviderOption = VideoProviderOption.KIE_AI): IntegratedPlatform {
            val matched = entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
            if (matched != null) return matched
            return when (fallbackProvider) {
                VideoProviderOption.VIDOGRID_API -> VIDOGRID
                VideoProviderOption.RUNWAY_COMPATIBLE -> RUNWAY
                VideoProviderOption.LUMA_COMPATIBLE -> LUMA
                else -> KIE_AI
            }
        }

        fun fromVideoProvider(provider: VideoProviderOption): IntegratedPlatform = when (provider) {
            VideoProviderOption.VIDOGRID_API -> VIDOGRID
            VideoProviderOption.RUNWAY_COMPATIBLE -> RUNWAY
            VideoProviderOption.LUMA_COMPATIBLE -> LUMA
            else -> KIE_AI
        }

        fun fromTtsProvider(provider: TtsProviderOption): IntegratedPlatform? = when (provider) {
            TtsProviderOption.ELEVENLABS -> ELEVENLABS
            TtsProviderOption.OPENAI_COMPATIBLE -> OPENAI_TTS
            TtsProviderOption.ANDROID_NATIVE -> null
        }

        fun inferFromPrefixOrToken(rawPrefix: String?, token: String): IntegratedPlatform? {
            val prefix = rawPrefix?.trim()?.lowercase().orEmpty()
            if (prefix.isNotBlank()) {
                when {
                    "kie" in prefix -> return KIE_AI
                    "vido" in prefix || "vg" == prefix -> return VIDOGRID
                    "runway" in prefix || "rw" == prefix -> return RUNWAY
                    "luma" in prefix -> return LUMA
                    "eleven" in prefix || "11labs" in prefix -> return ELEVENLABS
                    "openai" in prefix || "tts" in prefix -> return OPENAI_TTS
                }
            }
            val lower = token.trim().lowercase()
            return when {
                lower.startsWith("sk_") -> ELEVENLABS
                lower.startsWith("sk-proj-") || lower.startsWith("sk-svcacct-") || lower.startsWith("sk-") -> OPENAI_TTS
                lower.startsWith("vg_") || lower.startsWith("vg-") || lower.startsWith("vidogrid") -> VIDOGRID
                lower.startsWith("key_") || lower.startsWith("rw_") || lower.startsWith("rw-") -> RUNWAY
                lower.startsWith("luma_") || lower.startsWith("luma-") -> LUMA
                else -> null
            }
        }
    }
}

data class ParsedUnifiedApiKey(
    val platform: IntegratedPlatform,
    val apiKey: String,
    val manualCredits: Double?,
    val label: String?,
)

fun parseUnifiedApiKeysInput(
    rawInput: String,
    selectedPlatformOverride: IntegratedPlatform? = null,
    defaultManualCredits: Double? = null,
): List<ParsedUnifiedApiKey> {
    if (rawInput.isBlank()) return emptyList()
    val chunks = rawInput
        .split('\n', ',', ';')
        .map { it.trim() }
        .filter { it.isNotBlank() }

    val results = mutableListOf<ParsedUnifiedApiKey>()
    val seenKeys = mutableSetOf<String>()

    for (chunk in chunks) {
        // Supported formats inside 1 column:
        // 1) raw_key
        // 2) platform:raw_key
        // 3) platform:raw_key|150  or  raw_key|150  or  raw_key=150
        var working = chunk
        var explicitPrefix: String? = null
        var inlineCredits: Double? = null

        val pipeParts = working.split('|')
        if (pipeParts.size >= 2) {
            working = pipeParts[0].trim()
            inlineCredits = pipeParts[1].trim().toDoubleOrNull()
        }

        val colonIdx = working.indexOf(':')
        if (colonIdx in 2..20) {
            val left = working.substring(0, colonIdx).trim()
            val right = working.substring(colonIdx + 1).trim()
            if (right.isNotBlank() && IntegratedPlatform.inferFromPrefixOrToken(left, right) != null) {
                explicitPrefix = left
                working = right
            }
        }

        val eqIdx = working.indexOf('=')
        if (eqIdx > 0) {
            val left = working.substring(0, eqIdx).trim()
            val right = working.substring(eqIdx + 1).trim()
            val rightAsNum = right.toDoubleOrNull()
            if (rightAsNum != null) {
                inlineCredits = inlineCredits ?: rightAsNum
                working = left
            } else if (right.isNotBlank() && IntegratedPlatform.inferFromPrefixOrToken(left, right) != null) {
                explicitPrefix = explicitPrefix ?: left
                working = right
            }
        }

        // Also support "raw_key 150" (key followed by whitespace and numeric credits)
        val spaceTokens = working.split(Regex("\\s+")).filter { it.isNotBlank() }
        val cleanKey = if (spaceTokens.size >= 2 && spaceTokens.last().toDoubleOrNull() != null) {
            inlineCredits = inlineCredits ?: spaceTokens.last().toDoubleOrNull()
            spaceTokens.first()
        } else {
            working.trim()
        }

        if (cleanKey.length < 4 || !seenKeys.add(cleanKey)) continue

        val detected = IntegratedPlatform.inferFromPrefixOrToken(explicitPrefix, cleanKey)
            ?: selectedPlatformOverride
            ?: IntegratedPlatform.KIE_AI

        val resolvedCredits = inlineCredits ?: defaultManualCredits
        results.add(
            ParsedUnifiedApiKey(
                platform = detected,
                apiKey = cleanKey,
                manualCredits = resolvedCredits?.coerceAtLeast(0.0),
                label = explicitPrefix?.takeIf { it.isNotBlank() },
            )
        )
    }
    return results
}

data class ApiKeyCreditEntry(
    val id: String,
    val label: String,
    val provider: VideoProviderOption = VideoProviderOption.KIE_AI,
    val apiKey: String,
    val endpoint: String = provider.defaultEndpoint,
    val credits: Double = 0.0,
    val isActive: Boolean = true,
    val lastSyncedAtMs: Long = 0L,
    val platformId: String = IntegratedPlatform.fromVideoProvider(provider).id,
) {
    val platform: IntegratedPlatform
        get() = IntegratedPlatform.fromId(platformId, provider)

    val isVideoPlatform: Boolean
        get() = platform.isVideoPlatform

    val isTtsPlatform: Boolean
        get() = platform.isTtsPlatform

    val maskedKey: String
        get() = if (apiKey.length <= 10) "••••" else "${apiKey.take(5)}••••${apiKey.takeLast(4)}"
}

@Keep
@IgnoreExtraProperties
data class VideoProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val prompt: String = "",
    val eraLabel: String = "",
    val templateId: String = VideoTemplate.SINEMATIK.id,
    val narrationScript: String = "",
    val subtitles: List<SubtitleCue> = emptyList(),
    val captionFont: String = CaptionFontOption.CINZEL.id,
    val captionPosition: String = CaptionPositionOption.BOTTOM.id,
    val captionSizeSp: Long = 18L,
    val captionColorHex: String = "#FFF7E6",
    val captionBoxStyle: String = CaptionBoxStyleOption.MINIMAL_SHADOW.id,
    val durationMs: Long = 12000L,
    val localFileName: String = "",
    val generationSource: String = "gemini_ai",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreatePayload(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "title" to title.trim().take(150).ifBlank { "Kisah Sejarah" },
        "prompt" to prompt.trim().take(500).ifBlank { "Kisah Sejarah Nusantara" },
        "eraLabel" to eraLabel.trim().take(80),
        "templateId" to VideoTemplate.fromId(templateId).id,
        "narrationScript" to narrationScript.trim().take(4000).ifBlank { "Narasi sejarah." },
        "subtitles" to subtitles.take(30).map { cue ->
            mapOf(
                "startMs" to cue.startMs.coerceAtLeast(0L),
                "endMs" to cue.endMs.coerceAtLeast(cue.startMs + 200L),
                "text" to cue.text.trim().take(300),
            )
        },
        "captionFont" to CaptionFontOption.fromId(captionFont).id,
        "captionPosition" to CaptionPositionOption.fromId(captionPosition).id,
        "captionSizeSp" to captionSizeSp.coerceIn(12L, 36L),
        "captionColorHex" to captionColorHex.ifBlank { "#FFF7E6" },
        "captionBoxStyle" to CaptionBoxStyleOption.fromId(captionBoxStyle).id,
        "durationMs" to durationMs.coerceIn(1000L, 600000L),
        "localFileName" to localFileName.take(140),
        "generationSource" to if (generationSource == "fallback_hemat") "fallback_hemat" else "gemini_ai",
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun toUpdatePayload(): Map<String, Any> = mapOf(
        "title" to title.trim().take(150).ifBlank { "Kisah Sejarah" },
        "prompt" to prompt.trim().take(500).ifBlank { "Kisah Sejarah Nusantara" },
        "eraLabel" to eraLabel.trim().take(80),
        "templateId" to VideoTemplate.fromId(templateId).id,
        "narrationScript" to narrationScript.trim().take(4000).ifBlank { "Narasi sejarah." },
        "subtitles" to subtitles.take(30).map { cue ->
            mapOf(
                "startMs" to cue.startMs.coerceAtLeast(0L),
                "endMs" to cue.endMs.coerceAtLeast(cue.startMs + 200L),
                "text" to cue.text.trim().take(300),
            )
        },
        "captionFont" to CaptionFontOption.fromId(captionFont).id,
        "captionPosition" to CaptionPositionOption.fromId(captionPosition).id,
        "captionSizeSp" to captionSizeSp.coerceIn(12L, 36L),
        "captionColorHex" to captionColorHex.ifBlank { "#FFF7E6" },
        "captionBoxStyle" to CaptionBoxStyleOption.fromId(captionBoxStyle).id,
        "durationMs" to durationMs.coerceIn(1000L, 600000L),
        "localFileName" to localFileName.take(140),
        "generationSource" to if (generationSource == "fallback_hemat") "fallback_hemat" else "gemini_ai",
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

@Keep
@IgnoreExtraProperties
data class UserPreferences(
    @DocumentId val id: String = "",
    val userId: String = "",
    val economyMode: Boolean = true,
    val defaultTemplateId: String = VideoTemplate.SINEMATIK.id,
    val ttsProvider: String = TtsProviderOption.ANDROID_NATIVE.id,
    val videoProvider: String = VideoProviderOption.FALLBACK_CANVAS.id,
    val captionFont: String = CaptionFontOption.CINZEL.id,
    val captionPosition: String = CaptionPositionOption.BOTTOM.id,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreatePayload(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "economyMode" to economyMode,
        "defaultTemplateId" to VideoTemplate.fromId(defaultTemplateId).id,
        "ttsProvider" to TtsProviderOption.fromId(ttsProvider).id,
        "videoProvider" to VideoProviderOption.fromId(videoProvider).id,
        "captionFont" to CaptionFontOption.fromId(captionFont).id,
        "captionPosition" to CaptionPositionOption.fromId(captionPosition).id,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun toUpdatePayload(): Map<String, Any> = mapOf(
        "economyMode" to economyMode,
        "defaultTemplateId" to VideoTemplate.fromId(defaultTemplateId).id,
        "ttsProvider" to TtsProviderOption.fromId(ttsProvider).id,
        "videoProvider" to VideoProviderOption.fromId(videoProvider).id,
        "captionFont" to CaptionFontOption.fromId(captionFont).id,
        "captionPosition" to CaptionPositionOption.fromId(captionPosition).id,
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

enum class CharacterRole(val id: String) {
    TRAVELER("TRAVELER"),
    MALIN_SAILOR("MALIN_SAILOR"),
    MOTHER_ELDER("MOTHER_ELDER"),
    WARRIOR("WARRIOR"),
    KING_QUEEN("KING_QUEEN");

    companion object {
        fun fromId(raw: String): CharacterRole =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: TRAVELER
    }
}

enum class CharacterAction(val id: String) {
    WALKING("WALKING"),
    SAILING("SAILING"),
    KNEELING("KNEELING"),
    BATTLE("BATTLE"),
    SPEECH("SPEECH"),
    ROYAL_COURT("ROYAL_COURT");

    companion object {
        fun fromId(raw: String): CharacterAction =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: WALKING
    }
}

enum class NarrationVoiceOption(
    val id: String,
    val label: String,
    val subtitle: String,
    val pitch: Float,
    val speechRate: Float,
    val preferMale: Boolean,
    val dspMaleShift: Float,
    val elevenLabsVoiceId: String,
    val openAiVoice: String,
) {
    // 8 Pilihan Suara Laki-laki (Pria)
    NARATOR_WIBAWA(
        id = "NARATOR_WIBAWA",
        label = "Narator Wibawa",
        subtitle = "Bariton berat & berwibawa",
        pitch = 0.84f,
        speechRate = 0.91f,
        preferMale = true,
        dspMaleShift = 0.75f,
        elevenLabsVoiceId = "pNInz6obpgDQGcFmaJgB", // Adam
        openAiVoice = "onyx",
    ),
    DALANG_EPIK(
        id = "DALANG_EPIK",
        label = "Dalang Legenda",
        subtitle = "Khidmat, dalam & dramatis",
        pitch = 0.76f,
        speechRate = 0.84f,
        preferMale = true,
        dspMaleShift = 0.69f,
        elevenLabsVoiceId = "VR6AewLTigWG4xSOukaG", // Arnold
        openAiVoice = "echo",
    ),
    PANGLIMA_TEGAS(
        id = "PANGLIMA_TEGAS",
        label = "Panglima Tegas",
        subtitle = "Lantang, berani & berenergi",
        pitch = 0.90f,
        speechRate = 1.05f,
        preferMale = true,
        dspMaleShift = 0.78f,
        elevenLabsVoiceId = "yoZ06aMxZJJ28mfd3POQ", // Sam
        openAiVoice = "fable",
    ),
    PRIA_DOKUMENTER(
        id = "PRIA_DOKUMENTER",
        label = "Penyiar Pria TV",
        subtitle = "Jelas & resmi ala dokumenter",
        pitch = 0.92f,
        speechRate = 0.96f,
        preferMale = true,
        dspMaleShift = 0.80f,
        elevenLabsVoiceId = "ErXwobaYiN019PkySvjV", // Antoni
        openAiVoice = "onyx",
    ),
    PEMUDA_PETUALANG(
        id = "PEMUDA_PETUALANG",
        label = "Pemuda Petualang",
        subtitle = "Segar, akrab & bertempo cepat",
        pitch = 0.98f,
        speechRate = 1.09f,
        preferMale = true,
        dspMaleShift = 0.83f,
        elevenLabsVoiceId = "TxGEqnHWrfWFTfGW9XjX", // Josh
        openAiVoice = "echo",
    ),
    TETUA_BIJAK(
        id = "TETUA_BIJAK",
        label = "Tetua Bijaksana",
        subtitle = "Bass tua, tenang & mendalam",
        pitch = 0.72f,
        speechRate = 0.79f,
        preferMale = true,
        dspMaleShift = 0.66f,
        elevenLabsVoiceId = "ODq5zmih8GrVes37Dizd", // Patrick
        openAiVoice = "ash",
    ),
    RAJA_KERATON(
        id = "RAJA_KERATON",
        label = "Maharaja Keraton",
        subtitle = "Agung, berkelas & penuh karisma",
        pitch = 0.80f,
        speechRate = 0.87f,
        preferMale = true,
        dspMaleShift = 0.72f,
        elevenLabsVoiceId = "onwK4e9ZLuTAKqWW03F9", // Daniel
        openAiVoice = "onyx",
    ),
    PENCERITA_SERU(
        id = "PENCERITA_SERU",
        label = "Komentator Seru",
        subtitle = "Antusias, lincah ala YouTube",
        pitch = 0.95f,
        speechRate = 1.13f,
        preferMale = true,
        dspMaleShift = 0.81f,
        elevenLabsVoiceId = "bVMeCyTHy58xNoL34h3p", // Jeremy
        openAiVoice = "fable",
    ),

    // 6 Pilihan Suara Perempuan (Wanita)
    KISAH_HANGAT(
        id = "KISAH_HANGAT",
        label = "Kisah Wanita Hangat",
        subtitle = "Lembut, jernih & ekspresif",
        pitch = 1.12f,
        speechRate = 0.96f,
        preferMale = false,
        dspMaleShift = 1.0f,
        elevenLabsVoiceId = "EXAVITQu4vr4xnSDxMaL", // Bella
        openAiVoice = "nova",
    ),
    PENUTUR_MUDA(
        id = "PENUTUR_MUDA",
        label = "Penutur Muda",
        subtitle = "Lugas, ceria & dinamis",
        pitch = 1.18f,
        speechRate = 1.08f,
        preferMale = false,
        dspMaleShift = 1.0f,
        elevenLabsVoiceId = "jBpfuIE2acCO8z3wKNLl", // Gigi
        openAiVoice = "alloy",
    ),
    PUITIS_SENJA(
        id = "PUITIS_SENJA",
        label = "Puitis Syahdu",
        subtitle = "Pelan, puitis & emosional",
        pitch = 0.98f,
        speechRate = 0.82f,
        preferMale = false,
        dspMaleShift = 1.0f,
        elevenLabsVoiceId = "MF3mGyEYCl7XYWbV9V6O", // Elli
        openAiVoice = "shimmer",
    ),
    ARSIP_DOKUMENTER(
        id = "ARSIP_DOKUMENTER",
        label = "Penyiar Dokumenter",
        subtitle = "Netral, rapi ala kronik TV",
        pitch = 1.04f,
        speechRate = 0.95f,
        preferMale = false,
        dspMaleShift = 1.0f,
        elevenLabsVoiceId = "21m00Tcm4TlvDq8ikWAM", // Rachel
        openAiVoice = "sage",
    ),
    PUTRI_DONGENG(
        id = "PUTRI_DONGENG",
        label = "Putri Dongeng",
        subtitle = "Merdu, halus & memikat",
        pitch = 1.24f,
        speechRate = 0.98f,
        preferMale = false,
        dspMaleShift = 1.0f,
        elevenLabsVoiceId = "AZnzlk1XvdvUeBnXmlld", // Domi
        openAiVoice = "nova",
    ),
    IBU_BIJAK(
        id = "IBU_BIJAK",
        label = "Ibu Penutur Tenang",
        subtitle = "Dewasa, hangat & menenangkan",
        pitch = 0.94f,
        speechRate = 0.88f,
        preferMale = false,
        dspMaleShift = 1.0f,
        elevenLabsVoiceId = "ThT5KcBeYPX3keUQqHPh", // Dorothy
        openAiVoice = "shimmer",
    );

    val genderLabel: String
        get() = if (preferMale) "Laki-laki" else "Perempuan"

    companion object {
        fun fromId(id: String): NarrationVoiceOption =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: NARATOR_WIBAWA
    }
}

enum class SceneEnvironment(val id: String) {
    VILLAGE("VILLAGE"),
    HARBOR("HARBOR"),
    OCEAN("OCEAN"),
    KINGDOM("KINGDOM"),
    FOREST("FOREST");

    companion object {
        fun fromId(raw: String): SceneEnvironment =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: VILLAGE
    }
}

data class CustomVoiceEntry(
    val id: String,
    val label: String,
    val audioFilePath: String,
    val durationMs: Long,
    val medianF0Hz: Float = 145f,
    val preferMale: Boolean = true,
    val speechPaceFactor: Float = 1.0f,
    val warmthScore: Float = 0.5f,
    val elevenLabsClonedVoiceId: String? = null,
)

enum class BatchOutputMode(val id: String, val label: String, val subtitle: String) {
    SEPARATE_FIVE("SEPARATE_FIVE", "Video Terpisah", "Setiap adegan jadi file terpisah"),
    COMBINED_ONE("COMBINED_ONE", "Video Komplit", "Semua video sudah jadi satu"),
    BOTH("BOTH", "Video + Gabungan", "Semua klip + 1 video utuh");

    fun labelForCount(count: Int): String {
        val safe = count.coerceAtLeast(1)
        return when (this) {
            SEPARATE_FIVE -> "Video Terpisah"
            COMBINED_ONE -> "Video Komplit"
            BOTH -> "$safe Video + 1 Gabungan"
        }
    }

    fun subtitleForCount(count: Int): String {
        val safe = count.coerceAtLeast(1)
        return when (this) {
            SEPARATE_FIVE -> "$safe video episode terpisah (.mp4)"
            COMBINED_ONE -> "$safe video sudah jadi satu (.mp4)"
            BOTH -> "$safe klip bersambung + 1 video utuh"
        }
    }

    companion object {
        val selectableModes: List<BatchOutputMode> = listOf(SEPARATE_FIVE, COMBINED_ONE)

        fun fromId(id: String): BatchOutputMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
                ?.let { if (it == BOTH) COMBINED_ONE else it }
                ?: COMBINED_ONE
    }
}

enum class VideoAspectRatio(
    val id: String,
    val label: String,
    val subtitle: String,
    val ratioValue: Float,
    val widthPx: Int,
    val heightPx: Int,
    val apiValue: String,
) {
    LANDSCAPE_16_9(
        id = "16:9",
        label = "16:9",
        subtitle = "Layar Lebar (YouTube / TV)",
        ratioValue = 16f / 9f,
        widthPx = 768,
        heightPx = 432,
        apiValue = "16:9",
    ),
    PORTRAIT_9_16(
        id = "9:16",
        label = "9:16",
        subtitle = "Vertikal (Reels / TikTok / Shorts)",
        ratioValue = 9f / 16f,
        widthPx = 432,
        heightPx = 768,
        apiValue = "9:16",
    ),
    FACEBOOK_4_5(
        id = "4:5",
        label = "4:5 FB",
        subtitle = "Feed Facebook (4:5 Vertikal)",
        ratioValue = 4f / 5f,
        widthPx = 576,
        heightPx = 720,
        apiValue = "4:5",
    ),
    SQUARE_1_1(
        id = "1:1",
        label = "1:1 FB",
        subtitle = "Kotak Facebook (1:1 Feed)",
        ratioValue = 1f,
        widthPx = 640,
        heightPx = 640,
        apiValue = "1:1",
    );

    val genWidthPx: Int
        get() = when (this) {
            PORTRAIT_9_16 -> 512
            FACEBOOK_4_5 -> 640
            SQUARE_1_1 -> 768
            LANDSCAPE_16_9 -> 896
        }

    val genHeightPx: Int
        get() = when (this) {
            PORTRAIT_9_16 -> 896
            FACEBOOK_4_5 -> 800
            SQUARE_1_1 -> 768
            LANDSCAPE_16_9 -> 512
        }

    companion object {
        fun fromId(id: String): VideoAspectRatio =
            entries.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) } ?: LANDSCAPE_16_9
    }
}

enum class StoryMood(
    val id: String,
    val label: String,
    val badgeText: String,
    val motionLabel: String,
) {
    HAPPY(
        id = "HAPPY",
        label = "Ceria / Senang",
        badgeText = "Ceria",
        motionLabel = "Gerak Cerah & Kilau Emas",
    ),
    SAD(
        id = "SAD",
        label = "Sedih / Haru",
        badgeText = "Sedih",
        motionLabel = "Tetes Hujan & Nuansa Sendu",
    ),
    EPIC(
        id = "EPIC",
        label = "Epik / Megah",
        badgeText = "Epik",
        motionLabel = "Zoom Heroik & Bara Cahaya",
    ),
    TENSE(
        id = "TENSE",
        label = "Tegang / Konflik",
        badgeText = "Tegang",
        motionLabel = "Getar Dramatis & Angin",
    ),
    CALM(
        id = "CALM",
        label = "Tenang / Damai",
        badgeText = "Tenang",
        motionLabel = "Alunan Lembut & Cahaya Hangat",
    );

    companion object {
        fun fromId(raw: String): StoryMood =
            entries.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) } ?: CALM

        fun inferFromTextAndAction(
            title: String,
            visualPrompt: String,
            narrationText: String,
            action: CharacterAction = CharacterAction.WALKING,
            env: SceneEnvironment = SceneEnvironment.VILLAGE,
        ): StoryMood {
            val text = "$title $visualPrompt $narrationText".lowercase()
            val sadWords = listOf(
                "sedih", "menangis", "tangis", "air mata", "haru", "pilu", "duka",
                "kecewa", "menyesal", "hancur", "kutuk", "terkutuk", "sendu", "hujan",
                "perpisahan", "merana", "derita", "berduka", "ratap", "kesepian"
            )
            val happyWords = listOf(
                "ceria", "senang", "gembira", "bahagia", "tertawa", "tawa", "senyum",
                "bersorak", "pesta", "syukur", "cerah", "sukses", "kaya", "meriah",
                "berhasil", "menikmati", "kegirangan"
            )
            val tenseWords = listOf(
                "perang", "tempur", "pertempuran", "serang", "badai", "petir", "ombak",
                "murka", "marah", "konflik", "khianat", "bahaya", "panik", "bentrok",
                "senjata", "mengamuk", "terjang", "terancam"
            )
            val epicWords = listOf(
                "megah", "agung", "kerajaan", "maharaja", "istana", "sumpah", "palapa",
                "kemenangan", "kejayaan", "perkasa", "pahlawan", "bersinar", "legenda",
                "keemasan", "kemegahan", "bangkit"
            )
            val calmWords = listOf(
                "tenang", "damai", "senja", "santai", "lembut", "doa", "hening",
                "sejuk", "desiran", "merenung", "berlayar tenang", "sunyi", "teduh"
            )

            val sadHits = sadWords.count { it in text }
            val happyHits = happyWords.count { it in text }
            val tenseHits = tenseWords.count { it in text }
            val epicHits = epicWords.count { it in text }
            val calmHits = calmWords.count { it in text }

            val bestByKeywords = listOf(
                SAD to sadHits,
                HAPPY to happyHits,
                TENSE to tenseHits,
                EPIC to epicHits,
                CALM to calmHits,
            ).maxByOrNull { it.second }

            if (bestByKeywords != null && bestByKeywords.second > 0) {
                return bestByKeywords.first
            }

            return when (action) {
                CharacterAction.KNEELING -> SAD
                CharacterAction.BATTLE -> TENSE
                CharacterAction.ROYAL_COURT -> EPIC
                CharacterAction.SAILING -> if (env == SceneEnvironment.OCEAN) EPIC else HAPPY
                CharacterAction.SPEECH -> EPIC
                CharacterAction.WALKING -> if (env == SceneEnvironment.VILLAGE) CALM else HAPPY
            }
        }
    }
}

enum class NarrationMusicMood(
    val id: String,
    val label: String,
    val subtitle: String,
    val fixedMood: StoryMood?,
) {
    AUTO_CERITA(
        id = "AUTO",
        label = "Otomatis Cerita",
        subtitle = "Sesuaikan musik sedih/senang alur cerita",
        fixedMood = null,
    ),
    HAPPY(
        id = "HAPPY",
        label = "Musik Senang",
        subtitle = "Ceria, hangat & penuh semangat",
        fixedMood = StoryMood.HAPPY,
    ),
    SAD(
        id = "SAD",
        label = "Musik Sedih",
        subtitle = "Piano & dawai minor menyentuh hati",
        fixedMood = StoryMood.SAD,
    ),
    EPIC(
        id = "EPIC",
        label = "Musik Epik",
        subtitle = "Orkestra heroik & tabuhan Nusantara",
        fixedMood = StoryMood.EPIC,
    ),
    CALM(
        id = "CALM",
        label = "Musik Tenang",
        subtitle = "Alunan damai & seruling lembut",
        fixedMood = StoryMood.CALM,
    ),
    TENSE(
        id = "TENSE",
        label = "Musik Tegang",
        subtitle = "Ketukan dramatis penuh konflik",
        fixedMood = StoryMood.TENSE,
    ),
    NONE(
        id = "NONE",
        label = "Tanpa Musik",
        subtitle = "Hanya suara narasi murni",
        fixedMood = null,
    );

    companion object {
        fun fromId(id: String): NarrationMusicMood =
            entries.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) } ?: AUTO_CERITA
    }
}

data class LocalApiConfig(
    val economyMode: Boolean = true,
    val defaultTemplateId: String = VideoTemplate.SINEMATIK.id,
    val ttsProvider: TtsProviderOption = TtsProviderOption.ANDROID_NATIVE,
    val ttsApiKey: String = "",
    val ttsEndpoint: String = "",
    val videoProvider: VideoProviderOption = VideoProviderOption.FALLBACK_CANVAS,
    val videoApiKey: String = "",
    val videoEndpoint: String = "",
    val captionFont: CaptionFontOption = CaptionFontOption.CINZEL,
    val captionPosition: CaptionPositionOption = CaptionPositionOption.BOTTOM,
    val captionBoxStyle: CaptionBoxStyleOption = CaptionBoxStyleOption.MINIMAL_SHADOW,
    val captionSizeSp: Int = 18,
    val captionColorHex: String = "#FFF7E6",
    val captionTextShape: CaptionTextShape = CaptionTextShape.NORMAL,
    val captionPosX: Float = 0.5f,
    val captionPosY: Float = 0.84f,
    val useGeminiImageGen: Boolean = false,
    val narrationVoice: NarrationVoiceOption = NarrationVoiceOption.NARATOR_WIBAWA,
    val batchOutputMode: BatchOutputMode = BatchOutputMode.COMBINED_ONE,
    val creditKeys: List<ApiKeyCreditEntry> = emptyList(),
    val creditsPerScene: Double = 10.0,
    val vidogridModel: VidoGridModelOption = VidoGridModelOption.VEO_3,
    val targetVideoCount: Int = 5,
    val customVoices: List<CustomVoiceEntry> = emptyList(),
    val selectedCustomVoiceId: String? = null,
    val autoSplitCollage: Boolean = true,
    val videoAspectRatio: VideoAspectRatio = VideoAspectRatio.LANDSCAPE_16_9,
    val animateUploadedImagesAsGif: Boolean = true,
    val narrationMusic: NarrationMusicMood = NarrationMusicMood.AUTO_CERITA,
    val musicVolume: Float = 0.26f,
) {
    val activeCreditKeys: List<ApiKeyCreditEntry>
        get() = creditKeys.filter { it.isActive && it.apiKey.isNotBlank() }

    val activeVideoCreditKeys: List<ApiKeyCreditEntry>
        get() = activeCreditKeys.filter { it.isVideoPlatform }

    val activeTtsCreditKeys: List<ApiKeyCreditEntry>
        get() = activeCreditKeys.filter { it.isTtsPlatform }

    val totalVideoCredits: Double
        get() = activeVideoCreditKeys.sumOf { it.credits.coerceAtLeast(0.0) }

    val totalTtsCredits: Double
        get() = activeTtsCreditKeys.sumOf { it.credits.coerceAtLeast(0.0) }

    val totalAvailableCredits: Double
        get() = activeCreditKeys.sumOf { it.credits.coerceAtLeast(0.0) }

    val hasZeroCreditVidoGridKey: Boolean
        get() = activeVideoCreditKeys.any { it.provider == VideoProviderOption.VIDOGRID_API } ||
            (videoProvider == VideoProviderOption.VIDOGRID_API && videoApiKey.isNotBlank())

    val selectedCustomVoice: CustomVoiceEntry?
        get() = selectedCustomVoiceId?.let { id ->
            customVoices.firstOrNull { it.id == id }
        }

    fun requiredCreditsFor(sceneCount: Int): Double =
        (sceneCount.coerceAtLeast(1) * creditsPerScene).coerceAtLeast(0.0)
}

data class HistoricalScene(
    val index: Int,
    val title: String,
    val visualPrompt: String,
    val narrationText: String,
    val eraTag: String,
    val durationMs: Long,
    val characterRole: CharacterRole = CharacterRole.TRAVELER,
    val characterAction: CharacterAction = CharacterAction.WALKING,
    val sceneEnvironment: SceneEnvironment = SceneEnvironment.VILLAGE,
    val sceneMood: StoryMood = StoryMood.CALM,
)

data class GeneratedScriptResult(
    val title: String,
    val eraLabel: String,
    val fullNarration: String,
    val scenes: List<HistoricalScene>,
    val subtitles: List<SubtitleCue>,
    val source: String,
    val enhancedPrompt: String = "",
)

sealed interface PromptAssistState {
    data object Idle : PromptAssistState
    data object Loading : PromptAssistState
    data class Ready(val draft: GeneratedScriptResult) : PromptAssistState
    data class Error(val message: String) : PromptAssistState
}

data class ParsedPromptSegment(
    val index: Int,
    val text: String,
    val mood: StoryMood = StoryMood.CALM,
    val isSelected: Boolean = true,
)

sealed interface RenderProgress {
    data object Idle : RenderProgress
    data class Running(
        val stageTitle: String,
        val stageDetail: String,
        val progress: Float,
    ) : RenderProgress
    data class Completed(
        val message: String,
        val fallbackNote: String? = null,
    ) : RenderProgress
    data class Failed(val errorMessage: String) : RenderProgress
}

data class ImportedSceneMedia(
    val id: String,
    val localPath: String,
    val isVideo: Boolean,
    val displayName: String,
    val visualSummary: String = "",
    val sourceCollageName: String? = null,
    val matchedSceneIndex: Int? = null,
    val matchedSceneReason: String? = null,
)

object AdminConfig {
    val SUPER_ADMIN_EMAILS: Set<String> = setOf(
        "kangbas9411@gmail.com",
        "tomyabdy@gmail.com",
    )

    val DEFAULT_PROMPT_SUGGESTIONS: List<String> = listOf(
        "Malin Kundang",
        "Sumpah Palapa Gajah Mada",
        "Legenda Roro Jonggrang",
        "Perang Diponegoro 1825",
        "Kerajaan Sriwijaya Maritim",
    )

    fun normalizeEmail(email: String?): String = email.orEmpty().trim().lowercase()

    fun isSuperAdminEmail(email: String?): Boolean =
        normalizeEmail(email) in SUPER_ADMIN_EMAILS

    fun inviteDocIdForEmail(email: String): String {
        val norm = normalizeEmail(email)
        val safe = norm.replace(Regex("[^a-z0-9]"), "_").take(90).ifBlank { "user" }
        val hash = norm.hashCode().toUInt().toString(16)
        return "invite_${safe}_$hash"
    }
}

@Keep
@IgnoreExtraProperties
data class MemberAccessRecord(
    @DocumentId
    val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val proActive: Boolean = false,
    val accountEnabled: Boolean = true,
    val note: String = "",
    @ServerTimestamp
    val createdAt: Timestamp? = null,
    @ServerTimestamp
    val updatedAt: Timestamp? = null,
) {
    fun toSelfCreatePayload(uid: String, normalizedEmail: String, safeDisplayName: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "email" to normalizedEmail.take(160),
        "displayName" to safeDisplayName.take(120),
        "proActive" to false,
        "accountEnabled" to true,
        "note" to "",
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun toSelfUpdatePayload(safeDisplayName: String): Map<String, Any> = mapOf(
        "displayName" to safeDisplayName.take(120),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun toAdminCreatePayload(): Map<String, Any> {
        val normEmail = AdminConfig.normalizeEmail(email).take(160)
        val safeEnabled = if (AdminConfig.isSuperAdminEmail(normEmail)) true else accountEnabled
        val safePro = if (AdminConfig.isSuperAdminEmail(normEmail)) true else proActive
        return mapOf(
            "userId" to userId.take(128),
            "email" to normEmail,
            "displayName" to displayName.take(120),
            "proActive" to safePro,
            "accountEnabled" to safeEnabled,
            "note" to note.take(300),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
    }

    fun toAdminUpdatePayload(): Map<String, Any> {
        val normEmail = AdminConfig.normalizeEmail(email).take(160)
        val safeEnabled = if (AdminConfig.isSuperAdminEmail(normEmail)) true else accountEnabled
        val safePro = if (AdminConfig.isSuperAdminEmail(normEmail)) true else proActive
        return mapOf(
            "userId" to userId.take(128),
            "email" to normEmail,
            "displayName" to displayName.take(120),
            "proActive" to safePro,
            "accountEnabled" to safeEnabled,
            "note" to note.take(300),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
    }
}

@Keep
@IgnoreExtraProperties
data class AppStudioConfig(
    @DocumentId
    val id: String = "studio",
    val proGateEnabled: Boolean = false,
    val appTitle: String = "Studio Video Sejarah",
    val appSubtitle: String = "",
    val announcementText: String = "",
    val proBannerTitle: String = "Akses Pro KisahLayar",
    val proPriceLabel: String = "Aktivasi Pro untuk Mengunduh Video & GIF",
    val proBenefitsText: String = "Unduh MP4 & GIF tanpa batas, semua rasio layar, suara kustom, & musik narasi.",
    val qrisTitle: String = "Scan QRIS untuk Aktivasi Pro",
    val qrisImageBase64: String = "",
    val promptSuggestions: List<String> = AdminConfig.DEFAULT_PROMPT_SUGGESTIONS,
    val disabledTemplateIds: List<String> = emptyList(),
    val disabledQuickTools: List<String> = emptyList(),
    val updatedByEmail: String = "",
    @ServerTimestamp
    val createdAt: Timestamp? = null,
    @ServerTimestamp
    val updatedAt: Timestamp? = null,
) {
    fun effectivePromptSuggestions(): List<String> =
        promptSuggestions.map { it.trim() }.filter { it.isNotBlank() }

    fun toCreatePayload(adminEmail: String): Map<String, Any> = mapOf(
        "proGateEnabled" to proGateEnabled,
        "appTitle" to appTitle.trim().ifBlank { "Studio Video Sejarah" }.take(80),
        "appSubtitle" to appSubtitle.trim().take(160),
        "announcementText" to announcementText.trim().take(300),
        "proBannerTitle" to proBannerTitle.trim().ifBlank { "Akses Pro KisahLayar" }.take(80),
        "proPriceLabel" to proPriceLabel.trim().ifBlank { "Aktivasi Pro untuk Mengunduh Video & GIF" }.take(120),
        "proBenefitsText" to proBenefitsText.trim().take(300),
        "qrisTitle" to qrisTitle.trim().ifBlank { "Scan QRIS untuk Aktivasi Pro" }.take(100),
        "qrisImageBase64" to qrisImageBase64.take(450_000),
        "promptSuggestions" to promptSuggestions.map { it.trim().take(120) }.filter { it.isNotBlank() }.take(30),
        "disabledTemplateIds" to disabledTemplateIds.map { it.trim().take(40) }.filter { it.isNotBlank() }.distinct().take(10),
        "disabledQuickTools" to disabledQuickTools.map { it.trim().take(40) }.filter { it.isNotBlank() }.distinct().take(15),
        "updatedByEmail" to AdminConfig.normalizeEmail(adminEmail).take(160),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun toUpdatePayload(adminEmail: String): Map<String, Any> = mapOf(
        "proGateEnabled" to proGateEnabled,
        "appTitle" to appTitle.trim().ifBlank { "Studio Video Sejarah" }.take(80),
        "appSubtitle" to appSubtitle.trim().take(160),
        "announcementText" to announcementText.trim().take(300),
        "proBannerTitle" to proBannerTitle.trim().ifBlank { "Akses Pro KisahLayar" }.take(80),
        "proPriceLabel" to proPriceLabel.trim().ifBlank { "Aktivasi Pro untuk Mengunduh Video & GIF" }.take(120),
        "proBenefitsText" to proBenefitsText.trim().take(300),
        "qrisTitle" to qrisTitle.trim().ifBlank { "Scan QRIS untuk Aktivasi Pro" }.take(100),
        "qrisImageBase64" to qrisImageBase64.take(450_000),
        "promptSuggestions" to promptSuggestions.map { it.trim().take(120) }.filter { it.isNotBlank() }.take(30),
        "disabledTemplateIds" to disabledTemplateIds.map { it.trim().take(40) }.filter { it.isNotBlank() }.distinct().take(10),
        "disabledQuickTools" to disabledQuickTools.map { it.trim().take(40) }.filter { it.isNotBlank() }.distinct().take(15),
        "updatedByEmail" to AdminConfig.normalizeEmail(adminEmail).take(160),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}
