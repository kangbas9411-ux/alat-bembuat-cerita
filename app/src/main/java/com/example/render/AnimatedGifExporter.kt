package com.example.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import com.example.api.video.SceneVisualAsset
import com.example.model.StoryMood
import com.example.model.VideoAspectRatio
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Applies story-emotion-driven color grading, animated camera motion, and atmospheric particles
 * so uploaded static photos come alive as mood-matched GIF animations ("versi GIF menyesuaikan cerita").
 */
object MoodMotionEffects {

    fun drawMoodAdaptedImageFrame(
        canvas: Canvas,
        sourceBitmap: Bitmap,
        targetW: Int,
        targetH: Int,
        mood: StoryMood,
        progress: Float,
        timeSec: Float,
        sceneSeed: Int = 0,
    ) {
        val w = targetW.toFloat()
        val h = targetH.toFloat()

        // Motion curves tuned to the story's emotional tone
        val (zoom, panX, panY, tiltDeg) = when (mood) {
            StoryMood.SAD -> {
                // Slow heavy pull-out / downward drift
                val z = 1.08f - 0.05f * progress
                val px = sin(timeSec * 0.8f) * 6f
                val py = (progress - 0.5f) * 18f
                Quad(z, px, py, 0f)
            }
            StoryMood.HAPPY -> {
                // Upbeat cheerful bounce + gentle zoom-in
                val z = 1.03f + 0.07f * progress + abs(sin(timeSec * 3.1f)) * 0.014f
                val px = sin(timeSec * 1.8f + sceneSeed) * 14f
                val py = -abs(sin(timeSec * 3.1f)) * 7f
                Quad(z, px, py, sin(timeSec * 1.6f) * 0.9f)
            }
            StoryMood.EPIC -> {
                // Grand heroic push-in
                val z = 1.02f + 0.14f * progress
                val px = (if (sceneSeed % 2 == 0) 1f else -1f) * (progress - 0.5f) * 20f
                val py = (0.5f - progress) * 10f
                Quad(z, px, py, 0f)
            }
            StoryMood.TENSE -> {
                // Dramatic micro camera shake + urgent zoom
                val z = 1.06f + 0.08f * progress
                val px = sin(timeSec * 15f) * 6.5f + cos(timeSec * 9f) * 3f
                val py = cos(timeSec * 13f) * 4.5f
                Quad(z, px, py, sin(timeSec * 11f) * 1.2f)
            }
            StoryMood.CALM -> {
                // Gentle floating pan
                val z = 1.04f + 0.04f * sin(progress * Math.PI.toFloat())
                val px = (progress - 0.5f) * 24f
                val py = sin(timeSec * 1.2f) * 5f
                Quad(z, px, py, 0f)
            }
        }

        val srcRatio = sourceBitmap.width.toFloat() / sourceBitmap.height.coerceAtLeast(1)
        val dstRatio = w / h.coerceAtLeast(1f)
        val baseDrawW: Float
        val baseDrawH: Float
        if (srcRatio > dstRatio) {
            baseDrawH = h
            baseDrawW = h * srcRatio
        } else {
            baseDrawW = w
            baseDrawH = w / srcRatio
        }

        val drawW = baseDrawW * zoom
        val drawH = baseDrawH * zoom
        val left = (w - drawW) / 2f + panX
        val top = (h - drawH) / 2f + panY

        canvas.drawColor(Color.BLACK)
        canvas.save()
        if (tiltDeg != 0f) {
            canvas.rotate(tiltDeg, w / 2f, h / 2f)
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(
            sourceBitmap,
            android.graphics.Rect(0, 0, sourceBitmap.width, sourceBitmap.height),
            android.graphics.RectF(left, top, left + drawW, top + drawH),
            paint,
        )
        canvas.restore()

        // Mood color grading & animated atmospheric overlays (GIF/MP4 unified)
        drawMoodAtmosphere(canvas, w, h, mood, timeSec)
    }

    fun drawMoodAtmosphere(
        canvas: Canvas,
        w: Float,
        h: Float,
        mood: StoryMood,
        timeSec: Float,
    ) {
        when (mood) {
            StoryMood.SAD -> {
                // Cool melancholic blue-slate tint + falling animated rain streaks
                canvas.drawColor(Color.argb(46, 26, 48, 86))
                val rainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(135, 200, 226, 255)
                    strokeWidth = 2.0f
                    strokeCap = Paint.Cap.ROUND
                }
                for (r in 0 until 26) {
                    val rx = ((r * 47f + timeSec * 55f) % (w + 40f)) - 20f
                    val ry = ((r * 37f + timeSec * (260f + (r % 4) * 35f)) % (h + 40f)) - 20f
                    canvas.drawLine(rx, ry, rx - 7f, ry + 18f, rainPaint)
                }
                drawSoftVignette(canvas, w, h, Color.argb(95, 10, 18, 34))
            }

            StoryMood.HAPPY -> {
                // Warm cheerful golden sunlit wash + joyful floating golden sparkles & petals
                val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, w, h,
                        intArrayOf(Color.argb(38, 255, 224, 130), Color.argb(18, 255, 183, 77)),
                        null,
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, w, h, glow)
                val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG)
                for (p in 0 until 14) {
                    val px = ((p * 67f + sin(timeSec * 1.4f + p) * 28f + w * 2f) % w)
                    val py = h - ((p * 49f + timeSec * (34f + (p % 3) * 14f)) % (h + 24f))
                    val radius = 2.5f + (p % 3) * 1.4f
                    val alpha = (115 + (sin(timeSec * 4.5f + p) * 80f).roundToInt()).coerceIn(40, 220)
                    sparklePaint.color = if (p % 2 == 0) {
                        Color.argb(alpha, 255, 243, 176)
                    } else {
                        Color.argb(alpha, 255, 196, 120)
                    }
                    canvas.drawCircle(px, py, radius, sparklePaint)
                }
            }

            StoryMood.EPIC -> {
                // Heroic amber-gold sunbeams & rising glowing embers
                val emberPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, w * 0.7f, h * 0.7f,
                        intArrayOf(Color.argb(50, 255, 214, 112), Color.TRANSPARENT),
                        null,
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, w, h, beamPaint)
                for (e in 0 until 14) {
                    val ex = ((e * 73f + sin(timeSec * 2.2f + e) * 24f + w * 2f) % w)
                    val ey = h - ((e * 41f + timeSec * (48f + (e % 4) * 16f)) % (h + 20f))
                    val alpha = (120 + (cos(timeSec * 5f + e) * 70f).roundToInt()).coerceIn(45, 210)
                    emberPaint.color = Color.argb(alpha, 255, 198, 92)
                    canvas.drawCircle(ex, ey, 2.2f + (e % 3) * 0.9f, emberPaint)
                }
            }

            StoryMood.TENSE -> {
                // Dramatic contrast storm wash + speed/wind streaks + occasional subtle flash
                val flashWave = sin(timeSec * 4.7f) * sin(timeSec * 11.3f)
                val flashAlpha = if (flashWave > 0.84f) ((flashWave - 0.84f) * 320f).roundToInt().coerceIn(0, 72) else 0
                if (flashAlpha > 0) {
                    canvas.drawColor(Color.argb(flashAlpha, 235, 245, 255))
                } else {
                    canvas.drawColor(Color.argb(34, 62, 22, 22))
                }
                val windPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(90, 255, 235, 220)
                    strokeWidth = 1.8f
                    strokeCap = Paint.Cap.ROUND
                }
                for (s in 0 until 10) {
                    val sx = ((s * 97f + timeSec * 360f) % (w + 120f)) - 60f
                    val sy = (s * 43f + 24f) % h
                    canvas.drawLine(sx, sy, sx + 48f, sy - 4f, windPaint)
                }
                drawSoftVignette(canvas, w, h, Color.argb(90, 24, 10, 10))
            }

            StoryMood.CALM -> {
                // Warm gentle breeze & softly drifting fireflies
                val calmTint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(18, 255, 245, 224)
                }
                canvas.drawRect(0f, 0f, w, h, calmTint)
                val firefly = Paint(Paint.ANTI_ALIAS_FLAG)
                for (f in 0 until 8) {
                    val fx = ((f * 99f + timeSec * (14f + (f % 3) * 5f)) % w)
                    val fy = ((f * 61f + sin(timeSec * 1.5f + f) * 18f + h) % h)
                    val alpha = (70 + (sin(timeSec * 2.8f + f) * 55f).roundToInt()).coerceIn(25, 145)
                    firefly.color = Color.argb(alpha, 255, 248, 200)
                    canvas.drawCircle(fx, fy, 2.1f, firefly)
                }
            }
        }
    }

    private fun drawSoftVignette(canvas: Canvas, w: Float, h: Float, edgeColor: Int) {
        val topBottom = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(edgeColor, Color.TRANSPARENT, Color.TRANSPARENT, edgeColor),
                floatArrayOf(0f, 0.22f, 0.78f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w, h, topBottom)
    }

    private data class Quad(val zoom: Float, val panX: Float, val panY: Float, val tiltDeg: Float)
}

/**
 * Encodes a list of scene assets into an animated looping GIF89a file ("versi GIF menyesuaikan cerita")
 * with story mood overlays & smooth frame transitions.
 */
object AnimatedGifExporter {

    fun exportAnimatedMoodGif(
        assets: List<SceneVisualAsset>,
        aspectRatio: VideoAspectRatio,
        outputGifFile: File,
        framesPerScene: Int = 6,
        delayCs: Int = 12,
    ): File {
        require(assets.isNotEmpty()) { "Daftar gambar untuk GIF tidak boleh kosong." }
        outputGifFile.parentFile?.mkdirs()
        if (outputGifFile.exists()) outputGifFile.delete()

        val (gifW, gifH) = when (aspectRatio) {
            VideoAspectRatio.PORTRAIT_9_16 -> 270 to 480
            VideoAspectRatio.FACEBOOK_4_5 -> 320 to 400
            VideoAspectRatio.SQUARE_1_1 -> 360 to 360
            VideoAspectRatio.LANDSCAPE_16_9 -> 384 to 216
        }
        val safePerScene = framesPerScene.coerceIn(3, 10)
        val totalFrames = (assets.size * safePerScene).coerceIn(4, 48)
        val perSceneCount = (totalFrames / assets.size).coerceAtLeast(2)

        val frameBitmap = Bitmap.createBitmap(gifW, gifH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(frameBitmap)
        val pixels = IntArray(gifW * gifH)
        val indices = ByteArray(gifW * gifH)

        FileOutputStream(outputGifFile).buffered().use { out ->
            writeGifHeaderAndGlobalPalette(out, gifW, gifH)
            writeNetscapeLoopExtension(out)

            var globalIdx = 0
            assets.forEachIndexed { sIdx, asset ->
                val mood = asset.scene.sceneMood
                for (f in 0 until perSceneCount) {
                    val progress = f.toFloat() / (perSceneCount - 1).coerceAtLeast(1).toFloat()
                    val timeSec = globalIdx * (delayCs / 100f)

                    val framesList = asset.motionFrames
                    if (!framesList.isNullOrEmpty()) {
                        val src = framesList[(progress * framesList.size).toInt().coerceIn(0, framesList.lastIndex)]
                        MoodMotionEffects.drawMoodAdaptedImageFrame(
                            canvas = canvas,
                            sourceBitmap = src,
                            targetW = gifW,
                            targetH = gifH,
                            mood = mood,
                            progress = progress,
                            timeSec = timeSec,
                            sceneSeed = sIdx,
                        )
                    } else {
                        MoodMotionEffects.drawMoodAdaptedImageFrame(
                            canvas = canvas,
                            sourceBitmap = asset.bitmap,
                            targetW = gifW,
                            targetH = gifH,
                            mood = mood,
                            progress = progress,
                            timeSec = timeSec,
                            sceneSeed = sIdx,
                        )
                    }

                    frameBitmap.getPixels(pixels, 0, gifW, 0, 0, gifW, gifH)
                    quantizeRgb332WithOrderedDither(pixels, gifW, gifH, indices)

                    writeGraphicControlExtension(out, delayCs)
                    writeImageDescriptorAndLzwData(out, gifW, gifH, indices)
                    globalIdx++
                }
            }
            out.write(0x3B) // GIF Trailer
        }

        if (!frameBitmap.isRecycled) frameBitmap.recycle()
        return outputGifFile
    }

    private fun writeGifHeaderAndGlobalPalette(out: OutputStream, w: Int, h: Int) {
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        writeShortLe(out, w)
        writeShortLe(out, h)
        // Global Color Table Flag=1, Color Res=7 (8 bits), Sort=0, Size=7 (2^(7+1)=256 entries)
        out.write(0xF7)
        out.write(0x00) // Background Color Index
        out.write(0x00) // Pixel Aspect Ratio

        // Standard 256-entry 3-3-2 RGB Global Color Table
        for (i in 0 until 256) {
            val r3 = (i shr 5) and 0x07
            val g3 = (i shr 2) and 0x07
            val b2 = i and 0x03
            val r = (r3 * 255) / 7
            val g = (g3 * 255) / 7
            val b = (b2 * 255) / 3
            out.write(r)
            out.write(g)
            out.write(b)
        }
    }

    private fun writeNetscapeLoopExtension(out: OutputStream) {
        out.write(0x21)
        out.write(0xFF)
        out.write(11)
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(3)
        out.write(1)
        writeShortLe(out, 0) // 0 = loop forever
        out.write(0)
    }

    private fun writeGraphicControlExtension(out: OutputStream, delayCs: Int) {
        out.write(0x21)
        out.write(0xF9)
        out.write(4)
        out.write(0x04) // Disposal method = do not dispose (overwrite full frame cleanly)
        writeShortLe(out, delayCs.coerceIn(4, 100))
        out.write(0x00)
        out.write(0x00)
    }

    private fun writeImageDescriptorAndLzwData(
        out: OutputStream,
        w: Int,
        h: Int,
        indices: ByteArray,
    ) {
        out.write(0x2C)
        writeShortLe(out, 0)
        writeShortLe(out, 0)
        writeShortLe(out, w)
        writeShortLe(out, h)
        out.write(0x00) // No local color table

        val minCodeSize = 8
        out.write(minCodeSize)
        val compressed = lzwEncode(indices, minCodeSize)
        var offset = 0
        while (offset < compressed.size) {
            val chunkLen = (compressed.size - offset).coerceAtMost(255)
            out.write(chunkLen)
            out.write(compressed, offset, chunkLen)
            offset += chunkLen
        }
        out.write(0x00) // Block terminator
    }

    private fun quantizeRgb332WithOrderedDither(
        pixels: IntArray,
        w: Int,
        h: Int,
        outIndices: ByteArray,
    ) {
        // 2x2 Bayer matrix keeps photos vibrant & smooth under 256 colors
        val bayer = intArrayOf(-12, 8, 4, -8)
        for (y in 0 until h) {
            val rowOff = y * w
            val by = (y and 1) shl 1
            for (x in 0 until w) {
                val c = pixels[rowOff + x]
                val d = bayer[by or (x and 1)]
                val r = (Color.red(c) + d).coerceIn(0, 255)
                val g = (Color.green(c) + d).coerceIn(0, 255)
                val b = (Color.blue(c) + d * 2).coerceIn(0, 255)
                val r3 = (r * 7 + 127) / 255
                val g3 = (g * 7 + 127) / 255
                val b2 = (b * 3 + 127) / 255
                outIndices[rowOff + x] = ((r3 shl 5) or (g3 shl 2) or b2).toByte()
            }
        }
    }

    private fun lzwEncode(indices: ByteArray, minCodeSize: Int): ByteArray {
        val clearCode = 1 shl minCodeSize
        val eofCode = clearCode + 1
        val maxTableSize = 4096

        val out = ByteArrayOutputStream()
        var bitBuf = 0
        var bitCount = 0

        fun emitCode(code: Int, bits: Int) {
            bitBuf = bitBuf or (code shl bitCount)
            bitCount += bits
            while (bitCount >= 8) {
                out.write(bitBuf and 0xFF)
                bitBuf = bitBuf ushr 8
                bitCount -= 8
            }
        }

        // Flat prefix-suffix open-addressed / linked dictionary avoids String/Box allocations
        val hashSize = 8191
        val hashKey = IntArray(hashSize) { -1 }
        val hashCode = IntArray(hashSize) { -1 }

        var codeSize = minCodeSize + 1
        var nextCode = eofCode + 1

        fun resetDict() {
            hashKey.fill(-1)
            hashCode.fill(-1)
            codeSize = minCodeSize + 1
            nextCode = eofCode + 1
        }

        resetDict()
        emitCode(clearCode, codeSize)

        if (indices.isEmpty()) {
            emitCode(eofCode, codeSize)
            if (bitCount > 0) out.write(bitBuf and 0xFF)
            return out.toByteArray()
        }

        var prefix = indices[0].toInt() and 0xFF
        for (i in 1 until indices.size) {
            val ch = indices[i].toInt() and 0xFF
            val key = (prefix shl 8) or ch
            var slot = ((key * 2654435761L).toInt() and 0x7FFFFFFF) % hashSize
            var found = -1
            while (hashKey[slot] != -1) {
                if (hashKey[slot] == key) {
                    found = hashCode[slot]
                    break
                }
                slot = (slot + 1) % hashSize
            }

            if (found != -1) {
                prefix = found
            } else {
                emitCode(prefix, codeSize)
                if (nextCode < maxTableSize) {
                    hashKey[slot] = key
                    hashCode[slot] = nextCode
                    nextCode++
                    if (nextCode > (1 shl codeSize) && codeSize < 12) {
                        codeSize++
                    }
                } else {
                    emitCode(clearCode, codeSize)
                    resetDict()
                }
                prefix = ch
            }
        }

        emitCode(prefix, codeSize)
        emitCode(eofCode, codeSize)
        if (bitCount > 0) {
            out.write(bitBuf and 0xFF)
        }
        return out.toByteArray()
    }

    private fun writeShortLe(out: OutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }
}
