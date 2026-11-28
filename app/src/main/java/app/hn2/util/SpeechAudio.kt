package app.hn2.util

import java.io.DataOutputStream
import java.io.File
import java.io.OutputStream

/**
 * Kokoro comes out about 4 dB quieter than the other voices, so it's boosted by 6 dB. The boost is
 * fixed rather than normalized per chunk, so the volume doesn't jump from sentence to sentence;
 * Kokoro peaks well under half of full scale, so rare peaks above it are simply clamped.
 */
fun boostKokoro(samples: FloatArray): FloatArray = FloatArray(samples.size) { (samples[it] * 2f).coerceIn(-1f, 1f) }

/** Writes mono float samples (-1 to 1) as a 16-bit PCM WAV file. */
fun writeWav(file: File, samples: FloatArray, sampleRate: Int) = file.outputStream().buffered().use { writeWav(it, samples, sampleRate) }

internal fun writeWav(stream: OutputStream, samples: FloatArray, sampleRate: Int) {
    val data = samples.size * 2
    DataOutputStream(stream).apply {
        writeBytes("RIFF")
        writeLe32(36 + data)
        writeBytes("WAVEfmt ")
        writeLe32(16) // fmt chunk size
        writeLe16(1) // PCM
        writeLe16(1) // mono
        writeLe32(sampleRate)
        writeLe32(sampleRate * 2) // bytes per second
        writeLe16(2) // bytes per sample frame
        writeLe16(16) // bits per sample
        writeBytes("data")
        writeLe32(data)
        for (sample in samples) writeLe16((sample.coerceIn(-1f, 1f) * 32767).toInt())
        flush()
    }
}

private fun DataOutputStream.writeLe16(value: Int) {
    write(value and 0xff)
    write((value shr 8) and 0xff)
}

private fun DataOutputStream.writeLe32(value: Int) {
    writeLe16(value and 0xffff)
    writeLe16((value shr 16) and 0xffff)
}
