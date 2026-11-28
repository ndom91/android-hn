package app.hn2.util

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SpeechAudioTest {

    @Test
    fun `boost doubles Kokoro's level and clamps peaks`() {
        assertArrayEquals(floatArrayOf(0.5f, -0.4f, 1f, -1f), boostKokoro(floatArrayOf(0.25f, -0.2f, 0.9f, -0.7f)), 0f)
    }

    @Test
    fun `writes a 16-bit mono WAV`() {
        val out = ByteArrayOutputStream()
        writeWav(out, floatArrayOf(0f, 1f, -1f), 22050)
        val bytes = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(44 + 6, bytes.limit())
        assertArrayEquals("RIFF".toByteArray(), out.toByteArray().copyOfRange(0, 4))
        assertEquals(1, bytes.getShort(22).toInt()) // channels
        assertEquals(22050, bytes.getInt(24))
        assertEquals(16, bytes.getShort(34).toInt())
        assertEquals(6, bytes.getInt(40))
        assertEquals(32767, bytes.getShort(46).toInt())
        assertEquals(-32767, bytes.getShort(48).toInt())
    }
}
