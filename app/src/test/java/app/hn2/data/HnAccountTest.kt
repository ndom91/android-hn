package app.hn2.data

import android.content.SharedPreferences
import kotlinx.coroutines.runBlocking
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy

class HnAccountTest {

    private val sent = mutableListOf<Request>()

    @Test
    fun replyingUsesTheCommentsOwnPageAndKeepsYouLoggedIn() = runBlocking {
        val account = account { request ->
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
        val account = account { page(it, "Sorry, we're not able to serve your requests this quickly.") }

        val error = assertThrows(IOException::class.java) { runBlocking { account.itemPage(1) } }

        assertEquals("Sorry, we're not able to serve your requests this quickly.", error.message)
        assertEquals("pg", account.user.value)
    }

    @Test
    fun aRejectedCookieLogsYouOut() {
        val account = account {
            page(it, "<a href='login'>login</a>", code = 200, "Set-Cookie" to "user=; Expires=Thu, 01-Jan-1970 00:00:00 GMT; HttpOnly")
        }

        assertThrows(HnException::class.java) { runBlocking { account.itemPage(1) } }

        assertNull(account.user.value)
    }

    /** An account logged in as pg whose requests are answered by [answer] instead of HN. */
    private fun account(answer: (Request) -> Response): HnAccount {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain -> answer(chain.request().also { sent += it }) }
            .build()
        return HnAccount(client, loggedInPrefs())
    }

    private fun page(request: Request, body: String, code: Int = 200, vararg headers: Pair<String, String>) =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_2)
            .code(code)
            .message("")
            .apply { headers.forEach { (name, value) -> addHeader(name, value) } }
            .body(body.toResponseBody())
            .build()

    /** Just enough of SharedPreferences for a saved session: reads, and an editor that can clear it. */
    private fun loggedInPrefs(): SharedPreferences {
        val values = mutableMapOf("user" to "pg", "cookie" to "pg&token")
        val editor = fake<SharedPreferences.Editor> { proxy, method, _ ->
            if (method == "clear") values.clear()
            if (method == "apply") null else proxy
        }
        return fake { _, method, args -> if (method == "edit") editor else values[args[0]] }
    }

    private inline fun <reified T> fake(crossinline answer: (proxy: Any, method: String, args: Array<out Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { proxy, method, args ->
            answer(proxy, method.name, args ?: emptyArray())
        } as T
}
