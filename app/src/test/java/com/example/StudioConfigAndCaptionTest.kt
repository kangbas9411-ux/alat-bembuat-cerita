package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.api.tts.ProceduralMusicSynthesizer
import com.example.api.video.SceneVisualAsset
import com.example.data.SettingsDataStore
import com.example.data.VideoFileStorage
import com.example.model.ApiKeyCreditEntry
import com.example.model.BatchOutputMode
import com.example.model.CaptionBoxStyleOption
import com.example.model.CaptionFontOption
import com.example.model.CaptionTextShape
import com.example.model.HistoricalScene
import com.example.model.IntegratedPlatform
import com.example.model.LocalApiConfig
import com.example.model.NarrationMusicMood
import com.example.model.NarrationVoiceOption
import com.example.model.StoryMood
import com.example.model.VideoAspectRatio
import com.example.model.VideoProject
import com.example.model.VideoProviderOption
import com.example.model.parseUnifiedApiKeysInput
import com.example.render.AnimatedGifExporter
import com.example.service.PendingGenerationJob
import com.example.service.PendingGenerationStore
import com.example.ui.components.STUDIO_CAPTION_COLOR_PALETTE
import com.example.ui.components.StudioQuickTool
import com.example.ui.components.computeCornerDragCaptionSizeSp
import com.example.ui.components.computePinchedCaptionSizeSp
import com.example.viewmodel.StudioTab
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StudioConfigAndCaptionTest {

    @Test
    fun `batch output selectable modes are strictly Video Terpisah and Video Komplit`() {
        val modes = BatchOutputMode.selectableModes
        assertEquals(2, modes.size)
        assertEquals(BatchOutputMode.SEPARATE_FIVE, modes[0])
        assertEquals(BatchOutputMode.COMBINED_ONE, modes[1])
        assertEquals("Video Terpisah", modes[0].labelForCount(5))
        assertEquals("Video Komplit", modes[1].labelForCount(5))
        assertTrue(modes[1].subtitleForCount(5).contains("5 video sudah jadi satu"))
        assertEquals(BatchOutputMode.COMBINED_ONE, BatchOutputMode.fromId("BOTH"))
    }

    @Test
    fun `default caption style uses boxless MINIMAL_SHADOW instead of black pill box`() {
        val project = VideoProject()
        val config = LocalApiConfig()
        assertEquals(CaptionBoxStyleOption.MINIMAL_SHADOW.id, project.captionBoxStyle)
        assertEquals(CaptionBoxStyleOption.MINIMAL_SHADOW, config.captionBoxStyle)
        assertEquals("Tanpa Kotak", CaptionBoxStyleOption.MINIMAL_SHADOW.label)
        assertEquals(CaptionBoxStyleOption.MINIMAL_SHADOW, CaptionBoxStyleOption.fromId("UNKNOWN"))
        assertFalse(config.captionBoxStyle == CaptionBoxStyleOption.PILL_DARK)
    }

    @Test
    fun `two-finger pinch gesture shrinks and enlarges caption size within 8 to 32 sp`() {
        assertEquals(9, computePinchedCaptionSizeSp(startSp = 18, scaleFactor = 0.5f))
        assertEquals(8, computePinchedCaptionSizeSp(startSp = 18, scaleFactor = 0.3f))
        assertEquals(27, computePinchedCaptionSizeSp(startSp = 18, scaleFactor = 1.5f))
        assertEquals(32, computePinchedCaptionSizeSp(startSp = 24, scaleFactor = 2.0f))
    }

    @Test
    fun `one-finger corner handle drag shrinks inward to 8sp and enlarges outward to 32sp`() {
        // Dragging corner handle inward (negative delta) shrinks caption text smoothly
        assertEquals(12, computeCornerDragCaptionSizeSp(startSp = 18, diagonalDeltaPx = -108f, pixelsPerSp = 18f))
        assertEquals(8, computeCornerDragCaptionSizeSp(startSp = 18, diagonalDeltaPx = -300f, pixelsPerSp = 18f))
        // Dragging corner handle outward (positive delta) enlarges caption text up to 32sp
        assertEquals(24, computeCornerDragCaptionSizeSp(startSp = 18, diagonalDeltaPx = 108f, pixelsPerSp = 18f))
        assertEquals(32, computeCornerDragCaptionSizeSp(startSp = 18, diagonalDeltaPx = 400f, pixelsPerSp = 18f))
    }

    @Test
    fun `unified 1-column parser detects platforms from multi-line paste and sums all credits automatically`() {
        val rawInput = """
            abcdef1234567890|80
            sk_eleven_abcdef12345|500
            sk-proj-openai987654, vg_vidogrid_key_01
            runway:key_runway_55|120; luma_dream_99=60
        """.trimIndent()

        val parsed = parseUnifiedApiKeysInput(rawInput)
        assertEquals(6, parsed.size)
        assertEquals(IntegratedPlatform.KIE_AI, parsed[0].platform)
        assertEquals(80.0, parsed[0].manualCredits!!, 0.001)
        assertEquals(IntegratedPlatform.ELEVENLABS, parsed[1].platform)
        assertEquals(500.0, parsed[1].manualCredits!!, 0.001)
        assertEquals(IntegratedPlatform.OPENAI_TTS, parsed[2].platform)
        assertEquals(IntegratedPlatform.VIDOGRID, parsed[3].platform)
        assertEquals(IntegratedPlatform.RUNWAY, parsed[4].platform)
        assertEquals(120.0, parsed[4].manualCredits!!, 0.001)
        assertEquals(IntegratedPlatform.LUMA, parsed[5].platform)
        assertEquals(60.0, parsed[5].manualCredits!!, 0.001)

        val entries = parsed.mapIndexed { idx, p ->
            ApiKeyCreditEntry(
                id = "k_$idx",
                label = "${p.platform.shortLabel} #${idx + 1}",
                provider = p.platform.videoProvider ?: VideoProviderOption.KIE_AI,
                apiKey = p.apiKey,
                credits = p.manualCredits ?: 0.0,
                isActive = true,
                platformId = p.platform.id,
            )
        }
        val config = LocalApiConfig(creditKeys = entries)
        assertEquals(760.0, config.totalAvailableCredits, 0.001)
        assertEquals(260.0, config.totalVideoCredits, 0.001)
        assertEquals(500.0, config.totalTtsCredits, 0.001)
        assertTrue(config.hasZeroCreditVidoGridKey)
    }

    @Test
    fun `bottom navigation tabs exclude Teks Otomatis and keep Video Gallery Settings`() {
        assertEquals(
            listOf(StudioTab.VIDEO, StudioTab.GALLERY, StudioTab.SETTINGS),
            StudioTab.entries,
        )
    }

    @Test
    fun `settings data store persists draggable caption coordinates color shape size platformId and output mode`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SettingsDataStore(context)

        val updated = LocalApiConfig(
            captionFont = CaptionFontOption.JAKARTA,
            captionTextShape = CaptionTextShape.BOLD,
            captionBoxStyle = CaptionBoxStyleOption.MINIMAL_SHADOW,
            captionSizeSp = 8,
            captionColorHex = "#4FC3F7",
            captionPosX = 0.27f,
            captionPosY = 0.22f,
            batchOutputMode = BatchOutputMode.SEPARATE_FIVE,
            targetVideoCount = 7,
            creditKeys = listOf(
                ApiKeyCreditEntry(
                    id = "k_kie",
                    label = "Kie #1",
                    provider = VideoProviderOption.KIE_AI,
                    apiKey = "kie_secret_1234",
                    credits = 45.0,
                    platformId = IntegratedPlatform.KIE_AI.id,
                ),
                ApiKeyCreditEntry(
                    id = "k_11",
                    label = "ElevenLabs #2",
                    provider = VideoProviderOption.KIE_AI,
                    apiKey = "sk_eleven_9999",
                    credits = 1000.0,
                    platformId = IntegratedPlatform.ELEVENLABS.id,
                ),
            ),
        )
        store.updateConfig(updated)

        val loaded = store.configFlow.first()
        assertEquals(CaptionFontOption.JAKARTA, loaded.captionFont)
        assertEquals(CaptionTextShape.BOLD, loaded.captionTextShape)
        assertEquals(CaptionBoxStyleOption.MINIMAL_SHADOW, loaded.captionBoxStyle)
        assertEquals(8, loaded.captionSizeSp)
        assertEquals("#4FC3F7", loaded.captionColorHex)
        assertEquals(0.27f, loaded.captionPosX, 0.001f)
        assertEquals(0.22f, loaded.captionPosY, 0.001f)
        assertEquals(BatchOutputMode.SEPARATE_FIVE, loaded.batchOutputMode)
        assertEquals(7, loaded.targetVideoCount)
        assertEquals(1045.0, loaded.totalAvailableCredits, 0.001)
        assertEquals(45.0, loaded.totalVideoCredits, 0.001)
        assertEquals(1000.0, loaded.totalTtsCredits, 0.001)
    }

    @Test
    fun `aspect ratios 16_9 9_16 4_5 and 1_1 have valid MediaCodec dimensions and persist in DataStore`() = runBlocking {
        assertEquals(768, VideoAspectRatio.LANDSCAPE_16_9.widthPx)
        assertEquals(432, VideoAspectRatio.LANDSCAPE_16_9.heightPx)
        assertEquals(432, VideoAspectRatio.PORTRAIT_9_16.widthPx)
        assertEquals(768, VideoAspectRatio.PORTRAIT_9_16.heightPx)
        assertEquals(576, VideoAspectRatio.FACEBOOK_4_5.widthPx)
        assertEquals(720, VideoAspectRatio.FACEBOOK_4_5.heightPx)
        assertEquals(640, VideoAspectRatio.SQUARE_1_1.widthPx)
        assertEquals(640, VideoAspectRatio.SQUARE_1_1.heightPx)
        VideoAspectRatio.entries.forEach { ratio ->
            assertEquals(0, ratio.widthPx % 16)
            assertEquals(0, ratio.heightPx % 16)
        }

        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SettingsDataStore(context)
        store.updateConfig(
            LocalApiConfig(
                videoAspectRatio = VideoAspectRatio.PORTRAIT_9_16,
                animateUploadedImagesAsGif = false,
                narrationMusic = NarrationMusicMood.SAD,
                musicVolume = 0.42f,
            )
        )
        val loaded = store.configFlow.first()
        assertEquals(VideoAspectRatio.PORTRAIT_9_16, loaded.videoAspectRatio)
        assertFalse(loaded.animateUploadedImagesAsGif)
        assertEquals(NarrationMusicMood.SAD, loaded.narrationMusic)
        assertEquals(0.42f, loaded.musicVolume, 0.01f)
    }

    @Test
    fun `story mood classifier distinguishes sad happy epic and tense scenes`() {
        assertEquals(
            StoryMood.SAD,
            StoryMood.inferFromTextAndAction(
                title = "Penyesalan di Pantai",
                visualPrompt = "Langit kelabu hujan deras, ibu menangis pilu penuh air mata",
                narrationText = "Tangis duka dan kesedihan mendalam menyelimuti perpisahan itu.",
            )
        )
        assertEquals(
            StoryMood.HAPPY,
            StoryMood.inferFromTextAndAction(
                title = "Pesta Panen Raya",
                visualPrompt = "Warga desa tertawa bahagia ceria di bawah matahari pagi",
                narrationText = "Suasana sangat senang, gembira, dan penuh rasa syukur.",
            )
        )
        assertEquals(
            StoryMood.EPIC,
            StoryMood.inferFromTextAndAction(
                title = "Sumpah Palapa",
                visualPrompt = "Istana Majapahit megah penuh kejayaan maharaja",
                narrationText = "Dengan sumpah agung ia bertekad menyatukan Nusantara.",
            )
        )
        assertEquals(
            StoryMood.TENSE,
            StoryMood.inferFromTextAndAction(
                title = "Badai di Tengah Laut",
                visualPrompt = "Badai petir dan ombak besar menghantam kapal di pertempuran",
                narrationText = "Ketegangan memuncak saat serangan musuh datang dalam bahaya.",
            )
        )
    }

    @Test
    fun `procedural music synthesizer mixes narration and mood music without clipping`() {
        val sampleRate = ProceduralMusicSynthesizer.SAMPLE_RATE
        val durationMs = 4000L
        val voicePcm = ShortArray((sampleRate * 4)) { idx ->
            if (idx in (sampleRate / 2)..(sampleRate * 2)) 8000 else 0
        }
        val segments = ProceduralMusicSynthesizer.resolveSegmentsForScenes(
            musicMood = NarrationMusicMood.AUTO_CERITA,
            sceneDurationsMs = listOf(2000L, 2000L),
            sceneMoods = listOf(StoryMood.SAD, StoryMood.HAPPY),
        )
        assertEquals(2, segments.size)
        assertEquals(StoryMood.SAD, segments[0].mood)
        assertEquals(StoryMood.HAPPY, segments[1].mood)

        val mixed = ProceduralMusicSynthesizer.mixNarrationWithMusic(
            narrationPcm = voicePcm,
            musicMood = NarrationMusicMood.AUTO_CERITA,
            musicVolume = 0.35f,
            segments = segments,
        )
        assertEquals(voicePcm.size, mixed.size)
        // Silent region of voice should now contain synthesized music energy
        val tailEnergy = mixed.slice((sampleRate * 3) until mixed.size).maxOf { abs(it.toInt()) }
        assertTrue("Expected synthesized music in tail region, got $tailEnergy", tailEnergy > 200)
        // Check soft limiter prevents saturation/clipping beyond Int16 range
        assertTrue(mixed.all { it >= Short.MIN_VALUE && it <= Short.MAX_VALUE })
    }

    @Test
    fun `animated gif exporter produces valid GIF89a files for both 16_9 and 9_16`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bmp = Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(65, 130, 195))
        }
        val scene = HistoricalScene(
            index = 0,
            title = "Kisah Sedih",
            visualPrompt = "Hujan sendu",
            narrationText = "Cerita penuh haru dan air mata",
            eraTag = "Nusantara",
            durationMs = 5000L,
            sceneMood = StoryMood.SAD,
        )
        val asset = SceneVisualAsset(scene = scene, bitmap = bmp, isAiRenderedImage = true)

        try {
            listOf(VideoAspectRatio.LANDSCAPE_16_9, VideoAspectRatio.PORTRAIT_9_16).forEach { ratio ->
                val outGif = File(context.cacheDir, "test_mood_${ratio.widthPx}x${ratio.heightPx}.gif")
                AnimatedGifExporter.exportAnimatedMoodGif(
                    assets = listOf(asset),
                    aspectRatio = ratio,
                    outputGifFile = outGif,
                    framesPerScene = 4,
                    delayCs = 12,
                )
                assertTrue(outGif.exists())
                val bytes = outGif.readBytes()
                assertTrue("GIF file too small: ${bytes.size}", bytes.size > 200)
                val header = String(bytes, 0, 6)
                assertEquals("GIF89a", header)
                assertEquals(0x3B.toByte(), bytes.last())
                outGif.delete()
            }
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun `studio quick icon toolbar includes aspect ratio and music tools`() {
        assertTrue(StudioQuickTool.entries.contains(StudioQuickTool.RATIO))
        assertTrue(StudioQuickTool.entries.contains(StudioQuickTool.MUSIC))
    }

    @Test
    fun `caption color palette includes Hitam #000000 and DataStore persists edge coordinates`() = runBlocking {
        assertTrue(STUDIO_CAPTION_COLOR_PALETTE.any { it.first == "#000000" && it.second == "Hitam" })
        assertTrue(STUDIO_CAPTION_COLOR_PALETTE.any { it.first == "#263238" })

        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SettingsDataStore(context)
        store.updateConfig(
            LocalApiConfig(
                captionColorHex = "#000000",
                captionPosX = 0.02f,
                captionPosY = 0.98f,
            )
        )
        val loaded = store.configFlow.first()
        assertEquals("#000000", loaded.captionColorHex)
        assertEquals(0.02f, loaded.captionPosX, 0.001f)
        assertEquals(0.98f, loaded.captionPosY, 0.001f)
    }

    @Test
    fun `pending generation store round-trips background jobs and pending deliveries per userId`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = PendingGenerationStore(context)
        val userId = "user_sync_test_1"
        store.clearPendingJob(userId)
        store.clearPendingDeliveries(userId)

        val job = PendingGenerationJob(
            jobId = "job_12345",
            userId = userId,
            rawPrompt = "Prompt 1: Sejarah Majapahit.\nPrompt 2: Sumpah Palapa.",
            templateId = "sinematik",
            batchModeId = BatchOutputMode.COMBINED_ONE.id,
            targetVideoCount = 2,
            aspectRatioId = VideoAspectRatio.FACEBOOK_4_5.id,
            animateImagesAsGif = true,
            musicMoodId = NarrationMusicMood.AUTO_CERITA.id,
            musicVolume = 0.30f,
            voiceId = NarrationVoiceOption.NARATOR_WIBAWA.id,
            selectedCustomVoiceId = "bundled_salma_2",
            captionFontId = CaptionFontOption.CINZEL.id,
            captionPositionId = "bottom",
            captionSizeSp = 18,
            captionColorHex = "#000000",
            captionBoxStyleId = CaptionBoxStyleOption.MINIMAL_SHADOW.id,
            captionTextShapeId = CaptionTextShape.NORMAL.id,
            captionPosX = 0.02f,
            captionPosY = 0.98f,
            economyMode = true,
            selectedMultiSegments = listOf("Sejarah Majapahit.", "Sumpah Palapa."),
        )
        store.savePendingJob(job)
        val loadedJob = store.loadPendingJob(userId)
        assertEquals("job_12345", loadedJob?.jobId)
        assertEquals(VideoAspectRatio.FACEBOOK_4_5, loadedJob?.resolveAspectRatio())
        assertEquals("bundled_salma_2", loadedJob?.selectedCustomVoiceId)
        assertEquals("#000000", loadedJob?.captionColorHex)
        assertEquals(0.02f, loadedJob?.captionPosX ?: 0f, 0.001f)
        assertEquals(0.98f, loadedJob?.captionPosY ?: 0f, 0.001f)
        assertEquals(2, loadedJob?.selectedMultiSegments?.size)

        val delivery = VideoProject(
            userId = userId,
            title = "Hasil Latar Belakang",
            prompt = "Sejarah Majapahit",
            localFileName = "bg_test_1.mp4",
        )
        store.savePendingDeliveries(userId, listOf(delivery))
        val deliveries = store.loadPendingDeliveries(userId)
        assertEquals(1, deliveries.size)
        assertEquals("bg_test_1.mp4", deliveries.first().localFileName)

        store.clearPendingJob(userId)
        store.clearPendingDeliveries(userId)
        assertEquals(null, store.loadPendingJob(userId))
        assertTrue(store.loadPendingDeliveries(userId).isEmpty())
    }

    @Test
    fun `bundled salma voices are configured with female default spec for consistent synthesis`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val specs = VideoFileStorage(context).bundledVoiceSpecs
        val salma2 = specs.first { it.stableId == "bundled_salma_2" }
        val salma1 = specs.first { it.stableId == "bundled_salma_1" }
        val salma3 = specs.first { it.stableId == "bundled_salma_3" }
        assertFalse(salma1.preferMaleDefault)
        assertFalse(salma2.preferMaleDefault)
        assertFalse(salma3.preferMaleDefault)
    }
}
