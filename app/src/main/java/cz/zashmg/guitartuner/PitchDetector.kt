package cz.zashmg.guitartuner

import kotlin.math.sqrt

/**
 * Monophonic pitch detector based on the YIN algorithm (de Cheveigné & Kawahara, 2002).
 *
 * It looks for the period of the waveform rather than the strongest spectral peak, so it also works
 * for low strings whose fundamental is almost lost in a phone microphone.
 */
class PitchDetector(
    private val sampleRate: Int,
    minFrequency: Double = 55.0,
    maxFrequency: Double = 1000.0,
) {
    private val minLag = (sampleRate / maxFrequency).toInt()
    private val maxLag = (sampleRate / minFrequency).toInt()
    private val window = FRAME_SIZE - maxLag - 1
    private val difference = FloatArray(maxLag + 2)

    /** Returns the frequency in Hz, or null when [frame] is too quiet or has no clear pitch. */
    fun detect(frame: FloatArray): Double? {
        require(frame.size == FRAME_SIZE)

        val mean = frame.average().toFloat()
        var energy = 0.0
        for (i in frame.indices) {
            frame[i] -= mean
            energy += frame[i] * frame[i]
        }
        if (sqrt(energy / frame.size) < SILENCE_RMS) return null

        computeNormalizedDifference(frame)

        var lag = minLag
        while (lag <= maxLag && difference[lag] >= THRESHOLD) lag++
        if (lag > maxLag) return null
        while (lag < maxLag && difference[lag + 1] < difference[lag]) lag++
        // A dip cut off by either end of the range is not a real period.
        if (lag == minLag || lag == maxLag) return null

        return sampleRate / interpolateMinimum(lag)
    }

    private fun computeNormalizedDifference(frame: FloatArray) {
        difference[0] = 1f
        var runningSum = 0.0
        for (lag in 1..maxLag + 1) {
            var sum = 0f
            for (i in 0 until window) {
                val d = frame[i] - frame[i + lag]
                sum += d * d
            }
            runningSum += sum
            difference[lag] = if (runningSum > 0.0) (sum * lag / runningSum).toFloat() else 1f
        }
    }

    /** Fits a parabola around the minimum to get sub-sample precision. */
    private fun interpolateMinimum(lag: Int): Double {
        val a = difference[lag - 1].toDouble()
        val b = difference[lag].toDouble()
        val c = difference[lag + 1].toDouble()
        val curvature = a - 2 * b + c
        return if (curvature > 0.0) lag + (a - c) / (2 * curvature) else lag.toDouble()
    }

    companion object {
        const val FRAME_SIZE = 4096
        private const val THRESHOLD = 0.15f
        private const val SILENCE_RMS = 0.0015
    }
}
