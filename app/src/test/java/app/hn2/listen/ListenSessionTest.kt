package app.hn2.listen

import org.junit.Assert.assertEquals
import org.junit.Test

class ListenSessionTest {

    @Test
    fun `progress is counted in characters, not chunks`() {
        val request = ListenRequest(1, "Title", listOf("a".repeat(10), "b".repeat(30), "c".repeat(60)))
        assertEquals(0.1f, request.progressThrough(0), 0.001f)
        assertEquals(0.4f, request.progressThrough(1), 0.001f)
        assertEquals(1f, request.progressThrough(2), 0.001f)
        assertEquals(1f, request.progressThrough(99), 0.001f)
        assertEquals(0f, ListenRequest(1, "Title", emptyList()).progressThrough(0), 0f)
    }
}
