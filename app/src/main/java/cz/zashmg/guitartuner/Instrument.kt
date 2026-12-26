package cz.zashmg.guitartuner

import kotlin.math.pow

/**
 * One physical string.
 *
 * @param number string number as players count it (1 = thinnest)
 * @param secondary true for the second string of a pair on a 12-string guitar
 * @param midi MIDI note number (69 = A4 = 440 Hz)
 */
data class InstrumentString(
    val number: Int,
    val midi: Int,
    val secondary: Boolean = false,
) {
    /** International note name; the UI translates B, which is called H in some countries. */
    val noteName: String = NOTE_NAMES[midi % 12]
    val octave: Int = midi / 12 - 1
    val frequency: Double = 440.0 * 2.0.pow((midi - 69) / 12.0)

    private companion object {
        val NOTE_NAMES = listOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")
    }
}

/** Instruments in standard tuning; strings are listed as seen on the neck, from the highest number to 1. */
enum class Instrument(val strings: List<InstrumentString>) {
    GUITAR_6(guitarStrings()),

    /** The four lower pairs are tuned in octaves, the two upper ones in unison. */
    GUITAR_12(
        guitarStrings() + guitarStrings().map {
            it.copy(midi = if (it.number >= 3) it.midi + 12 else it.midi, secondary = true)
        },
    ),

    /** Standard re-entrant tuning: G4 C4 E4 A4. */
    UKULELE(
        listOf(
            InstrumentString(4, 67),
            InstrumentString(3, 60),
            InstrumentString(2, 64),
            InstrumentString(1, 69),
        ),
    ),
}

/** E2 A2 D3 G3 B3 E4 */
private fun guitarStrings() = listOf(40, 45, 50, 55, 59, 64)
    .mapIndexed { i, midi -> InstrumentString(6 - i, midi) }
