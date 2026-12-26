package cz.zashmg.guitartuner

import kotlin.math.abs
import kotlin.math.log2

/** @param cents deviation from the string's target; negative = too low, 100 cents = one semitone */
data class Reading(
    val string: InstrumentString,
    val frequency: Double,
    val cents: Double,
) {
    val inTune: Boolean get() = abs(cents) <= IN_TUNE_CENTS

    companion object {
        const val IN_TUNE_CENTS = 5.0
    }
}

fun centsBetween(frequency: Double, target: Double): Double = 1200 * log2(frequency / target)

/**
 * Turns raw per-frame pitches into a steady reading against one string.
 *
 * With [selected] == null the string is recognised automatically from the pitch.
 */
class TunerEngine(
    private val strings: List<InstrumentString>,
    private val selected: InstrumentString?,
) {
    private val history = ArrayDeque<Double>()
    private var outliers = 0
    private var silentFrames = 0
    private var reading: Reading? = null

    /** Feeds the pitch of the next frame (null = nothing heard) and returns what to display. */
    fun process(frequency: Double?): Reading? {
        if (frequency == null || !isPlausible(frequency)) {
            // Keep the last value for a moment so that it can be read after the string fades.
            if (++silentFrames >= HOLD_FRAMES) reset()
            return reading
        }
        silentFrames = 0

        if (history.isNotEmpty() && abs(centsBetween(frequency, median())) > JUMP_CENTS) {
            // One odd frame is a glitch, several in a row mean another string was played.
            if (++outliers < JUMP_FRAMES) return reading
            history.clear()
        }
        outliers = 0
        history.addLast(frequency)
        if (history.size > HISTORY_SIZE) history.removeFirst()
        if (history.size < MIN_HISTORY) return reading

        val smoothed = median()
        val string = selected ?: recognise(smoothed)
        return Reading(string, smoothed, centsBetween(smoothed, string.frequency)).also { reading = it }
    }

    private fun reset() {
        history.clear()
        outliers = 0
        reading = null
    }

    private fun isPlausible(frequency: Double): Boolean =
        selected != null || distance(frequency, nearest(frequency)) <= MAX_AUTO_CENTS

    private fun recognise(frequency: Double): InstrumentString {
        val nearest = nearest(frequency)
        val current = reading?.string ?: return nearest
        // Do not flicker between two strings when the pitch is about halfway between them.
        val gain = distance(frequency, current) - distance(frequency, nearest)
        return if (gain > SWITCH_CENTS) nearest else current
    }

    private fun nearest(frequency: Double) = strings.minBy { distance(frequency, it) }

    private fun distance(frequency: Double, string: InstrumentString) =
        abs(centsBetween(frequency, string.frequency))

    private fun median() = history.sorted()[history.size / 2]

    private companion object {
        // One frame arrives every ~23 ms.
        const val HISTORY_SIZE = 7
        const val MIN_HISTORY = 3
        const val HOLD_FRAMES = 65
        const val JUMP_CENTS = 80.0
        const val JUMP_FRAMES = 4
        const val SWITCH_CENTS = 30.0
        const val MAX_AUTO_CENTS = 500.0
    }
}
