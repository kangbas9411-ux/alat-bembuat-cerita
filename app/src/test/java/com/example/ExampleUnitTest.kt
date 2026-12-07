package com.example

import com.example.model.BatchOutputMode
import com.example.model.CaptionBoxStyleOption
import com.example.model.CaptionFontOption
import com.example.model.CaptionTextShape
import com.example.model.NarrationMusicMood
import com.example.model.NarrationVoiceOption
import com.example.model.VideoAspectRatio
import com.example.service.PendingGenerationJob
import com.example.ui.components.STUDIO_CAPTION_COLOR_PALETTE
import com.example.ui.components.computeCornerDragCaptionSizeSp
import com.example.ui.components.computePinchedCaptionSizeSp
import org.junit.Assert.*
import org.junit.Test

/**
 * Pure JVM unit tests for KisahLayar core studio logic.
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun captionPaletteAndFacebookRatiosWork() {
    assertTrue(STUDIO_CAPTION_COLOR_PALETTE.any { it.first == "#000000" && it.second == "Hitam" })
    assertEquals(576, VideoAspectRatio.FACEBOOK_4_5.widthPx)
    assertEquals(720, VideoAspectRatio.FACEBOOK_4_5.heightPx)
    assertEquals(640, VideoAspectRatio.SQUARE_1_1.widthPx)
    assertEquals(640, VideoAspectRatio.SQUARE_1_1.heightPx)
    assertEquals(8, computePinchedCaptionSizeSp(18, 0.2f))
    assertEquals(32, computeCornerDragCaptionSizeSp(20, 500f, 18f))
  }

  @Test
  fun pendingGenerationJobResolversReturnExpectedTypes() {
    val job = PendingGenerationJob(
      jobId = "j1",
      userId = "u1",
      rawPrompt = "Prompt 1: Sejarah",
      templateId = "sinematik",
      batchModeId = BatchOutputMode.COMBINED_ONE.id,
      targetVideoCount = 3,
      aspectRatioId = VideoAspectRatio.FACEBOOK_4_5.id,
      animateImagesAsGif = true,
      musicMoodId = NarrationMusicMood.AUTO_CERITA.id,
      musicVolume = 0.26f,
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
    )
    assertEquals(VideoAspectRatio.FACEBOOK_4_5, job.resolveAspectRatio())
    assertEquals(BatchOutputMode.COMBINED_ONE, job.resolveBatchMode())
    assertEquals("bundled_salma_2", job.selectedCustomVoiceId)
    assertEquals("#000000", job.captionColorHex)
  }

  @Test
  fun samsungAndGoogleTtsGenderDescriptorsAreRecognized() {
    assertTrue(com.example.api.tts.ModularNarrationTtsAdapter.isExplicitMaleVoiceDescriptor("id-id-x-idd-local"))
    assertTrue(com.example.api.tts.ModularNarrationTtsAdapter.isExplicitMaleVoiceDescriptor("samsung-id-SMTm00"))
    assertFalse(com.example.api.tts.ModularNarrationTtsAdapter.isExplicitMaleVoiceDescriptor("samsung-id-SMTf00"))
    assertTrue(com.example.api.tts.ModularNarrationTtsAdapter.isExplicitFemaleVoiceDescriptor("samsung-id-SMTf00"))
    assertTrue(com.example.api.tts.ModularNarrationTtsAdapter.isExplicitFemaleVoiceDescriptor("id-id-x-idc-network"))
  }
}
