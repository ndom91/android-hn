package app.hn2.data

import android.content.SharedPreferences
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.lang.reflect.Proxy

/** A client whose requests are answered by [answer] instead of the network. */
fun fakeClient(answer: (Request) -> Response): OkHttpClient =
    OkHttpClient.Builder().addInterceptor { chain -> answer(chain.request()) }.build()

/** An account logged in as pg, talking to [answer] instead of HN. */
fun pgAccount(answer: (Request) -> Response) = HnAccount(fakeClient(answer), loggedInPrefs())

fun page(request: Request, body: String, code: Int = 200, vararg headers: Pair<String, String>): Response =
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
