package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.example.api.tts.ModularNarrationTtsAdapter
import com.example.api.video.SmartCollageProcessor
import com.example.model.HistoricalScene
import com.example.model.ImportedSceneMedia
import com.example.model.SceneEnvironment
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.io.path.createTempDirectory
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SmartCollageAndVoiceTest {

    private fun paintTexturedPanel(
        pixels: IntArray,
        stride: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        bgColor: Int,
        accentColor: Int,
    ) {
        val blockSize = 48
        for (y in top until bottom) {
            val rowOffset = y * stride
            val r = (y - top) / blockSize
            for (x in left until right) {
                val c = (x - left) / blockSize
                pixels[rowOffset + x] = if ((r + c) % 2 == 0) accentColor else bgColor
            }
        }
    }

    @Test
    fun `splitCollageIfNeeded crops 2x2 white-gutter collage into 4 panels`() = runBlocking {
        val tempDir = createTempDirectory("collage_gutter_test").toFile()
        try {
            val w = 800
            val h = 800
            val pixels = IntArray(w * h) { Color.WHITE }

            // 4 textured quadrants separated by crisp 24px white gutters
            paintTexturedPanel(pixels, w, 0, 0, 388, 388, Color.rgb(18, 90, 190), Color.rgb(220, 240, 255))
            paintTexturedPanel(pixels, w, 412, 0, 800, 388, Color.rgb(25, 130, 50), Color.rgb(225, 250, 210))
            paintTexturedPanel(pixels, w, 0, 412, 388, 800, Color.rgb(190, 60, 20), Color.rgb(255, 225, 175))
            paintTexturedPanel(pixels, w, 412, 412, 800, 800, Color.rgb(110, 45, 150), Color.rgb(245, 220, 255))

            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.setPixels(pixels, 0, w, 0, 0, w, h)

            val collageFile = File(tempDir, "collage_2x2.png")
            FileOutputStream(collageFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()

            val processor = SmartCollageProcessor()
            val outDir = File(tempDir, "panels")
            val rawMedia = ImportedSceneMedia(
                id = "c1",
                localPath = collageFile.absolutePath,
                isVideo = false,
                displayName = "Kolase 2x2",
            )

            val outcome = processor.splitCollageIfNeeded(rawMedia, outDir, economyMode = true)
            assertTrue("Expected collage to be detected (method=${outcome.detectionMethod})", outcome.wasCollage)
            assertEquals("Expected 4 panels from 2x2 collage", 4, outcome.detectedPanelCount)
            assertEquals(4, outcome.mediaItems.size)
            assertTrue(outcome.mediaItems.all { File(it.localPath).exists() && File(it.localPath).length() > 0L })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `matchMediaToStoryScenes aligns visual panels to matching story environments`() = runBlocking {
        val tempDir = createTempDirectory("story_match_test").toFile()
        try {
            fun writeSolidImage(name: String, color: Int): ImportedSceneMedia {
                val bmp = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(color)
                val f = File(tempDir, "$name.jpg")
                FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                bmp.recycle()
                return ImportedSceneMedia(
                    id = name,
                    localPath = f.absolutePath,
                    isVideo = false,
                    displayName = name,
                )
            }

            // Intentionally scrambled order: Forest green, Kingdom warm-red, Ocean deep-blue
            val greenForestImg = writeSolidImage("panel_forest", Color.rgb(24, 155, 48))
            val warmKingdomImg = writeSolidImage("panel_kingdom", Color.rgb(210, 75, 28))
            val blueOceanImg = writeSolidImage("panel_ocean", Color.rgb(20, 85, 215))

            val scenes = listOf(
                HistoricalScene(
                    index = 0,
                    title = "Berlayar di Lautan",
                    visualPrompt = "Kapal mengarungi lautan biru",
                    narrationText = "Malin berlayar jauh menembus ombak lautan.",
                    eraTag = "Pesisir",
                    durationMs = 5000L,
                    sceneEnvironment = SceneEnvironment.OCEAN,
                ),
                HistoricalScene(
                    index = 1,
                    title = "Pendopo Kerajaan",
                    visualPrompt = "Istana emas penuh obor",
                    narrationText = "Raja menyambut para utusan di balairung istana.",
                    eraTag = "Kerajaan",
                    durationMs = 5000L,
                    sceneEnvironment = SceneEnvironment.KINGDOM,
                ),
                HistoricalScene(
                    index = 2,
                    title = "Rimba Nusantara",
                    visualPrompt = "Hutan hijau lebat berkabut",
                    narrationText = "Pasukan menyusuri hutan belantara yang rimbun.",
                    eraTag = "Hutan",
                    durationMs = 5000L,
                    sceneEnvironment = SceneEnvironment.FOREST,
                ),
            )

            val processor = SmartCollageProcessor()
            val outcome = processor.matchMediaToStoryScenes(
                scenes = scenes,
                media = listOf(greenForestImg, warmKingdomImg, blueOceanImg),
                economyMode = true,
            )

            assertFalse(outcome.usedGeminiVision)
            assertEquals(3, outcome.orderedMediaPerScene.size)
            assertEquals("panel_ocean", outcome.orderedMediaPerScene[0].id)
            assertEquals("panel_kingdom", outcome.orderedMediaPerScene[1].id)
            assertEquals("panel_forest", outcome.orderedMediaPerScene[2].id)
            assertEquals(2, outcome.updatedMediaLibrary[0].matchedSceneIndex)
            assertEquals(1, outcome.updatedMediaLibrary[1].matchedSceneIndex)
            assertEquals(0, outcome.updatedMediaLibrary[2].matchedSceneIndex)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `analyzeVoiceAudioProfile distinguishes male low pitch vs female higher pitch WAV`() {
        val tempDir = createTempDirectory("voice_profile_test").toFile()
        try {
            fun writeToneWav(name: String, freqHz: Double): File {
                val sampleRate = 44100
                val frames = sampleRate // 1 second
                val pcm = ByteArray(frames * 2)
                val bb = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until frames) {
                    val t = i.toDouble() / sampleRate.toDouble()
                    val value = (sin(2.0 * PI * freqHz * t) * 18000.0)
                        .roundToInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                    bb.putShort(value)
                }
                val file = File(tempDir, name)
                ModularNarrationTtsAdapter.writePcm16Wav(file, pcm, sampleRate, 1)
                return file
            }

            val maleWav = writeToneWav("male_115hz.wav", 115.0)
            val femaleWav = writeToneWav("female_220hz.wav", 220.0)

            val maleProfile = ModularNarrationTtsAdapter.analyzeVoiceAudioProfile(maleWav)
            val femaleProfile = ModularNarrationTtsAdapter.analyzeVoiceAudioProfile(femaleWav)

            assertTrue("Expected male F0 near 115Hz, got ${maleProfile.medianF0Hz}", maleProfile.medianF0Hz in 105f..125f)
            assertTrue("Expected preferMale=true for 115Hz", maleProfile.preferMale)

            assertTrue("Expected female F0 near 220Hz, got ${femaleProfile.medianF0Hz}", femaleProfile.medianF0Hz in 208f..232f)
            assertFalse("Expected preferMale=false for 220Hz", femaleProfile.preferMale)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
