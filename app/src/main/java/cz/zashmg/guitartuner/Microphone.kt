package cz.zashmg.guitartuner

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import java.io.IOException

/**
 * Detected pitch for every overlapping microphone frame; null when no clear tone is heard.
 *
 * The flow fails with an exception when the microphone cannot be used. Collect it only with the
 * RECORD_AUDIO permission granted.
 */
@SuppressLint("MissingPermission")
fun microphonePitches(context: Context): Flow<Double?> = flow {
    val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
    if (minBuffer <= 0) throw IOException("Unsupported recording format")

    val record = AudioRecord(
        audioSource(context),
        SAMPLE_RATE,
        CHANNEL,
        ENCODING,
        maxOf(minBuffer, PitchDetector.FRAME_SIZE * Short.SIZE_BYTES),
    )
    try {
        if (record.state != AudioRecord.STATE_INITIALIZED) throw IOException("Microphone unavailable")
        record.startRecording()
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            throw IOException("Recording did not start")
        }

        val detector = PitchDetector(SAMPLE_RATE)
        val hop = ShortArray(HOP_SIZE)
        val samples = FloatArray(PitchDetector.FRAME_SIZE)
        var filled = 0

        while (currentCoroutineContext().isActive) {
            val read = record.read(hop, 0, hop.size)
            if (read < 0) throw IOException("Reading from microphone failed: $read")
            samples.copyInto(samples, 0, read)
            for (i in 0 until read) samples[samples.size - read + i] = hop[i] / 32768f
            filled = minOf(filled + read, samples.size)
            if (filled == samples.size) emit(detector.detect(samples.copyOf()))
        }
    } finally {
        record.release()
    }
}.flowOn(Dispatchers.Default)

/** Prefers a source without noise suppression and gain control, which distort decaying strings. */
private fun audioSource(context: Context): Int {
    val audioManager = context.getSystemService(AudioManager::class.java)
    val unprocessed = audioManager.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED)
    return if (unprocessed.toBoolean()) {
        MediaRecorder.AudioSource.UNPROCESSED
    } else {
        MediaRecorder.AudioSource.VOICE_RECOGNITION
    }
}

private const val SAMPLE_RATE = 44100
private const val HOP_SIZE = 1024
private const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
