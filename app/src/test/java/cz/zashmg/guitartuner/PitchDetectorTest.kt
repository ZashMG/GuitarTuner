package cz.zashmg.guitartuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

class PitchDetectorTest {
    private val sampleRate = 44100
    private val detector = PitchDetector(sampleRate)

    /** @param harmonics amplitude of the 1st, 2nd, ... harmonic */
    private fun tone(frequency: Double, harmonics: List<Double>, noise: Double = 0.0): FloatArray {
        val random = Random(1)
        return FloatArray(PitchDetector.FRAME_SIZE) { i ->
            val t = i.toDouble() / sampleRate
            val wave = harmonics.withIndex().sumOf { (k, amplitude) ->
                amplitude * sin(2 * PI * frequency * (k + 1) * t + k)
            }
            (0.1 * exp(-2 * t) * wave + noise * random.nextDouble(-1.0, 1.0)).toFloat()
        }
    }

    private fun assertPitch(expected: Double, frame: FloatArray) {
        val detected = detector.detect(frame)
        assertNotNull("nothing detected for $expected Hz", detected)
        assertEquals("cents off at $expected Hz", 0.0, centsBetween(detected!!, expected), 1.5)
    }

    @Test
    fun `detects every string of every instrument, also when out of tune`() {
        for (string in Instrument.entries.flatMap { it.strings }) {
            for (offset in listOf(-150, -40, -7, 0, 7, 40, 150)) {
                val frequency = string.frequency * 2.0.pow(offset / 1200.0)
                assertPitch(frequency, tone(frequency, listOf(1.0, 0.6, 0.4, 0.2, 0.1), noise = 0.003))
            }
        }
    }

    @Test
    fun `finds the pitch when the microphone suppresses the fundamental`() {
        for (string in Instrument.GUITAR_6.strings) {
            assertPitch(string.frequency, tone(string.frequency, listOf(0.1, 1.0, 0.7, 0.5, 0.2)))
        }
    }

    @Test
    fun `reports nothing for silence and noise`() {
        assertNull(detector.detect(FloatArray(PitchDetector.FRAME_SIZE)))
        assertNull(detector.detect(tone(110.0, listOf(1.0)).map { it * 0.005f }.toFloatArray()))
        assertNull(detector.detect(tone(110.0, emptyList(), noise = 0.2)))
    }
}
