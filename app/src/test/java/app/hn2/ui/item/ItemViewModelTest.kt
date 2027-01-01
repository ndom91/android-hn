package app.hn2.ui.item

import app.hn2.data.HnApi
import app.hn2.data.HnRepository
import app.hn2.data.Section
import app.hn2.data.fakeClient
import app.hn2.data.page
import app.hn2.data.pgAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.Request
import okhttp3.Response
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalCoroutinesApi::class)
class ItemViewModelTest {

    private val sent = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun aVoteThatCannotBeLookedUpSaysWhy() {
        val viewModel = viewModel { request ->
            if (request.url.queryParameter("id") == "2") throw IOException("You're offline") else signedInPage(request)
        }

        viewModel.toggleVote(2)

        assertEquals("You're offline", viewModel.await { it.notice != null }.notice)
    }

    @Test
    fun upvotingWhatYouAlreadyUpvotedKeepsTheVote() {
        val viewModel = viewModel { request ->
            signedInPage(request, if (request.url.queryParameter("id") == "2") UPVOTED_2 else "")
        }

        viewModel.toggleVote(2)

        assertTrue(viewModel.await { 2L in it.votes }.votes.getValue(2).voted)
        assertTrue(sent.none { it.startsWith("/vote") })
    }

    @Test
    fun aDraftOutlivesTheCommentBoxAndAFailedSend() {
        val viewModel = viewModel { request ->
            if (request.url.encodedPath == "/comment") page(request, "You're posting too fast.") else signedInPage(request, HMAC)
        }

        viewModel.openComposer(null)
        viewModel.drafts[1] = "A thoughtful comment"
        viewModel.closeComposer()
        viewModel.openComposer(null)
        viewModel.post()

        assertEquals("You're posting too fast.", viewModel.await { it.composer?.error != null }.composer?.error)
        assertEquals("A thoughtful comment", viewModel.drafts[1])
    }

    @Test
    fun postingClearsTheDraftAndSaysSo() {
        val viewModel = viewModel { request ->
            if (request.url.encodedPath == "/comment") {
                page(request, "", code = 302, "Location" to "item?id=1")
            } else {
                signedInPage(request, HMAC)
            }
        }

        viewModel.openComposer(null)
        viewModel.drafts[1] = "A thoughtful comment"
        viewModel.post()

        val state = viewModel.await { it.notice != null }
        assertEquals("Comment posted", state.notice)
        assertNull(state.composer)
        assertNull(viewModel.drafts[1])
    }

    @Test
    fun openingAStoryFromAListRefreshesItAndRanksCommentsByTheFreshCopy() {
        var kids = "[10]"
        val api = HnApi(
            fakeClient { request ->
                val path = request.url.encodedPath
                page(
                    request,
                    when {
                        "algolia" in request.url.host ->
                            """{"id":1,"children":[{"id":10,"author":"a"},{"id":11,"author":"b"}]}"""
                        path.endsWith("stories.json") -> "[1]"
                        else -> """{"id":1,"title":"Story","kids":$kids}"""
                    },
                )
            },
        )
        val repository = HnRepository(api)
        runBlocking { repository.stories(Section.TOP) }
        kids = "[11,10]"

        val viewModel = ItemViewModel(repository, pgAccount { signedInPage(it) }, itemId = 1)

        assertEquals(listOf(11L, 10L), viewModel.await { it.comments != null }.comments?.map { it.id })
    }

    @Test
    fun aStoryFromAListStaysOpenWhenRefreshingItFails() {
        var online = true
        val api = HnApi(
            fakeClient { request ->
                if (!online) throw IOException("offline")
                page(request, if (request.url.encodedPath.endsWith("stories.json")) "[1]" else """{"id":1,"title":"Story"}""")
            },
        )
        val repository = HnRepository(api)
        runBlocking { repository.stories(Section.TOP) }
        online = false

        val state = ItemViewModel(repository, pgAccount { signedInPage(it) }, itemId = 1).await { it.commentsError != null }

        assertEquals("Story", state.story?.title)
        assertNull(state.storyError)
    }

    /** Story 1, signed in as pg, with HN's own pages answered by [hn]. */
    private fun viewModel(hn: (Request) -> Response): ItemViewModel {
        val api = HnApi(
            fakeClient { request ->
                page(request, if ("algolia" in request.url.host) """{"id":1}""" else """{"id":1,"title":"Story"}""")
            },
        )
        val account = pgAccount { request ->
            sent += request.url.encodedPath + "?" + request.url.encodedQuery
            hn(request)
        }
        return ItemViewModel(HnRepository(api), account, itemId = 1).also { model ->
            model.await { it.comments != null }
        }
    }

    private fun ItemViewModel.await(condition: (ItemUiState) -> Boolean): ItemUiState =
        runBlocking { withTimeout(5_000) { state.first(condition) } }

    private fun signedInPage(request: Request, body: String = "") =
        page(request, "<a id='me' href='user?id=pg'>pg</a>$body")

    private companion object {
        const val HMAC = "<input type='hidden' name='hmac' value='f00d'>"
        const val UPVOTED_2 = "<a id='up_2' class='clicky nosee' href='vote?id=2&amp;how=up&amp;auth=abc'></a>"
    }
}
