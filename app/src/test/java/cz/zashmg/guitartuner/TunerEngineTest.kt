package cz.zashmg.guitartuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class TunerEngineTest {
    private fun InstrumentString.detuned(cents: Int) = frequency * 2.0.pow(cents / 1200.0)

    private fun TunerEngine.play(frequency: Double?, frames: Int = 10): Reading? {
        var reading: Reading? = null
        repeat(frames) { reading = process(frequency) }
        return reading
    }

    @Test
    fun `instruments have the standard tuning`() {
        fun notes(instrument: Instrument) =
            instrument.strings.joinToString(" ") { it.noteName + it.octave }

        assertEquals("E2 A2 D3 G3 B3 E4", notes(Instrument.GUITAR_6))
        assertEquals("E2 A2 D3 G3 B3 E4 E3 A3 D4 G4 B3 E4", notes(Instrument.GUITAR_12))
        assertEquals("G4 C4 E4 A4", notes(Instrument.UKULELE))
        assertEquals(82.41, Instrument.GUITAR_6.strings.first().frequency, 0.01)
    }

    @Test
    fun `auto mode recognises detuned strings`() {
        for (instrument in Instrument.entries) {
            for (string in instrument.strings) {
                for (cents in listOf(-60, 0, 60)) {
                    val reading = TunerEngine(instrument.strings, null).play(string.detuned(cents))!!
                    assertEquals(string.midi, reading.string.midi)
                    assertEquals(cents.toDouble(), reading.cents, 0.01)
                }
            }
        }
    }

    @Test
    fun `auto mode follows a change of string but ignores a glitch`() {
        val (e, a) = Instrument.GUITAR_6.strings
        val engine = TunerEngine(Instrument.GUITAR_6.strings, null)
        engine.play(e.frequency)
        assertEquals(e, engine.play(e.frequency * 2, frames = 2)!!.string)
        assertEquals(e, engine.play(e.frequency)!!.string)
        assertEquals(a, engine.play(a.frequency)!!.string)
    }

    @Test
    fun `manual mode always compares with the selected string`() {
        val (e, a) = Instrument.GUITAR_6.strings
        val reading = TunerEngine(Instrument.GUITAR_6.strings, e).play(a.frequency)!!
        assertEquals(e, reading.string)
        assertEquals(500.0, reading.cents, 0.01)
    }

    @Test
    fun `reading is held shortly after the sound fades`() {
        val string = Instrument.UKULELE.strings.first()
        val engine = TunerEngine(Instrument.UKULELE.strings, null)
        assertTrue(engine.play(string.detuned(4))!!.inTune)
        assertFalse(engine.play(string.detuned(8))!!.inTune)
        assertNotNull(engine.play(null, frames = 20))
        assertNull(engine.play(null, frames = 100))
    }
}
