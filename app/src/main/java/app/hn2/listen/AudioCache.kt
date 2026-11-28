package app.hn2.listen

import android.content.Context
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Generated speech, one WAV file per chunk. Files are named by a hash of the voice and the text,
 * so listening to the same story with the same voice again reuses them instead of regenerating.
 */
object AudioCache {

    /** How long unused audio is kept. Using a file again resets its age. */
    val MAX_AGE_MS = TimeUnit.DAYS.toMillis(3)

    fun dir(context: Context): File = File(context.cacheDir, "listen").apply { mkdirs() }

    fun fileFor(dir: File, voiceKey: String, text: String): File {
        val digest = MessageDigest.getInstance("SHA-1").digest("$voiceKey\n$text".toByteArray())
        return File(dir, digest.joinToString("") { "%02x".format(it) } + ".wav")
    }

    /**
     * Writes [file] through [write], into a temporary file renamed when it's complete, so a
     * half-written file from a failure or a cancelled job is never mistaken for cached audio.
     */
    suspend fun write(file: File, write: suspend (File) -> Unit) {
        val partial = File(file.path + ".tmp")
        try {
            write(partial)
            if (!partial.renameTo(file)) throw IOException("Couldn't save speech")
        } finally {
            partial.delete()
        }
    }

    /** Deletes files (including unfinished `.tmp` ones) last used more than [maxAgeMs] ago. Returns how many. */
    fun deleteOld(dir: File, now: Long = System.currentTimeMillis(), maxAgeMs: Long = MAX_AGE_MS): Int =
        dir.listFiles().orEmpty().count { it.isFile && now - it.lastModified() > maxAgeMs && it.delete() }
}
