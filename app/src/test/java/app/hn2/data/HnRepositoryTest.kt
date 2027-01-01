package app.hn2.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class HnRepositoryTest {

    /** A Top list of stories 1 to 3, of which only [working] load. */
    private fun repository(vararg working: Int) = HnRepository(
        HnApi(
            fakeClient { request ->
                val id = request.url.pathSegments.last().removeSuffix(".json").toIntOrNull()
                when (id) {
                    null -> page(request, "[1,2,3]")
                    in working -> page(request, """{"id":$id,"title":"Story $id"}""")
                    else -> throw IOException("offline")
                }
            },
        ),
    )

    @Test
    fun aStoryThatFailsToLoadIsLeftOut() = runBlocking {
        assertEquals(listOf(1L, 3L), repository(1, 3).stories(Section.TOP).map { it.id })
    }

    @Test
    fun aListWhoseStoriesAllFailIsAnErrorNotAnEmptyList() {
        assertThrows(IOException::class.java) { runBlocking { repository().stories(Section.TOP) } }
    }
}
