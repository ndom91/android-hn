package app.hn2.data

import kotlinx.coroutines.runBlocking
import okhttp3.FormBody
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class HnAccountTest {

    @Test
    fun replyingUsesTheCommentsOwnPageAndKeepsYouLoggedIn() = runBlocking {
        val sent = mutableListOf<Request>()
        val account = pgAccount { request ->
            sent += request
            when (request.url.encodedPath) {
                "/item" -> page(request, "<a id='me' href='user?id=pg'>pg</a><input type='hidden' name='hmac' value='f00d'>")
                "/comment" -> page(request, "", code = 302, "Location" to "item?id=1")
                else -> page(request, "<b>Add Comment</b><input type='hidden' name='hmac' value='f00d'>")
            }
        }

        account.comment(storyId = 1, parentId = 2, text = "Hi", storyHmac = "story")

        assertEquals("2", sent[0].url.queryParameter("id"))
        val form = sent[1].body as FormBody
        assertEquals(
            mapOf("parent" to "2", "goto" to "item?id=1", "hmac" to "f00d", "text" to "Hi"),
            (0 until form.size).associate { form.name(it) to form.value(it) },
        )
        assertEquals("pg", account.user.value)
    }

    @Test
    fun aPageThatOnlyLooksSignedOutKeepsYouLoggedIn() {
        val account = pgAccount { page(it, "Sorry, we're not able to serve your requests this quickly.") }

        val error = assertThrows(IOException::class.java) { runBlocking { account.itemPage(1) } }

        assertEquals("Sorry, we're not able to serve your requests this quickly.", error.message)
        assertEquals("pg", account.user.value)
    }

    @Test
    fun aRejectedCookieLogsYouOut() {
        val account = pgAccount {
            page(it, "<a href='login'>login</a>", code = 200, "Set-Cookie" to "user=; Expires=Thu, 01-Jan-1970 00:00:00 GMT; HttpOnly")
        }

        assertThrows(HnException::class.java) { runBlocking { account.itemPage(1) } }

        assertNull(account.user.value)
    }
}
