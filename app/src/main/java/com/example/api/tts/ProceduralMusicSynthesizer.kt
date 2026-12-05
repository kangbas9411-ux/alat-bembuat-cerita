package com.example.api.tts

import com.example.model.NarrationMusicMood
import com.example.model.StoryMood
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

data class MoodAudioSegment(
    val startMs: Long,
    val endMs: Long,
    val mood: StoryMood,
)

object ProceduralMusicSynthesizer {

    const val SAMPLE_RATE = 44100

    fun resolveSegmentsForScenes(
        musicMood: NarrationMusicMood,
        sceneDurationsMs: List<Long>,
        sceneMoods: List<StoryMood>,
    ): List<MoodAudioSegment> {
        if (musicMood == NarrationMusicMood.NONE || sceneDurationsMs.isEmpty()) return emptyList()
        var cursor = 0L
        return sceneDurationsMs.mapIndexed { idx, dur ->
            val safeDur = dur.coerceAtLeast(1000L)
            val resolvedMood = musicMood.fixedMood ?: sceneMoods.getOrElse(idx) { StoryMood.CALM }
            val seg = MoodAudioSegment(startMs = cursor, endMs = cursor + safeDur, mood = resolvedMood)
            cursor += safeDur
            seg
        }
    }

    fun synthesizeMusicTrackPcm(
        totalDurationMs: Long,
        segments: List<MoodAudioSegment>,
    ): FloatArray {
        val totalSamples = ((totalDurationMs * SAMPLE_RATE) / 1000L).toInt().coerceAtLeast(SAMPLE_RATE)
        val out = FloatArray(totalSamples)
        if (segments.isEmpty()) return out

        val fadeCrossSamples = (SAMPLE_RATE * 0.35).toInt().coerceAtLeast(256)

        for (segIdx in segments.indices) {
            val seg = segments[segIdx]
            val startSample = ((seg.startMs * SAMPLE_RATE) / 1000L).toInt().coerceIn(0, totalSamples)
            val endSample = ((seg.endMs * SAMPLE_RATE) / 1000L).toInt().coerceIn(startSample, totalSamples)
            if (endSample <= startSample) continue

            val segLen = endSample - startSample
            val extendEnd = (endSample + fadeCrossSamples).coerceAtMost(totalSamples)

            for (s in startSample until extendEnd) {
                val localIdx = s - startSample
                val tSec = s.toDouble() / SAMPLE_RATE.toDouble()
                val rawSample = renderMoodWaveAtTime(seg.mood, tSec)

                var env = 1.0f
                if (segIdx > 0 && localIdx < fadeCrossSamples) {
                    env *= localIdx.toFloat() / fadeCrossSamples.toFloat()
                } else if (segIdx == 0 && localIdx < fadeCrossSamples / 2) {
                    env *= localIdx.toFloat() / (fadeCrossSamples / 2f)
                }
                if (s >= endSample) {
                    val tailIdx = s - endSample
                    env *= (1f - (tailIdx.toFloat() / fadeCrossSamples.toFloat())).coerceIn(0f, 1f)
                } else if (segIdx == segments.lastIndex && (endSample - s) < fadeCrossSamples) {
                    env *= ((endSample - s).toFloat() / fadeCrossSamples.toFloat()).coerceIn(0f, 1f)
                }
                out[s] += rawSample * env
            }
        }
        return out
    }

    /**
     * Mixes voice narration PCM16 mono with background music using soft envelope ducking
     * so voice narration always stays clear and warm above the soundtrack.
     */
    fun mixNarrationWithMusic(
        narrationPcm: ShortArray,
        musicMood: NarrationMusicMood,
        musicVolume: Float,
        segments: List<MoodAudioSegment>,
    ): ShortArray {
        if (musicMood == NarrationMusicMood.NONE || segments.isEmpty()) {
            return narrationPcm
        }
        val totalDurationMs = ((narrationPcm.size.toLong() * 1000L) / SAMPLE_RATE.toLong()).coerceAtLeast(1000L)
        val musicFloat = synthesizeMusicTrackPcm(totalDurationMs, segments)
        val clampedVol = musicVolume.coerceIn(0.05f, 0.70f)
        val out = ShortArray(narrationPcm.size)

        var voiceEnv = 0f
        val attackCoeff = 0.008f
        val releaseCoeff = 0.00025f

        for (i in narrationPcm.indices) {
            val v = narrationPcm[i].toFloat() / 32768f
            val absV = abs(v)
            voiceEnv = if (absV > voiceEnv) {
                voiceEnv + (absV - voiceEnv) * attackCoeff
            } else {
                voiceEnv + (absV - voiceEnv) * releaseCoeff
            }

            // Duck music smoothly when narrator is actively speaking
            val duckFactor = (1.0f - (voiceEnv * 4.5f).coerceIn(0f, 0.56f))
            val m = if (i < musicFloat.size) musicFloat[i] * clampedVol * duckFactor else 0f

            // Soft tanh limiter prevents digital clipping
            val mixed = tanh((v * 1.04f + m).toDouble()).toFloat()
            out[i] = (mixed * 32760f)
                .roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return out
    }

    fun writeSamplePreviewWav(
        mood: NarrationMusicMood,
        volume: Float,
        outputWavFile: File,
        durationMs: Long = 4500L,
    ) {
        val resolvedMood = mood.fixedMood ?: StoryMood.EPIC
        val segs = listOf(MoodAudioSegment(0L, durationMs, resolvedMood))
        val music = synthesizeMusicTrackPcm(durationMs, segs)
        val gain = (volume * 1.45f).coerceIn(0.18f, 0.85f)
        val pcmBytes = ByteArray(music.size * 2)
        val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (s in music) {
            val v = tanh((s * gain).toDouble()) * 32760.0
            bb.putShort(v.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
        }
        ModularNarrationTtsAdapter.writePcm16Wav(outputWavFile, pcmBytes, SAMPLE_RATE, 1)
    }

    private fun renderMoodWaveAtTime(mood: StoryMood, tSec: Double): Float = when (mood) {
        StoryMood.SAD -> renderSadPianoStrings(tSec)
        StoryMood.HAPPY -> renderHappyAcousticMarimba(tSec)
        StoryMood.EPIC -> renderEpicNusantaraOrchestra(tSec)
        StoryMood.TENSE -> renderTenseDramaPulse(tSec)
        StoryMood.CALM -> renderCalmSerulingAmbient(tSec)
    }

    private fun renderSadPianoStrings(tSec: Double): Float {
        // Am -> F -> Dm -> E7 in 64 BPM slow reflective tempo
        val barDur = 3.6
        val barIdx = ((tSec / barDur).toInt()) % 4
        val barPos = tSec % barDur
        val chords = arrayOf(
            doubleArrayOf(220.00, 261.63, 329.63, 440.00), // Am
            doubleArrayOf(174.61, 220.00, 261.63, 349.23), // F
            doubleArrayOf(146.83, 220.00, 293.66, 349.23), // Dm
            doubleArrayOf(164.81, 207.65, 246.94, 329.63), // E
        )
        val ch = chords[barIdx]
        // Warm low string pad
        val padEnv = sin(PI * (barPos / barDur)).coerceAtLeast(0.0)
        val pad = (sin(2.0 * PI * ch[0] * 0.5 * tSec) * 0.45 +
            sin(2.0 * PI * ch[1] * tSec) * 0.30 +
            sin(2.0 * PI * ch[2] * tSec) * 0.25) * padEnv * 0.32

        // Expressive arpeggiated soft piano notes (6 notes per bar)
        val noteSlot = barDur / 6.0
        val noteIdx = (barPos / noteSlot).toInt().coerceIn(0, 5)
        val noteLocal = barPos - noteIdx * noteSlot
        val noteFreq = ch[noteIdx % ch.size] * if (noteIdx >= 4) 1.5 else 1.0
        val attack = (noteLocal / 0.025).coerceIn(0.0, 1.0)
        val decay = exp(-noteLocal * 2.4)
        val piano = (sin(2.0 * PI * noteFreq * tSec) + 0.32 * sin(4.0 * PI * noteFreq * tSec)) *
            attack * decay * 0.38

        return (pad + piano).toFloat()
    }

    private fun renderHappyAcousticMarimba(tSec: Double): Float {
        // C -> G -> Am -> F at bright 116 BPM
        val beatDur = 0.517
        val chordBarDur = beatDur * 4.0
        val barIdx = ((tSec / chordBarDur).toInt()) % 4
        val barPos = tSec % chordBarDur
        val chords = arrayOf(
            doubleArrayOf(261.63, 329.63, 392.00, 523.25), // C
            doubleArrayOf(196.00, 246.94, 293.66, 392.00), // G
            doubleArrayOf(220.00, 261.63, 329.63, 440.00), // Am
            doubleArrayOf(174.61, 220.00, 261.63, 349.23), // F
        )
        val ch = chords[barIdx]

        // Warm acoustic bass bounce on beats 1 & 3
        val halfBarPos = barPos % (beatDur * 2.0)
        val bassDecay = exp(-halfBarPos * 4.5)
        val bass = sin(2.0 * PI * (ch[0] * 0.5) * tSec) * bassDecay * 0.28

        // Cheerful marimba / xylophone eighth-note pluck melody
        val stepDur = beatDur / 2.0
        val stepIdx = (barPos / stepDur).toInt().coerceIn(0, 7)
        val stepLocal = barPos - stepIdx * stepDur
        val melodyPattern = intArrayOf(0, 1, 2, 3, 2, 3, 1, 2)
        val f = ch[melodyPattern[stepIdx]] * if (stepIdx % 4 == 3) 1.5 else 1.0
        val pluckEnv = (stepLocal / 0.012).coerceIn(0.0, 1.0) * exp(-stepLocal * 7.5)
        val marimba = (sin(2.0 * PI * f * tSec) * 0.78 + sin(2.0 * PI * f * 2.0 * tSec) * 0.22) * pluckEnv * 0.42

        // Soft cheerful background warmth
        val warmChord = (sin(2.0 * PI * ch[1] * tSec) + sin(2.0 * PI * ch[2] * tSec)) * 0.10
        return (bass + marimba + warmChord).toFloat()
    }

    private fun renderEpicNusantaraOrchestra(tSec: Double): Float {
        // Noble Dm -> Bb -> C -> Dm at 92 BPM
        val beatDur = 0.652
        val barDur = beatDur * 4.0
        val barIdx = ((tSec / barDur).toInt()) % 4
        val barPos = tSec % barDur
        val roots = doubleArrayOf(146.83, 116.54, 130.81, 146.83) // D3, Bb2, C3, D3
        val fifths = doubleArrayOf(220.00, 174.61, 196.00, 220.00)
        val melodies = arrayOf(
            doubleArrayOf(293.66, 349.23, 440.00, 587.33),
            doubleArrayOf(233.08, 293.66, 349.23, 466.16),
            doubleArrayOf(261.63, 329.63, 392.00, 523.25),
            doubleArrayOf(293.66, 440.00, 523.25, 587.33),
        )
        val root = roots[barIdx]
        val fifth = fifths[barIdx]
        val mel = melodies[barIdx]

        // Deep orchestral brass/string fifth chord
        val pad = (sin(2.0 * PI * root * 0.5 * tSec) * 0.40 +
            sin(2.0 * PI * root * tSec) * 0.28 +
            sin(2.0 * PI * fifth * tSec) * 0.22) * 0.40

        // Taiko / kendang low drum pulse on every beat
        val beatLocal = barPos % beatDur
        val drumPitch = 92.0 * exp(-beatLocal * 18.0) + 46.0
        val drum = sin(2.0 * PI * drumPitch * beatLocal) * exp(-beatLocal * 10.0) * 0.34

        // Heroic horn melody per beat
        val beatIdx = (barPos / beatDur).toInt().coerceIn(0, 3)
        val hornEnv = (beatLocal / 0.06).coerceIn(0.0, 1.0) * exp(-beatLocal * 1.8)
        val mf = mel[beatIdx]
        val horn = (sin(2.0 * PI * mf * tSec) * 0.65 + sin(2.0 * PI * mf * 2.0 * tSec) * 0.25) * hornEnv * 0.30

        return (pad + drum + horn).toFloat()
    }

    private fun renderTenseDramaPulse(tSec: Double): Float {
        // Urgent Cm -> Ab -> Fm -> G ostinato at 128 BPM
        val beatDur = 0.468
        val barDur = beatDur * 4.0
        val barIdx = ((tSec / barDur).toInt()) % 4
        val barPos = tSec % barDur
        val roots = doubleArrayOf(130.81, 103.83, 87.31, 98.00) // C3, Ab2, F2, G2
        val thirds = doubleArrayOf(155.56, 123.47, 103.83, 123.47)
        val r = roots[barIdx]
        val tr = thirds[barIdx]

        // Urgent sixteenth-style eighth ostinato bass
        val stepDur = beatDur / 2.0
        val stepLocal = barPos % stepDur
        val stepIdx = (barPos / stepDur).toInt()
        val noteF = if (stepIdx % 2 == 0) r else tr
        val pulseEnv = (stepLocal / 0.008).coerceIn(0.0, 1.0) * exp(-stepLocal * 9.0)
        val ostinato = (sin(2.0 * PI * noteF * tSec) + 0.4 * sin(2.0 * PI * noteF * 2.0 * tSec)) * pulseEnv * 0.38

        // Low suspenseful drone
        val drone = sin(2.0 * PI * r * 0.5 * tSec) * 0.22 +
            sin(2.0 * PI * (tr * 2.0) * tSec) * (0.06 + 0.04 * sin(tSec * 4.0))

        return (ostinato + drone).toFloat()
    }

    private fun renderCalmSerulingAmbient(tSec: Double): Float {
        // Peaceful Nusantara pentatonic feel over warm Fmaj7 / Cmaj7 pad
        val barDur = 4.0
        val barIdx = ((tSec / barDur).toInt()) % 2
        val barPos = tSec % barDur
        val padNotes = if (barIdx == 0) doubleArrayOf(174.61, 220.00, 261.63, 329.63) else doubleArrayOf(130.81, 196.00, 246.94, 329.63)
        val sway = sin(PI * (barPos / barDur)).coerceAtLeast(0.0)
        val pad = (sin(2.0 * PI * padNotes[0] * tSec) * 0.34 +
            sin(2.0 * PI * padNotes[1] * tSec) * 0.24 +
            sin(2.0 * PI * padNotes[2] * tSec) * 0.22) * sway * 0.36

        // Soft suling-like bamboo flute notes with gentle vibrato
        val fluteScale = doubleArrayOf(523.25, 587.33, 659.25, 783.99, 659.25)
        val phraseDur = barDur / 2.0
        val phraseIdx = (barPos / phraseDur).toInt()
        val phraseLocal = barPos % phraseDur
        val fluteF = fluteScale[(barIdx * 2 + phraseIdx) % fluteScale.size]
        val vibrato = 1.0 + 0.005 * sin(2.0 * PI * 5.2 * tSec)
        val fluteEnv = sin(PI * (phraseLocal / phraseDur)).coerceAtLeast(0.0)
        val flute = sin(2.0 * PI * fluteF * vibrato * tSec) * fluteEnv * 0.24

        return (pad + flute).toFloat()
    }
}
