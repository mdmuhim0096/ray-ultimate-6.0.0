package com.example.engine.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure Kotlin real-time audio noise reduction filter combining a gentle high-pass
 * rumble/hum filter (50/60 Hz & wind) with a stereo-linked adaptive noise-floor expander.
 * Zero Android dependencies so it runs identically in live playback, WAV export mixing,
 * and local JVM unit tests.
 */
class NoiseReductionFilter(
    sampleRate: Int = 44_100,
    channelCount: Int = 2
) {
    private var sampleRate: Int = sampleRate.coerceAtLeast(8_000)
    private var channelCount: Int = channelCount.coerceIn(1, 8)

    private var hpPrevIn = FloatArray(this.channelCount)
    private var hpPrevOut = FloatArray(this.channelCount)

    private var envelope = 0f
    private var noiseFloor = 0.015f
    private var smoothedGain = 1f

    private var envAttackCoeff = 0f
    private var envReleaseCoeff = 0f
    private var gainAttackCoeff = 0f
    private var gainReleaseCoeff = 0f

    init {
        recomputeCoefficients()
    }

    fun configure(sampleRate: Int, channelCount: Int) {
        val safeRate = sampleRate.coerceAtLeast(8_000)
        val safeCh = channelCount.coerceIn(1, 8)
        if (this.sampleRate != safeRate || this.channelCount != safeCh) {
            this.sampleRate = safeRate
            this.channelCount = safeCh
            hpPrevIn = FloatArray(safeCh)
            hpPrevOut = FloatArray(safeCh)
            recomputeCoefficients()
        }
        reset()
    }

    fun reset() {
        hpPrevIn.fill(0f)
        hpPrevOut.fill(0f)
        envelope = 0f
        noiseFloor = 0.015f
        smoothedGain = 1f
    }

    private fun recomputeCoefficients() {
        val sr = sampleRate.toDouble()
        envAttackCoeff = exp(-1.0 / (0.003 * sr)).toFloat()
        envReleaseCoeff = exp(-1.0 / (0.085 * sr)).toFloat()
        gainAttackCoeff = exp(-1.0 / (0.006 * sr)).toFloat()
        gainReleaseCoeff = exp(-1.0 / (0.065 * sr)).toFloat()
    }

    /**
     * Processes one interleaved frame in-place inside [frame] (16-bit PCM range -32768..32767).
     * When [strength] <= 0.001f, audio passes through untouched.
     */
    fun processFrameInPlace(frame: FloatArray, strength: Float) {
        val s = strength.coerceIn(0f, 1f)
        if (s <= 0.001f) return

        val chCount = minOf(channelCount, frame.size)
        if (chCount <= 0) return

        // 1. 1st-order high-pass filter to reduce AC hum, wind, and handling rumble.
        val cutoffHz = 45f + s * 105f // 45 Hz (light) to 150 Hz (strong)
        val rc = (1.0 / (2.0 * PI * cutoffHz)).toFloat()
        val dt = 1f / sampleRate.toFloat()
        val alpha = rc / (rc + dt)

        var peakNorm = 0f
        for (ch in 0 until chCount) {
            val raw = frame[ch]
            val hp = alpha * (hpPrevOut[ch] + raw - hpPrevIn[ch])
            hpPrevIn[ch] = raw
            hpPrevOut[ch] = hp
            // Blend original with high-passed sample proportional to strength
            val filtered = raw + (hp - raw) * (0.35f + s * 0.65f)
            frame[ch] = filtered
            val norm = abs(filtered) / 32768f
            if (norm > peakNorm) peakNorm = norm
        }

        // 2. Stereo-linked envelope detector (prevents L/R image shift).
        val envCoeff = if (peakNorm > envelope) envAttackCoeff else envReleaseCoeff
        envelope = envCoeff * envelope + (1f - envCoeff) * peakNorm

        // 3. Adaptive background noise floor estimate.
        if (envelope < noiseFloor) {
            noiseFloor = 0.996f * noiseFloor + 0.004f * envelope
        } else if (envelope < noiseFloor * 2.2f && envelope < 0.09f) {
            noiseFloor = 0.9997f * noiseFloor + 0.0003f * envelope
        }

        // 4. Soft-knee downward expander below noise threshold.
        val minThreshold = 0.006f + s * 0.054f
        val threshold = maxOf(noiseFloor * (1.35f + s * 1.45f), minThreshold).coerceIn(0.005f, 0.22f)
        val floorGain = 10f.pow((-24f * s) / 20f).coerceIn(0.05f, 1f)

        val targetGain = if (envelope >= threshold) {
            1f
        } else {
            val ratio = (envelope / threshold).coerceIn(0f, 1f)
            val shaped = ratio * ratio // smooth quadratic knee
            floorGain + (1f - floorGain) * shaped
        }

        val gainCoeff = if (targetGain > smoothedGain) gainAttackCoeff else gainReleaseCoeff
        smoothedGain = gainCoeff * smoothedGain + (1f - gainCoeff) * targetGain

        for (ch in 0 until chCount) {
            frame[ch] *= smoothedGain
        }
    }
}

/**
 * Media3 [AudioProcessor] applying [NoiseReductionFilter] in real time to the active
 * video clip during ExoPlayer preview playback.
 */
@OptIn(UnstableApi::class)
class NoiseReductionAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var strength: Float = 0f

    private val filter = NoiseReductionFilter()
    private var frameScratch = FloatArray(2)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        val chCount = inputAudioFormat.channelCount.coerceIn(1, 8)
        filter.configure(inputAudioFormat.sampleRate, chCount)
        if (frameScratch.size != chCount) {
            frameScratch = FloatArray(chCount)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val s = strength.coerceIn(0f, 1f)
        val out = replaceOutputBuffer(remaining)
        if (s <= 0.001f) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        val chCount = inputAudioFormat.channelCount.coerceIn(1, 8)
        val frameBytes = chCount * 2

        while (inputBuffer.remaining() >= frameBytes) {
            for (ch in 0 until chCount) {
                frameScratch[ch] = inputBuffer.getShort().toFloat()
            }
            filter.processFrameInPlace(frameScratch, s)
            for (ch in 0 until chCount) {
                val sample = frameScratch[ch].roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                out.putShort(sample.toShort())
            }
        }
        while (inputBuffer.hasRemaining()) {
            out.put(inputBuffer.get())
        }
        out.flip()
    }

    override fun onFlush() {
        filter.reset()
    }

    override fun onReset() {
        filter.reset()
    }
}
