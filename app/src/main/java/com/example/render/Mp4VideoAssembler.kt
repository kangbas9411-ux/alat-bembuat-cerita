package com.example.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.api.tts.MoodAudioSegment
import com.example.api.tts.ProceduralMusicSynthesizer
import com.example.api.video.SceneVisualAsset
import com.example.model.CaptionBoxStyleOption
import com.example.model.CaptionFontOption
import com.example.model.CaptionPositionOption
import com.example.model.CaptionTextShape
import com.example.model.CharacterAction
import com.example.model.CharacterRole
import com.example.model.HistoricalScene
import com.example.model.NarrationMusicMood
import com.example.model.SubtitleCue
import com.example.model.VideoAspectRatio
import com.example.model.VideoTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class Mp4RenderSpec(
    val title: String,
    val eraLabel: String,
    val template: VideoTemplate,
    val assets: List<SceneVisualAsset>,
    val subtitles: List<SubtitleCue>,
    val wavAudioFile: File,
    val totalDurationMs: Long,
    val captionFont: CaptionFontOption,
    val captionPosition: CaptionPositionOption,
    val captionSizeSp: Int,
    val captionColorHex: String,
    val captionBoxStyle: CaptionBoxStyleOption,
    val captionTextShape: CaptionTextShape = CaptionTextShape.NORMAL,
    val captionPosX: Float? = null,
    val captionPosY: Float? = null,
    val aspectRatio: VideoAspectRatio = VideoAspectRatio.LANDSCAPE_16_9,
    val animateUploadedImagesAsGif: Boolean = true,
    val narrationMusic: NarrationMusicMood = NarrationMusicMood.AUTO_CERITA,
    val musicVolume: Float = 0.26f,
    val moodAudioSegments: List<MoodAudioSegment> = emptyList(),
    val outputMp4File: File,
)

private data class EncodedPacket(
    val data: ByteArray,
    val ptsUs: Long,
    val flags: Int,
)

class Mp4VideoAssembler(private val context: Context) {

    companion object {
        private const val FPS = 16
        private const val VIDEO_BITRATE = 1_800_000
        private const val AUDIO_SAMPLE_RATE = 44100
        private const val AUDIO_BITRATE = 96_000
    }

    suspend fun assembleMp4(
        spec: Mp4RenderSpec,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.Default) {
        require(spec.assets.isNotEmpty()) { "Daftar adegan visual tidak boleh kosong." }
        spec.outputMp4File.parentFile?.mkdirs()
        if (spec.outputMp4File.exists()) {
            spec.outputMp4File.delete()
        }

        val frameW = spec.aspectRatio.widthPx
        val frameH = spec.aspectRatio.heightPx

        onProgress(0.05f)
        val totalDurationMs = spec.totalDurationMs.coerceIn(4000L, 600_000L)
        val voicePcm = loadAndNormalizeWavTo44100Mono(spec.wavAudioFile, totalDurationMs)
        val effectiveSegments = spec.moodAudioSegments.ifEmpty {
            val sceneCount = spec.assets.size.coerceAtLeast(1)
            val perDur = totalDurationMs / sceneCount
            ProceduralMusicSynthesizer.resolveSegmentsForScenes(
                musicMood = spec.narrationMusic,
                sceneDurationsMs = List(sceneCount) { perDur },
                sceneMoods = spec.assets.map { it.scene.sceneMood },
            )
        }
        val pcmSamples = ProceduralMusicSynthesizer.mixNarrationWithMusic(
            narrationPcm = voicePcm,
            musicMood = spec.narrationMusic,
            musicVolume = spec.musicVolume,
            segments = effectiveSegments,
        )

        coroutineContext.ensureActive()
        val (audioFormat, audioPackets) = encodePcmToAac(pcmSamples)
        onProgress(0.20f)

        val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, frameW, frameH).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            )
            setInteger(MediaFormat.KEY_BIT_RATE, VIDEO_BITRATE)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val videoEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        videoEncoder.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        videoEncoder.start()

        val muxer = MediaMuxer(spec.outputMp4File.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        var videoTrackIndex = -1
        var audioTrackIndex = -1
        var nextAudioIdx = 0

        val frameBitmap = Bitmap.createBitmap(frameW, frameH, Bitmap.Config.ARGB_8888)
        val frameCanvas = Canvas(frameBitmap)
        val argbPixels = IntArray(frameW * frameH)
        val typeface = loadTypeface(spec.captionFont)

        val totalFrames = ((totalDurationMs * FPS) / 1000L).toInt().coerceAtLeast(FPS * 4)
        val frameDurationUs = 1_000_000L / FPS
        val bufferInfo = MediaCodec.BufferInfo()
        var frameIdx = 0
        var inputDone = false
        var outputDone = false

        try {
            while (!outputDone) {
                coroutineContext.ensureActive()

                if (!inputDone) {
                    val inIndex = videoEncoder.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        if (frameIdx >= totalFrames) {
                            videoEncoder.queueInputBuffer(
                                inIndex,
                                0,
                                0,
                                frameIdx * frameDurationUs,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            val timeMs = (frameIdx * 1000L) / FPS
                            renderFrame(
                                canvas = frameCanvas,
                                frameW = frameW,
                                frameH = frameH,
                                spec = spec,
                                timeMs = timeMs,
                                totalDurationMs = totalDurationMs,
                                typeface = typeface,
                            )
                            frameBitmap.getPixels(argbPixels, 0, frameW, 0, 0, frameW, frameH)

                            val image = runCatching { videoEncoder.getInputImage(inIndex) }.getOrNull()
                            val bytesWritten = if (image != null) {
                                fillImageFromArgb(image, argbPixels, frameW, frameH)
                            } else {
                                val buf = videoEncoder.getInputBuffer(inIndex)!!
                                fillBufferI420FromArgb(buf, argbPixels, frameW, frameH)
                            }

                            videoEncoder.queueInputBuffer(
                                inIndex,
                                0,
                                bytesWritten,
                                frameIdx * frameDurationUs,
                                0
                            )
                            frameIdx++
                            val pct = 0.20f + 0.75f * (frameIdx.toFloat() / totalFrames.toFloat())
                            onProgress(pct.coerceIn(0.20f, 0.96f))
                        }
                    }
                }

                val outIndex = videoEncoder.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            videoTrackIndex = muxer.addTrack(videoEncoder.outputFormat)
                            audioTrackIndex = muxer.addTrack(audioFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outIndex >= 0 -> {
                        val encodedData = videoEncoder.getOutputBuffer(outIndex)
                        if (encodedData != null && bufferInfo.size > 0 &&
                            (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                        ) {
                            if (muxerStarted) {
                                while (nextAudioIdx < audioPackets.size &&
                                    audioPackets[nextAudioIdx].ptsUs <= bufferInfo.presentationTimeUs
                                ) {
                                    val ap = audioPackets[nextAudioIdx++]
                                    val abuf = ByteBuffer.wrap(ap.data)
                                    val aInfo = MediaCodec.BufferInfo().apply {
                                        set(0, ap.data.size, ap.ptsUs, ap.flags)
                                    }
                                    muxer.writeSampleData(audioTrackIndex, abuf, aInfo)
                                }

                                encodedData.position(bufferInfo.offset)
                                encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(videoTrackIndex, encodedData, bufferInfo)
                            }
                        }
                        videoEncoder.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            if (muxerStarted) {
                while (nextAudioIdx < audioPackets.size) {
                    val ap = audioPackets[nextAudioIdx++]
                    val abuf = ByteBuffer.wrap(ap.data)
                    val aInfo = MediaCodec.BufferInfo().apply {
                        set(0, ap.data.size, ap.ptsUs, ap.flags)
                    }
                    muxer.writeSampleData(audioTrackIndex, abuf, aInfo)
                }
            }
            onProgress(1f)
        } finally {
            frameBitmap.recycle()
            runCatching { videoEncoder.stop() }
            runCatching { videoEncoder.release() }
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
        }

        spec.outputMp4File
    }

    private fun loadTypeface(fontOption: CaptionFontOption): Typeface {
        val resId = when (fontOption) {
            CaptionFontOption.CINZEL -> R.font.cinzel
            CaptionFontOption.JAKARTA -> R.font.plus_jakarta_sans
            CaptionFontOption.MONO -> R.font.jetbrains_mono
        }
        return runCatching { ResourcesCompat.getFont(context, resId) }.getOrNull() ?: Typeface.DEFAULT_BOLD
    }

    private fun applyTextShapeTypeface(base: Typeface, shape: CaptionTextShape): Typeface = when (shape) {
        CaptionTextShape.NORMAL -> base
        CaptionTextShape.BOLD, CaptionTextShape.UPPERCASE -> Typeface.create(base, Typeface.BOLD)
        CaptionTextShape.ITALIC -> Typeface.create(base, Typeface.ITALIC)
    }

    private fun renderFrame(
        canvas: Canvas,
        frameW: Int,
        frameH: Int,
        spec: Mp4RenderSpec,
        timeMs: Long,
        totalDurationMs: Long,
        typeface: Typeface,
    ) {
        val assets = spec.assets
        val sceneCount = assets.size
        val rawDurations = LongArray(sceneCount) { i ->
            assets[i].scene.durationMs.coerceAtLeast(1000L)
        }
        val rawTotal = rawDurations.sum().coerceAtLeast(1L)
        var accStartMs = 0L
        var sceneIndex = sceneCount - 1
        var sceneDuration = (totalDurationMs / sceneCount).coerceAtLeast(1000L)
        var sceneLocalMs = 0L
        for (i in 0 until sceneCount) {
            val scaledDur = if (i == sceneCount - 1) {
                (totalDurationMs - accStartMs).coerceAtLeast(1000L)
            } else {
                kotlin.math.round((rawDurations[i].toDouble() / rawTotal.toDouble()) * totalDurationMs.toDouble())
                    .toLong()
                    .coerceAtLeast(1000L)
            }
            if (timeMs < accStartMs + scaledDur || i == sceneCount - 1) {
                sceneIndex = i
                sceneDuration = scaledDur
                sceneLocalMs = (timeMs - accStartMs).coerceAtLeast(0L)
                break
            }
            accStartMs += scaledDur
        }
        val sceneProgress = (sceneLocalMs.toFloat() / sceneDuration.toFloat()).coerceIn(0f, 1f)
        val timeSec = timeMs / 1000f

        val currentAsset = assets[sceneIndex]
        canvas.drawColor(Color.BLACK)

        val motionFrames = currentAsset.motionFrames
        if (!motionFrames.isNullOrEmpty()) {
            val frameIdx = (sceneProgress * motionFrames.size).toInt().coerceIn(0, motionFrames.lastIndex)
            drawScaledScene(canvas, frameW, frameH, motionFrames[frameIdx], 1.02f, 0f, 255)
        } else if (currentAsset.isAiRenderedImage && spec.animateUploadedImagesAsGif) {
            MoodMotionEffects.drawMoodAdaptedImageFrame(
                canvas = canvas,
                sourceBitmap = currentAsset.bitmap,
                targetW = frameW,
                targetH = frameH,
                mood = currentAsset.scene.sceneMood,
                progress = sceneProgress,
                timeSec = timeSec,
                sceneSeed = sceneIndex,
            )
        } else {
            // Smooth Ken Burns zoom + pan
            val zoom = 1.0f + 0.08f * sceneProgress
            val panShift = if (sceneIndex % 2 == 0) (sceneProgress - 0.5f) * 26f else (0.5f - sceneProgress) * 26f
            drawScaledScene(canvas, frameW, frameH, currentAsset.bitmap, zoom, panShift, 255)
        }

        if (!currentAsset.isAiRenderedImage) {
            // Bright fluffy white clouds & crisp distant birds
            drawDriftingCloudsAndBirds(canvas, frameW, timeSec)
            // Natural colorful scenery (harbor town, ocean, lush village, forest, royal hall) + 3D Stickman characters
            drawDynamicSceneAndCharacters(
                canvas = canvas,
                frameW = frameW,
                frameH = frameH,
                scene = currentAsset.scene,
                template = spec.template,
                sceneProgress = sceneProgress,
                timeSec = timeSec,
            )
        } else if (!spec.animateUploadedImagesAsGif) {
            // Soft sunlit sparkles only when user disabled mood GIF overlays
            drawAtmosphericParticles(canvas, frameW, frameH, timeSec)
        }

        // Smooth crossfade between connected scenes
        val fadeWindowMs = 280L
        if (sceneIndex < sceneCount - 1 && sceneLocalMs > sceneDuration - fadeWindowMs) {
            val fadeAlpha = (((sceneLocalMs - (sceneDuration - fadeWindowMs)).toFloat() / fadeWindowMs) * 140f)
                .roundToInt()
                .coerceIn(0, 140)
            canvas.drawColor(Color.argb(fadeAlpha, 18, 28, 42))
        }

        // Clean template framing (preserving pure natural colors!)
        drawTemplateOverlay(canvas, frameW, frameH, spec, currentAsset.scene, timeMs, totalDurationMs, typeface)

        // Synchronized subtitle overlay ("Teks Otomatis")
        val activeCue = spec.subtitles.firstOrNull { cue ->
            timeMs >= cue.startMs && timeMs <= cue.endMs
        }
        if (activeCue != null && activeCue.text.isNotBlank()) {
            drawSubtitle(canvas, frameW, frameH, activeCue.text, spec, typeface)
        }
    }

    private fun drawDriftingCloudsAndBirds(canvas: Canvas, frameW: Int, timeSec: Float) {
        val w = frameW.toFloat()
        val cloudShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x44B5D6EC }
        val cloudWhite = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF5FFFFFF.toInt() }
        for (c in 0 until 4) {
            val baseX = ((c * 235f + timeSec * (11f + c * 3.5f)) % (w + 220f)) - 120f
            val baseY = 46f + (c % 2) * 30f
            // 3D fluffy cloud puffs
            canvas.drawOval(baseX + 4f, baseY + 6f, baseX + 132f, baseY + 38f, cloudShadow)
            canvas.drawOval(baseX, baseY, baseX + 128f, baseY + 34f, cloudWhite)
            canvas.drawCircle(baseX + 38f, baseY + 8f, 22f, cloudWhite)
            canvas.drawCircle(baseX + 74f, baseY + 2f, 26f, cloudWhite)
            canvas.drawCircle(baseX + 102f, baseY + 12f, 18f, cloudWhite)
        }

        // Crisp dark birds flapping across sky
        val birdPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCC243447.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
            strokeCap = Paint.Cap.ROUND
        }
        for (b in 0 until 3) {
            val bx = ((b * 210f + timeSec * (28f + b * 6f)) % (w + 120f)) - 60f
            val by = 78f + b * 16f + sin(timeSec * 3f + b) * 4f
            val flap = sin(timeSec * 9f + b * 1.4f) * 6f
            val path = Path().apply {
                moveTo(bx - 11f, by + flap)
                quadTo(bx - 4f, by - 4f, bx, by)
                quadTo(bx + 4f, by - 4f, bx + 11f, by + flap)
            }
            canvas.drawPath(path, birdPaint)
        }
    }

    private fun drawDynamicSceneAndCharacters(
        canvas: Canvas,
        frameW: Int,
        frameH: Int,
        scene: HistoricalScene,
        template: VideoTemplate,
        sceneProgress: Float,
        timeSec: Float,
    ) {
        val w = frameW.toFloat()
        val h = frameH.toFloat()
        val groundY = h * 0.72f
        val charScaleMul = if (frameW < frameH) 0.86f else 1.0f
        val promptLower = (scene.visualPrompt + " " + scene.title).lowercase()
        val env = scene.sceneEnvironment

        val isSeaScene = env == com.example.model.SceneEnvironment.OCEAN ||
            env == com.example.model.SceneEnvironment.HARBOR ||
            scene.characterAction == CharacterAction.SAILING ||
            "kapal" in promptLower || "laut" in promptLower || "berlayar" in promptLower ||
            "pantai" in promptLower || "pelabuhan" in promptLower || "ombak" in promptLower
        val isRoyalOrTemple = env == com.example.model.SceneEnvironment.KINGDOM ||
            scene.characterAction == CharacterAction.ROYAL_COURT ||
            "kerajaan" in promptLower || "istana" in promptLower || "raja" in promptLower ||
            "candi" in promptLower || "majapahit" in promptLower || "pendopo" in promptLower

        if (isSeaScene) {
            // Colorful harbor buildings in background when near harbor/ship
            if (env == com.example.model.SceneEnvironment.HARBOR || scene.characterAction != CharacterAction.SAILING) {
                drawHarborTownBuildings(canvas, w, groundY)
            }
            drawAnimatedOcean(canvas, w, h, groundY, timeSec)
        } else {
            drawGroundTerrain(canvas, w, h, groundY, isRoyalOrTemple)
        }

        // Background architecture & natural greenery props
        when {
            scene.characterAction == CharacterAction.SAILING -> {
                val shipX = w * (0.30f + 0.40f * sceneProgress)
                val bobY = sin(timeSec * 2.6f) * 4.5f
                val tiltDeg = sin(timeSec * 2.1f) * 2.2f
                canvas.save()
                canvas.translate(shipX, groundY + bobY)
                canvas.rotate(tiltDeg)
                drawDetailedPhinisiShip(canvas, 0f, 0f, timeSec)
                // Captain Stickman at helm + crew member in red bandana
                drawArticulatedCharacter(
                    canvas = canvas,
                    x = -12f * charScaleMul,
                    footY = -20f,
                    scale = 0.68f * charScaleMul,
                    role = CharacterRole.KING_QUEEN,
                    action = CharacterAction.SAILING,
                    timeSec = timeSec,
                    facingRight = true,
                    shirtColor = 0xFF2155A3.toInt(),
                    clothColor = 0xFF1A2942.toInt(),
                )
                drawArticulatedCharacter(
                    canvas = canvas,
                    x = 54f * charScaleMul,
                    footY = -18f,
                    scale = 0.60f * charScaleMul,
                    role = CharacterRole.MALIN_SAILOR,
                    action = CharacterAction.SPEECH,
                    timeSec = timeSec + 0.4f,
                    facingRight = false,
                    shirtColor = 0xFFD93B3B.toInt(),
                    clothColor = 0xFF2A3B4C.toInt(),
                )
                canvas.restore()
            }
            isSeaScene -> {
                // Wooden galleon anchored at colorful harbor + sandy green shoreline on left
                val shipX = w * 0.74f
                val bobY = sin(timeSec * 2.2f) * 4f
                canvas.save()
                canvas.translate(shipX, groundY - 4f + bobY)
                canvas.rotate(sin(timeSec * 1.9f) * 1.8f)
                if (frameW < frameH) canvas.scale(0.84f, 0.84f)
                drawDetailedPhinisiShip(canvas, 0f, 0f, timeSec)
                canvas.restore()

                val shorePath = Path().apply {
                    moveTo(0f, h)
                    lineTo(0f, groundY - 8f)
                    quadTo(w * 0.42f, groundY - 12f, w * 0.64f, h)
                    close()
                }
                canvas.drawPath(shorePath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE6C88A.toInt() })
                val grassEdge = Path().apply {
                    moveTo(0f, groundY - 8f)
                    quadTo(w * 0.25f, groundY - 16f, w * 0.45f, groundY + 12f)
                    lineTo(0f, groundY + 24f)
                    close()
                }
                canvas.drawPath(grassEdge, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF53B24C.toInt() })
                drawSwayingPalmTree(canvas, w * 0.11f, groundY + 4f, timeSec)
            }
            isRoyalOrTemple -> {
                drawRoyalPalaceBackdrop(canvas, w, groundY, timeSec)
            }
            else -> {
                drawVillageHousesAndTrees(canvas, w, groundY, timeSec)
            }
        }

        // Expressive 3D Stickman Characters in Natural Vibrant Colors
        when (scene.characterAction) {
            CharacterAction.WALKING -> {
                val walkX = w * (0.18f + 0.56f * sceneProgress)
                drawArticulatedCharacter(
                    canvas = canvas,
                    x = walkX,
                    footY = groundY + 34f,
                    scale = 1.05f * charScaleMul,
                    role = scene.characterRole,
                    action = CharacterAction.WALKING,
                    timeSec = timeSec,
                    facingRight = true,
                    shirtColor = 0xFF2E86DE.toInt(),
                    clothColor = 0xFF2C3E50.toInt(),
                )
                val companionX = w * (0.08f + 0.46f * sceneProgress)
                drawArticulatedCharacter(
                    canvas = canvas,
                    x = companionX,
                    footY = groundY + 26f,
                    scale = 0.88f * charScaleMul,
                    role = if (scene.characterRole == CharacterRole.MOTHER_ELDER) CharacterRole.TRAVELER else CharacterRole.MOTHER_ELDER,
                    action = CharacterAction.WALKING,
                    timeSec = timeSec + 0.45f,
                    facingRight = true,
                    shirtColor = 0xFFE67E22.toInt(),
                    clothColor = 0xFF5D4037.toInt(),
                )
            }

            CharacterAction.KNEELING -> {
                drawArticulatedCharacter(
                    canvas = canvas,
                    x = w * 0.34f,
                    footY = groundY + 34f,
                    scale = 1.05f * charScaleMul,
                    role = scene.characterRole,
                    action = CharacterAction.KNEELING,
                    timeSec = timeSec,
                    facingRight = true,
                    shirtColor = 0xFF2E86DE.toInt(),
                    clothColor = 0xFF34495E.toInt(),
                )
                drawArticulatedCharacter(
                    canvas = canvas,
                    x = w * 0.56f,
                    footY = groundY + 32f,
                    scale = 1.04f * charScaleMul,
                    role = CharacterRole.MOTHER_ELDER,
                    action = CharacterAction.SPEECH,
                    timeSec = timeSec + 0.3f,
                    facingRight = false,
                    shirtColor = 0xFF27AE60.toInt(),
                    clothColor = 0xFF4A3426.toInt(),
                )
            }

            CharacterAction.BATTLE -> {
                val advX = w * (0.24f + 0.18f * sceneProgress)
                val oppX = w * (0.72f - 0.14f * sceneProgress)
                drawArticulatedCharacter(
                    canvas = canvas,
                    x = advX,
                    footY = groundY + 34f,
                    scale = 1.08f * charScaleMul,
                    role = CharacterRole.WARRIOR,
                    action = CharacterAction.BATTLE,
                    timeSec = timeSec,
                    facingRight = true,
                    shirtColor = 0xFFD63031.toInt(),
                    clothColor = 0xFF2D3436.toInt(),
                )
                drawArticulatedCharacter(
                    canvas = canvas,
                    x = oppX,
                    footY = groundY + 34f,
                    scale = 1.02f * charScaleMul,
                    role = CharacterRole.WARRIOR,
                    action = CharacterAction.BATTLE,
                    timeSec = timeSec + 0.5f,
                    facingRight = false,
                    shirtColor = 0xFF0984E3.toInt(),
                    clothColor = 0xFF2C3E50.toInt(),
                )
            }

            CharacterAction.ROYAL_COURT,
            CharacterAction.SPEECH -> {
                drawArticulatedCharacter(
                    canvas = canvas,
                    x = w * 0.34f,
                    footY = groundY + 34f,
                    scale = 1.08f * charScaleMul,
                    role = scene.characterRole,
                    action = CharacterAction.SPEECH,
                    timeSec = timeSec,
                    facingRight = true,
                    shirtColor = 0xFFC0392B.toInt(),
                    clothColor = 0xFFF39C12.toInt(),
                )
                drawArticulatedCharacter(
                    canvas = canvas,
                    x = w * 0.57f,
                    footY = groundY + 34f,
                    scale = 0.96f * charScaleMul,
                    role = CharacterRole.TRAVELER,
                    action = CharacterAction.SPEECH,
                    timeSec = timeSec + 0.6f,
                    facingRight = false,
                    shirtColor = 0xFF2E86DE.toInt(),
                    clothColor = 0xFF222F3E.toInt(),
                )
                drawArticulatedCharacter(
                    canvas = canvas,
                    x = w * 0.79f,
                    footY = groundY + 26f,
                    scale = 0.88f * charScaleMul,
                    role = CharacterRole.WARRIOR,
                    action = CharacterAction.ROYAL_COURT,
                    timeSec = timeSec,
                    facingRight = false,
                    shirtColor = 0xFF7F8C8D.toInt(),
                    clothColor = 0xFF96281B.toInt(),
                )
                if (template == VideoTemplate.WAYANG) {
                    drawGununganAccent(canvas, w * 0.12f, groundY + 30f)
                }
            }

            CharacterAction.SAILING -> {
                if (scene.index == 0) {
                    drawArticulatedCharacter(
                        canvas = canvas,
                        x = w * 0.12f,
                        footY = groundY + 32f,
                        scale = 0.88f * charScaleMul,
                        role = CharacterRole.MOTHER_ELDER,
                        action = CharacterAction.SPEECH,
                        timeSec = timeSec,
                        facingRight = true,
                        shirtColor = 0xFF27AE60.toInt(),
                        clothColor = 0xFF4A3426.toInt(),
                    )
                }
            }
        }
    }

    private fun drawHarborTownBuildings(canvas: Canvas, w: Float, groundY: Float) {
        val houseColors = listOf(0xFFF6D5A9.toInt(), 0xFFAEE1F9.toInt(), 0xFFF9B4A2.toInt(), 0xFFFFE599.toInt(), 0xFFC8E6C9.toInt())
        val roofColors = listOf(0xFFD35400.toInt(), 0xFFC0392B.toInt(), 0xFFE67E22.toInt(), 0xFF2980B9.toInt())
        val windowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF34495E.toInt() }
        val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF4E342E.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
        }
        var bx = 18f
        var idx = 0
        while (bx < w * 0.62f) {
            val bw = 46f + (idx % 3) * 14f
            val bh = 54f + (idx % 4) * 16f
            val top = groundY - bh + 8f
            val bodyRect = RectF(bx, top, bx + bw, groundY + 12f)
            canvas.drawRect(bodyRect, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = houseColors[idx % houseColors.size] })
            canvas.drawRect(bodyRect, outline)

            val roof = Path().apply {
                moveTo(bx - 5f, top)
                lineTo(bx + bw / 2f, top - 22f)
                lineTo(bx + bw + 5f, top)
                close()
            }
            canvas.drawPath(roof, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = roofColors[idx % roofColors.size] })
            canvas.drawPath(roof, outline)

            canvas.drawRect(bx + 10f, top + 12f, bx + 20f, top + 24f, windowPaint)
            if (bw > 52f) {
                canvas.drawRect(bx + 30f, top + 12f, bx + 40f, top + 24f, windowPaint)
            }
            bx += bw - 2f
            idx++
        }
    }

    private fun drawVillageHousesAndTrees(canvas: Canvas, w: Float, groundY: Float, timeSec: Float) {
        // Cozy Nusantara village cottage on right-background
        val wallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF2D2A9.toInt() }
        val woodPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF7D4E2D.toInt() }
        val roofPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB84A27.toInt() }
        val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF3E2723.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val hx = w * 0.72f
        val body = RectF(hx, groundY - 62f, hx + 110f, groundY + 8f)
        canvas.drawRect(body, wallPaint)
        canvas.drawRect(body, outline)
        canvas.drawRect(hx + 42f, groundY - 36f, hx + 68f, groundY + 8f, woodPaint)
        val roof = Path().apply {
            moveTo(hx - 14f, groundY - 60f)
            lineTo(hx + 55f, groundY - 108f)
            lineTo(hx + 124f, groundY - 60f)
            close()
        }
        canvas.drawPath(roof, roofPaint)
        canvas.drawPath(roof, outline)

        // Lush leafy green trees
        drawLeafyCartoonTree(canvas, w * 0.12f, groundY + 8f, timeSec)
        drawLeafyCartoonTree(canvas, w * 0.91f, groundY + 12f, timeSec + 1.1f)
    }

    private fun drawLeafyCartoonTree(canvas: Canvas, baseX: Float, baseY: Float, timeSec: Float) {
        val sway = sin(timeSec * 1.6f) * 3f
        val trunkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF795548.toInt() }
        canvas.drawRect(baseX - 8f, baseY - 78f, baseX + 8f, baseY, trunkPaint)
        val darkLeaf = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2E7D32.toInt() }
        val brightLeaf = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF4CAF50.toInt() }
        canvas.drawCircle(baseX - 20f + sway, baseY - 82f, 26f, darkLeaf)
        canvas.drawCircle(baseX + 20f + sway, baseY - 82f, 26f, darkLeaf)
        canvas.drawCircle(baseX + sway, baseY - 104f, 32f, brightLeaf)
        canvas.drawCircle(baseX - 10f + sway, baseY - 86f, 22f, brightLeaf)
    }

    private fun drawRoyalPalaceBackdrop(canvas: Canvas, w: Float, groundY: Float, timeSec: Float) {
        // Warm sandstone palace columns & crimson velvet banners
        val columnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 50f, 0f, intArrayOf(0xFFE7D3B0.toInt(), 0xFFC7A87B.toInt()), null, Shader.TileMode.MIRROR)
        }
        val bannerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB71C1C.toInt() }
        val trimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF1C40F.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        for (px in listOf(w * 0.08f, w * 0.88f)) {
            canvas.drawRect(px - 18f, 48f, px + 18f, groundY + 6f, columnPaint)
            canvas.drawRect(px - 24f, groundY - 6f, px + 24f, groundY + 10f, columnPaint)
        }
        // Central royal throne & velvet carpet
        val throneX = w * 0.50f
        canvas.drawRoundRect(RectF(throneX - 40f, groundY - 98f, throneX + 40f, groundY + 4f), 14f, 14f, bannerPaint)
        canvas.drawRoundRect(RectF(throneX - 40f, groundY - 98f, throneX + 40f, groundY + 4f), 14f, 14f, trimPaint)

        // Flickering warm torches beside throne
        for (offset in listOf(-88f, 88f)) {
            val tx = throneX + offset
            canvas.drawRect(tx - 3f, groundY - 56f, tx + 3f, groundY + 6f, Paint().apply { color = 0xFF5D4037.toInt() })
            val flicker = 1f + sin(timeSec * 13f + offset) * 0.22f
            canvas.drawCircle(tx, groundY - 62f, 18f * flicker, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55FFA726 })
            canvas.drawOval(tx - 6f * flicker, groundY - 74f, tx + 6f * flicker, groundY - 54f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFD54F.toInt() })
        }
    }

    private fun drawAnimatedOcean(canvas: Canvas, w: Float, h: Float, horizonY: Float, timeSec: Float) {
        val seaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, horizonY, 0f, h,
                intArrayOf(0xFF34A8E2.toInt(), 0xFF1A7BB9.toInt(), 0xFF0E4F82.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, horizonY, w, h, seaPaint)

        // Bright white & aqua animated ocean waves
        val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xBBFFFFFF.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2.6f
            strokeCap = Paint.Cap.ROUND
        }
        for (row in 0 until 7) {
            val baseY = horizonY + 14f + row * 15f
            val path = Path()
            var x = 0f
            while (x <= w) {
                val y = baseY + sin(x * 0.032f + timeSec * (2.4f + row * 0.25f) + row) * (3.2f + row * 0.4f)
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += 18f
            }
            canvas.drawPath(path, wavePaint)
        }
    }

    private fun drawGroundTerrain(canvas: Canvas, w: Float, h: Float, groundY: Float, isPalace: Boolean) {
        val groundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, groundY, 0f, h,
                if (isPalace) intArrayOf(0xFFE7D3B3.toInt(), 0xFFC2A378.toInt())
                else intArrayOf(0xFF5DBE4B.toInt(), 0xFF388E3C.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, groundY, w, h, groundPaint)

        // Natural cobblestone / earthen road or royal red carpet
        val pathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isPalace) 0xFFB71C1C.toInt() else 0xFFD7B685.toInt()
        }
        canvas.drawRect(0f, groundY + 18f, w, groundY + 46f, pathPaint)
        if (isPalace) {
            val goldLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF1C40F.toInt() }
            canvas.drawRect(0f, groundY + 18f, w, groundY + 21f, goldLine)
            canvas.drawRect(0f, groundY + 43f, w, groundY + 46f, goldLine)
        }
    }

    private fun drawDetailedPhinisiShip(canvas: Canvas, cx: Float, cy: Float, timeSec: Float) {
        val woodDark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF6E3818.toInt() }
        val woodMid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9C5427.toInt() }
        val trimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF5C34B.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF3B1E0D.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val hull = Path().apply {
            moveTo(cx - 118f, cy - 22f)
            lineTo(cx + 132f, cy - 30f)
            lineTo(cx + 98f, cy + 18f)
            lineTo(cx - 90f, cy + 18f)
            close()
        }
        canvas.drawPath(hull, woodMid)
        canvas.drawPath(hull, outline)
        canvas.drawLine(cx - 108f, cy - 10f, cx + 118f, cy - 16f, trimPaint)

        // Billowing bright white canvas sails
        val billow = sin(timeSec * 3.4f) * 8f
        val sailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFCF2.toInt() }
        val sailBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFD9C7A3.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
        }
        for ((idx, offset) in listOf(-46f, 16f, 70f).withIndex()) {
            val mx = cx + offset
            val mastTop = cy - (134f - idx * 14f)
            canvas.drawRect(mx - 3.5f, mastTop, mx + 3.5f, cy - 22f, woodDark)
            val sail = Path().apply {
                moveTo(mx + 2f, mastTop + 8f)
                quadTo(mx + 46f + billow, (mastTop + cy) * 0.5f - 10f, mx + 40f, cy - 32f)
                lineTo(mx + 2f, cy - 34f)
                close()
            }
            canvas.drawPath(sail, sailPaint)
            canvas.drawPath(sail, sailBorder)
        }
    }

    private fun drawSwayingPalmTree(canvas: Canvas, baseX: Float, baseY: Float, timeSec: Float) {
        val sway = sin(timeSec * 1.8f) * 7f
        val trunkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF8D5B34.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 9f
            strokeCap = Paint.Cap.ROUND
        }
        val topX = baseX + 16f + sway
        val topY = baseY - 112f
        val trunk = Path().apply {
            moveTo(baseX, baseY)
            quadTo(baseX + 14f, baseY - 58f, topX, topY)
        }
        canvas.drawPath(trunk, trunkPaint)

        val leafPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF388E3C.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND
        }
        for (a in listOf(-2.4, -1.6, -0.7, 0.2, 0.9)) {
            val angle = a + sway * 0.012
            val lx = topX + (cos(angle) * 44f).toFloat()
            val ly = topY + (sin(angle) * 26f).toFloat() + 12f
            canvas.drawLine(topX, topY, lx, ly, leafPaint)
        }
    }

    private fun drawGununganAccent(canvas: Canvas, cx: Float, groundY: Float) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF27AE60.toInt() }
        val trim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF2C96B.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        val path = Path().apply {
            moveTo(cx - 42f, groundY)
            quadTo(cx - 34f, groundY - 64f, cx, groundY - 116f)
            quadTo(cx + 34f, groundY - 64f, cx + 42f, groundY)
            close()
        }
        canvas.drawPath(path, fill)
        canvas.drawPath(path, trim)
    }

    private fun drawArticulatedCharacter(
        canvas: Canvas,
        x: Float,
        footY: Float,
        scale: Float,
        role: CharacterRole,
        action: CharacterAction,
        timeSec: Float,
        facingRight: Boolean,
        shirtColor: Int,
        clothColor: Int,
    ) {
        canvas.save()
        canvas.translate(x, footY)
        val dir = if (facingRight) 1f else -1f
        canvas.scale(scale * dir, scale)

        // Soft natural ground shadow
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x44000000 }
        canvas.drawOval(-24f, -5f, 24f, 6f, shadowPaint)

        val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1B2028.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
        }
        val limbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1B2028.toInt()
            strokeWidth = 6.2f
            strokeCap = Paint.Cap.ROUND
        }
        val shoePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF4E342E.toInt() }
        val handPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF2F5F9.toInt() }
        val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF5C442.toInt() }

        val walkPhase = timeSec * 6.5f
        val isWalking = action == CharacterAction.WALKING || action == CharacterAction.BATTLE
        val isKneeling = action == CharacterAction.KNEELING
        val isSpeaking = action == CharacterAction.SPEECH || action == CharacterAction.ROYAL_COURT

        val legSwing = if (isWalking) sin(walkPhase) * 18f else 0f
        val bobY = when {
            isWalking -> abs(sin(walkPhase)) * -4.5f
            isKneeling -> 22f
            else -> sin(timeSec * 2.5f) * -1.6f
        }

        // Flowing red/royal cape only for King/Warrior
        if (role == CharacterRole.KING_QUEEN || role == CharacterRole.WARRIOR) {
            val capeWave = sin(timeSec * 5f) * 6f
            val capePath = Path().apply {
                moveTo(-7f, -78f + bobY)
                quadTo(-26f, -48f + bobY, -24f + capeWave, -20f + bobY)
                lineTo(-6f, -32f + bobY)
                close()
            }
            canvas.drawPath(capePath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFAD1F24.toInt() })
        }

        // Stickman Legs + Shoes
        if (isKneeling) {
            canvas.drawLine(-4f, -34f + bobY, 10f, -14f, limbPaint)
            canvas.drawLine(10f, -14f, -10f, -2f, limbPaint)
            canvas.drawLine(-10f, -34f + bobY, -16f, -14f, limbPaint)
            canvas.drawOval(-15f, -5f, -3f, 2f, shoePaint)
        } else {
            val backFootX = -4f - legSwing
            val frontFootX = 4f + legSwing
            canvas.drawLine(-4f, -38f + bobY, backFootX, -3f, limbPaint)
            canvas.drawLine(4f, -38f + bobY, frontFootX, -3f, limbPaint)
            canvas.drawOval(backFootX - 6f, -6f, backFootX + 8f, 2f, shoePaint)
            canvas.drawOval(frontFootX - 6f, -6f, frontFootX + 8f, 2f, shoePaint)
        }

        // Back Stick Arm + Hand
        val backHandX = when {
            isWalking -> -4f - legSwing * 0.85f
            isKneeling -> 16f
            else -> -18f
        }
        val backHandY = if (isKneeling) -56f + bobY else -46f + bobY
        canvas.drawLine(-6f, -74f + bobY, backHandX, backHandY, limbPaint)
        canvas.drawCircle(backHandX, backHandY, 4.5f, handPaint)
        canvas.drawCircle(backHandX, backHandY, 4.5f, outlinePaint)

        // 3D-Shaded Vibrant Torso / Tunic
        val torso = RectF(-14f, -80f + bobY, 14f, -36f + bobY)
        val torsoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(-14f, -80f + bobY, 14f, -36f + bobY, shirtColor, clothColor, Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(torso, 10f, 10f, torsoPaint)
        canvas.drawRoundRect(torso, 10f, 10f, outlinePaint)
        // Belt / tunic accent
        canvas.drawRect(-13f, -50f + bobY, 13f, -45f + bobY, goldPaint)

        // 3D-Shaded Big Round Stickman Cartoon Head (matching viral 3D Stickman screenshots!)
        val headY = -102f + bobY
        val headR = 20f
        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(
                -6f, headY - 7f, headR * 1.45f,
                intArrayOf(0xFFFFFFFF.toInt(), 0xFFECF1F8.toInt(), 0xFFC5D0DF.toInt()),
                floatArrayOf(0f, 0.65f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(0f, headY, headR, headPaint)
        canvas.drawCircle(0f, headY, headR, outlinePaint)

        // Soft rosy cheeks
        canvas.drawOval(RectF(4f, headY + 3f, 12f, headY + 8f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x44FF7675 })

        // Expressive Cartoon Eyes + Eyebrows + Mouth
        val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF151922.toInt() }
        val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        // Two expressive oval cartoon eyes looking forward
        canvas.drawOval(RectF(0f, headY - 7f, 6.5f, headY + 1f), whitePaint)
        canvas.drawOval(RectF(8f, headY - 7f, 14.5f, headY + 1f), whitePaint)
        canvas.drawOval(RectF(0f, headY - 7f, 6.5f, headY + 1f), Paint(outlinePaint).apply { strokeWidth = 1.4f })
        canvas.drawOval(RectF(8f, headY - 7f, 14.5f, headY + 1f), Paint(outlinePaint).apply { strokeWidth = 1.4f })
        canvas.drawCircle(3.8f, headY - 3f, 2.0f, eyePaint)
        canvas.drawCircle(11.8f, headY - 3f, 2.0f, eyePaint)

        // Eyebrow mood
        val browPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1B2028.toInt()
            strokeWidth = 2.0f
            strokeCap = Paint.Cap.ROUND
        }
        if (action == CharacterAction.BATTLE) {
            canvas.drawLine(-1f, headY - 10f, 6f, headY - 8f, browPaint)
            canvas.drawLine(8f, headY - 8f, 15f, headY - 10f, browPaint)
        } else {
            canvas.drawLine(0f, headY - 10f, 6f, headY - 11f, browPaint)
            canvas.drawLine(8f, headY - 11f, 14f, headY - 10f, browPaint)
        }

        // Animated mouth (talking / smiling / worried)
        val talkOpen = abs(sin(timeSec * 8f)) * 4.2f
        when {
            isSpeaking -> {
                canvas.drawOval(RectF(3f, headY + 5f, 12f, headY + 7.5f + talkOpen), eyePaint)
            }
            isKneeling -> {
                canvas.drawArc(RectF(3f, headY + 6f, 12f, headY + 13f), 190f, 160f, false, browPaint)
            }
            else -> {
                // Cheerful smile
                canvas.drawArc(RectF(2f, headY + 2f, 12f, headY + 10f), 15f, 150f, false, browPaint)
            }
        }

        // Traditional / Cartoon Hats & Hair matching screenshots
        when (role) {
            CharacterRole.KING_QUEEN -> {
                val crown = Path().apply {
                    moveTo(-13f, headY - 16f)
                    lineTo(-9f, headY - 31f)
                    lineTo(0f, headY - 22f)
                    lineTo(9f, headY - 31f)
                    lineTo(13f, headY - 16f)
                    close()
                }
                canvas.drawPath(crown, goldPaint)
                canvas.drawPath(crown, outlinePaint)
            }
            CharacterRole.MALIN_SAILOR -> {
                // Red sailor bandana / cap
                val bandana = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD63031.toInt() }
                canvas.drawArc(RectF(-20f, headY - 21f, 20f, headY - 4f), 185f, 175f, true, bandana)
                canvas.drawArc(RectF(-20f, headY - 21f, 20f, headY - 4f), 185f, 175f, true, outlinePaint)
            }
            CharacterRole.WARRIOR -> {
                // Helmet / headband
                val helmet = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF636E72.toInt() }
                canvas.drawArc(RectF(-20f, headY - 22f, 20f, headY - 3f), 180f, 180f, true, helmet)
                canvas.drawArc(RectF(-20f, headY - 22f, 20f, headY - 3f), 180f, 180f, true, outlinePaint)
            }
            CharacterRole.MOTHER_ELDER -> {
                // Neat hair bun & bangs
                val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3E2723.toInt() }
                canvas.drawArc(RectF(-20f, headY - 21f, 18f, headY - 4f), 180f, 175f, true, hair)
                canvas.drawCircle(-19f, headY - 6f, 7.5f, hair)
            }
            CharacterRole.TRAVELER -> {
                // Explorer wide-brim hat like Screenshot #2!
                val hatColor = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF6D4C2F.toInt() }
                canvas.drawOval(RectF(-26f, headY - 18f, 26f, headY - 9f), hatColor)
                canvas.drawOval(RectF(-26f, headY - 18f, 26f, headY - 9f), outlinePaint)
                canvas.drawArc(RectF(-15f, headY - 29f, 15f, headY - 11f), 180f, 180f, true, hatColor)
                canvas.drawRect(-14f, headY - 18f, 14f, headY - 14f, goldPaint)
            }
        }

        // Front Stick Arm + Props
        when {
            action == CharacterAction.SAILING -> {
                val handX = 24f
                val handY = -64f + bobY
                canvas.drawLine(8f, -74f + bobY, handX, handY, limbPaint)
                canvas.drawCircle(handX, handY, 4.5f, handPaint)
                canvas.drawCircle(handX, handY, 4.5f, outlinePaint)
                // Wooden ship steering wheel!
                val wheelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF8D5524.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = 4f
                }
                canvas.drawCircle(handX + 6f, handY, 18f, wheelPaint)
                canvas.drawLine(handX + 6f, handY - 22f, handX + 6f, handY + 22f, wheelPaint)
                canvas.drawLine(handX - 16f, handY, handX + 28f, handY, wheelPaint)
            }
            action == CharacterAction.BATTLE -> {
                val thrust = sin(timeSec * 7f) * 8f
                val handX = 22f + thrust
                val handY = -68f + bobY
                canvas.drawLine(8f, -74f + bobY, handX, handY, limbPaint)
                canvas.drawCircle(handX, handY, 4.5f, handPaint)
                val spearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFBDC3C7.toInt()
                    strokeWidth = 3.8f
                }
                canvas.drawLine(handX - 10f, handY + 26f, handX + 18f, handY - 38f, spearPaint)
            }
            isSpeaking -> {
                val gestureY = -72f + sin(timeSec * 4.5f) * 9f + bobY
                canvas.drawLine(8f, -74f + bobY, 26f, gestureY, limbPaint)
                canvas.drawCircle(26f, gestureY, 4.5f, handPaint)
                canvas.drawCircle(26f, gestureY, 4.5f, outlinePaint)
            }
            isKneeling -> {
                canvas.drawLine(8f, -74f + bobY, 22f, -52f + bobY, limbPaint)
                canvas.drawCircle(22f, -52f + bobY, 4.5f, handPaint)
            }
            else -> {
                val handX = 6f + legSwing * 0.85f
                val handY = -44f + bobY
                canvas.drawLine(6f, -74f + bobY, handX, handY, limbPaint)
                canvas.drawCircle(handX, handY, 4.5f, handPaint)
                canvas.drawCircle(handX, handY, 4.5f, outlinePaint)
                if (role == CharacterRole.TRAVELER) {
                    val staffPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0xFF7D532B.toInt()
                        strokeWidth = 3.5f
                    }
                    canvas.drawLine(handX, -70f + bobY, handX + 5f, -2f, staffPaint)
                }
            }
        }

        canvas.restore()
    }

    private fun drawAtmosphericParticles(canvas: Canvas, frameW: Int, frameH: Int, timeSec: Float) {
        val dustPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (p in 0 until 10) {
            val px = ((p * 83f + timeSec * (12f + (p % 4) * 4f)) % frameW)
            val py = ((p * 53f - timeSec * (8f + (p % 3) * 4f) + frameH * 2) % (frameH * 0.80f))
            val alpha = (60 + (sin(timeSec * 2.5f + p) * 35f).roundToInt()).coerceIn(20, 110)
            dustPaint.color = Color.argb(alpha, 255, 250, 235)
            canvas.drawCircle(px, py, 1.5f + (p % 2) * 0.6f, dustPaint)
        }
    }

    private fun drawScaledScene(
        canvas: Canvas,
        frameW: Int,
        frameH: Int,
        bitmap: Bitmap,
        zoom: Float,
        panX: Float,
        alpha: Int,
    ) {
        val dstW = frameW * zoom
        val dstH = frameH * zoom
        val left = (frameW - dstW) / 2f + panX
        val top = (frameH - dstH) / 2f
        val dst = RectF(left, top, left + dstW, top + dstH)
        val src = Rect(0, 0, bitmap.width, bitmap.height)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            this.alpha = alpha
        }
        canvas.drawBitmap(bitmap, src, dst, paint)
    }

    private fun drawTemplateOverlay(
        canvas: Canvas,
        frameW: Int,
        frameH: Int,
        spec: Mp4RenderSpec,
        scene: HistoricalScene,
        timeMs: Long,
        totalDurationMs: Long,
        typeface: Typeface,
    ) {
        val w = frameW.toFloat()
        val h = frameH.toFloat()

        when (spec.template) {
            VideoTemplate.SINEMATIK -> Unit // Pure natural vibrant cartoon colors without dark/gold bars
            VideoTemplate.KLASIK -> {
                val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xAA8C6200.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = 5f
                }
                canvas.drawRect(8f, 8f, w - 8f, h - 8f, framePaint)
            }
            VideoTemplate.DOKUMENTER -> {
                val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x9916202A.toInt() }
                canvas.drawRoundRect(RectF(18f, 16f, 176f, 40f), 8f, 8f, badgeBg)
                val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 13f
                    this.typeface = Typeface.MONOSPACE
                }
                val sec = timeMs / 1000L
                val tot = totalDurationMs / 1000L
                canvas.drawText(String.format("ARSIP %02d:%02d / %02d:%02d", sec / 60, sec % 60, tot / 60, tot % 60), 26f, 33f, badgePaint)
            }
            VideoTemplate.WAYANG -> {
                val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xBBF2C96B.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = 3f
                }
                canvas.drawRect(10f, 10f, w - 10f, h - 10f, borderPaint)
            }
        }

        // Subtle scene chapter & title header
        val titleMaxChars = if (frameW < frameH) 26 else 44
        if (timeMs < 2600L) {
            val alpha = if (timeMs > 2000L) ((2600L - timeMs) / 600f * 255f).roundToInt() else 255
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(alpha.coerceIn(0, 255), 255, 232, 178)
                textSize = if (frameW < frameH) 16f else 19f
                this.typeface = typeface
                setShadowLayer(4f, 0f, 2f, Color.BLACK)
            }
            canvas.drawText(spec.title.take(titleMaxChars), 22f, 46f, titlePaint)
        } else if (scene.title.isNotBlank()) {
            val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x99FFE8B2.toInt()
                textSize = 12.5f
                this.typeface = typeface
                setShadowLayer(3f, 0f, 1f, Color.BLACK)
            }
            canvas.drawText(scene.title.take(titleMaxChars - 4), 22f, 42f, tagPaint)
        }
    }

    private fun drawSubtitle(
        canvas: Canvas,
        frameW: Int,
        frameH: Int,
        text: String,
        spec: Mp4RenderSpec,
        typeface: Typeface,
    ) {
        val displayText = if (spec.captionTextShape == CaptionTextShape.UPPERCASE) {
            text.uppercase(Locale.getDefault())
        } else {
            text
        }
        val parsedColor = runCatching { Color.parseColor(spec.captionColorHex) }.getOrDefault(0xFFFFF7E6.toInt())
        val shapedTypeface = applyTextShapeTypeface(typeface, spec.captionTextShape)

        val sizeMultiplier = if (frameW < frameH) 0.96f else 1.22f
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = parsedColor
            textSize = (spec.captionSizeSp * sizeMultiplier).coerceIn(9f, 42f)
            this.typeface = shapedTypeface
            if (spec.captionTextShape == CaptionTextShape.BOLD || spec.captionTextShape == CaptionTextShape.UPPERCASE) {
                isFakeBoldText = true
            }
            if (spec.captionTextShape == CaptionTextShape.ITALIC) {
                textSkewX = -0.22f
            }
        }

        val maxWidth = (frameW * 0.84f).toInt()
        val layout = StaticLayout.Builder.obtain(displayText, 0, displayText.length, textPaint, maxWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(2f, 1.08f)
            .build()

        val textHeight = layout.height.toFloat()
        var maxLineW = 0f
        for (i in 0 until layout.lineCount) {
            val lw = layout.getLineWidth(i)
            if (lw > maxLineW) maxLineW = lw
        }

        val isBoxless = spec.captionBoxStyle == CaptionBoxStyleOption.MINIMAL_SHADOW
        val padH = if (isBoxless) 10f else 20f
        val padV = if (isBoxless) 6f else 10f
        val boxW = (maxLineW + padH * 2f).coerceAtMost(frameW * 0.90f)
        val boxH = textHeight + padV * 2f

        val defaultYFrac = when (spec.captionPosition) {
            CaptionPositionOption.TOP -> 0.14f
            CaptionPositionOption.CENTER -> 0.50f
            CaptionPositionOption.BOTTOM -> 0.84f
        }
        val centerX = (spec.captionPosX ?: 0.5f).coerceIn(0.08f, 0.92f) * frameW
        val centerY = (spec.captionPosY ?: defaultYFrac).coerceIn(0.08f, 0.92f) * frameH

        val boxLeft = (centerX - boxW / 2f).coerceIn(10f, (frameW - boxW - 10f).coerceAtLeast(10f))
        val boxTop = (centerY - boxH / 2f).coerceIn(10f, (frameH - boxH - 10f).coerceAtLeast(10f))

        when (spec.captionBoxStyle) {
            CaptionBoxStyleOption.PILL_DARK -> {
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xC4120E0B.toInt() }
                canvas.drawRoundRect(RectF(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH), 14f, 14f, bgPaint)
            }
            CaptionBoxStyleOption.HIGHLIGHT_GOLD -> {
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC5C4200.toInt() }
                val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFE8B84E.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                }
                val rect = RectF(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH)
                canvas.drawRoundRect(rect, 14f, 14f, bgPaint)
                canvas.drawRoundRect(rect, 14f, 14f, strokePaint)
            }
            CaptionBoxStyleOption.MINIMAL_SHADOW -> Unit // Tanpa kotak latar
        }

        val boxCenterX = boxLeft + boxW / 2f
        canvas.save()
        canvas.translate(boxCenterX - maxWidth / 2f, boxTop + padV)

        if (isBoxless) {
            val r = Color.red(parsedColor) / 255f
            val g = Color.green(parsedColor) / 255f
            val b = Color.blue(parsedColor) / 255f
            val luminance = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val outlineColor = if (luminance < 0.28f) 0xE6F6ECE0.toInt() else 0xDF0D0906.toInt()

            textPaint.style = Paint.Style.STROKE
            textPaint.strokeWidth = 3.8f
            textPaint.strokeJoin = Paint.Join.ROUND
            textPaint.color = outlineColor
            textPaint.clearShadowLayer()
            layout.draw(canvas)

            textPaint.style = Paint.Style.FILL
            textPaint.color = parsedColor
            textPaint.setShadowLayer(6f, 0f, 2f, if (luminance < 0.28f) 0x66FFFFFF else 0xD9000000.toInt())
            layout.draw(canvas)
        } else {
            layout.draw(canvas)
        }

        canvas.restore()
    }

    private fun fillImageFromArgb(image: Image, argb: IntArray, width: Int, height: Int): Int {
        val planes = image.planes
        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        for (j in 0 until height) {
            val yRowOffset = j * yRowStride
            val uvRowOffsetU = (j / 2) * uRowStride
            val uvRowOffsetV = (j / 2) * vRowStride
            for (i in 0 until width) {
                val px = argb[j * width + i]
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF

                val yVal = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                yBuf.put(yRowOffset + i * yPixelStride, yVal.toByte())

                if ((j and 1) == 0 && (i and 1) == 0) {
                    val uVal = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val vVal = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val uvCol = i / 2
                    uBuf.put(uvRowOffsetU + uvCol * uPixelStride, uVal.toByte())
                    vBuf.put(uvRowOffsetV + uvCol * vPixelStride, vVal.toByte())
                }
            }
        }
        image.close()
        return width * height * 3 / 2
    }

    private fun fillBufferI420FromArgb(buffer: ByteBuffer, argb: IntArray, width: Int, height: Int): Int {
        buffer.clear()
        val frameSize = width * height
        val uOffset = frameSize
        val vOffset = frameSize + frameSize / 4
        val yuv = ByteArray(frameSize * 3 / 2)

        for (j in 0 until height) {
            for (i in 0 until width) {
                val px = argb[j * width + i]
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                yuv[j * width + i] = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255).toByte()
                if ((j and 1) == 0 && (i and 1) == 0) {
                    val uvIdx = (j / 2) * (width / 2) + (i / 2)
                    yuv[uOffset + uvIdx] = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                    yuv[vOffset + uvIdx] = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                }
            }
        }
        buffer.put(yuv)
        return yuv.size
    }

    private fun loadAndNormalizeWavTo44100Mono(wavFile: File, targetDurationMs: Long): ShortArray {
        val targetCount = ((targetDurationMs * AUDIO_SAMPLE_RATE) / 1000L).toInt()
            .coerceAtLeast(AUDIO_SAMPLE_RATE)
        val out = ShortArray(targetCount)

        if (!wavFile.exists() || wavFile.length() <= 44L) {
            return out
        }

        return runCatching {
            val bytes = wavFile.readBytes()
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

            val srcFrameCount = dataSize / (2 * channels)
            if (srcFrameCount <= 0) return@runCatching out

            val srcMono = ShortArray(srcFrameCount)
            for (i in 0 until srcFrameCount) {
                val byteIdx = dataOffset + i * 2 * channels
                if (byteIdx + 1 < bytes.size) {
                    srcMono[i] = bb.getShort(byteIdx)
                }
            }

            val ratio = srcRate.toDouble() / AUDIO_SAMPLE_RATE.toDouble()
            val copyCount = ((srcFrameCount.toDouble() / ratio).toInt()).coerceAtMost(targetCount)
            for (i in 0 until copyCount) {
                val srcPos = i * ratio
                val idx0 = srcPos.toInt().coerceIn(0, srcFrameCount - 1)
                val idx1 = (idx0 + 1).coerceIn(0, srcFrameCount - 1)
                val frac = srcPos - idx0
                val sample = srcMono[idx0] * (1.0 - frac) + srcMono[idx1] * frac
                out[i] = sample.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            out
        }.getOrDefault(out)
    }

    private fun encodePcmToAac(samples: ShortArray): Pair<MediaFormat, List<EncodedPacket>> {
        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            AUDIO_SAMPLE_RATE,
            1
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder.start()

        val packets = mutableListOf<EncodedPacket>()
        var outputFormat = format
        val bufferInfo = MediaCodec.BufferInfo()
        var sampleCursor = 0
        var inputDone = false
        var outputDone = false

        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = encoder.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = encoder.getInputBuffer(inIdx)!!
                        buf.clear()
                        if (sampleCursor >= samples.size) {
                            val ptsUs = (sampleCursor.toLong() * 1_000_000L) / AUDIO_SAMPLE_RATE
                            encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val maxShorts = (buf.remaining() / 2).coerceAtMost(1024)
                            val count = (samples.size - sampleCursor).coerceAtMost(maxShorts)
                            val ptsUs = (sampleCursor.toLong() * 1_000_000L) / AUDIO_SAMPLE_RATE
                            val byteOrderBuf = buf.order(ByteOrder.LITTLE_ENDIAN)
                            for (i in 0 until count) {
                                byteOrderBuf.putShort(samples[sampleCursor + i])
                            }
                            sampleCursor += count
                            encoder.queueInputBuffer(inIdx, 0, count * 2, ptsUs, 0)
                        }
                    }
                }

                val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        outputFormat = encoder.outputFormat
                    }
                    outIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0 &&
                            (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                        ) {
                            val bytes = ByteArray(bufferInfo.size)
                            outBuf.position(bufferInfo.offset)
                            outBuf.get(bytes)
                            packets.add(
                                EncodedPacket(
                                    data = bytes,
                                    ptsUs = bufferInfo.presentationTimeUs,
                                    flags = bufferInfo.flags,
                                )
                            )
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
        }

        return outputFormat to packets
    }
}
