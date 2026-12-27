package app.mediary.bridge

import android.util.Base64
import app.mediary.auth.AccessAuth
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * `MediaryHttp` — the web app's `fetch` replacement inside the APK.
 *
 * Requests made by the WebView are cross-origin and carry no cookies, so
 * they cannot get past Cloudflare Access. The plugin runs them natively and
 * attaches the stored Access token as the `CF_Authorization` cookie, exactly
 * like the browser and the widgets do.
 *
 * - `request` returns the whole body (text or base64).
 * - `stream` resolves as soon as the response headers arrive and then emits
 *   `streamChunk` / `streamEnd` / `streamError` events line by line, for SSE.
 *
 * Redirects are not followed: an unauthenticated request to a protected
 * origin answers 302 to the Access login page, which must not be read as a
 * successful response.
 */
@CapacitorPlugin(name = "MediaryHttp")
class MediaryHttpPlugin : Plugin() {

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    private val streamClient by lazy {
        client.newBuilder().readTimeout(0, TimeUnit.SECONDS).build()
    }

    private val streams = ConcurrentHashMap<String, Call>()

    @PluginMethod
    fun request(call: PluginCall) {
        bridge.execute {
            try {
                val req = buildRequest(call)
                val responseType = call.getString("responseType", "text")
                client.newCall(req).execute().use { res ->
                    val bytes = res.body?.bytes() ?: ByteArray(0)
                    val out = responseJson(res)
                    if (responseType == "base64") {
                        out.put("bodyBase64", Base64.encodeToString(bytes, Base64.NO_WRAP))
                    } else {
                        out.put("body", String(bytes, Charsets.UTF_8))
                    }
                    call.resolve(out)
                }
            } catch (e: Exception) {
                call.reject(e.message ?: "network error")
            }
        }
    }

    @PluginMethod
    fun stream(call: PluginCall) {
        val id = call.getString("id") ?: UUID.randomUUID().toString()
        bridge.execute {
            var okCall: Call? = null
            try {
                val req = buildRequest(call)
                val running = streamClient.newCall(req)
                okCall = running
                streams[id] = running
                val res = running.execute()
                if (!res.isSuccessful) {
                    val body = res.body?.string().orEmpty()
                    res.close()
                    streams.remove(id)
                    call.resolve(responseJson(res).put("id", id).put("body", body))
                    return@execute
                }
                call.resolve(responseJson(res).put("id", id))
                val source = res.body?.source()
                if (source == null) {
                    res.close()
                    streams.remove(id)
                    notify("streamEnd", id)
                    return@execute
                }
                try {
                    while (true) {
                        val line = source.readUtf8Line() ?: break
                        notify("streamChunk", id, JSObject().put("line", line))
                    }
                    notify("streamEnd", id)
                } catch (e: IOException) {
                    val cancelled = running.isCanceled()
                    notify(
                        "streamError",
                        id,
                        JSObject().put("cancelled", cancelled).put("error", e.message ?: "stream failed"),
                    )
                } finally {
                    res.close()
                    streams.remove(id)
                }
            } catch (e: Exception) {
                streams.remove(id)
                if (okCall?.isCanceled() == true) {
                    call.reject("cancelled", "Request cancelled")
                } else {
                    call.reject(e.message ?: "network error")
                }
            }
        }
    }

    @PluginMethod
    fun cancel(call: PluginCall) {
        val id = call.getString("id")
        if (id != null) streams.remove(id)?.cancel()
        call.resolve()
    }

    private fun buildRequest(call: PluginCall): Request {
        val url = call.getString("url")?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("url is required")
        val method = (call.getString("method") ?: "GET").uppercase()
        val builder = Request.Builder().url(url)

        val headers = call.getObject("headers")
        if (headers != null) {
            val keys = headers.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                headers.opt(key)?.let { value -> builder.header(key, value.toString()) }
            }
        }
        AccessAuth.attach(builder, context)

        val contentType = call.getString("contentType")?.toMediaTypeOrNull()
        val bodyText = call.getString("body")
        val bodyBase64 = call.getString("bodyBase64")
        return when {
            bodyText != null -> builder.method(method, bodyText.toRequestBody(contentType)).build()
            bodyBase64 != null -> {
                val bytes = try {
                    Base64.decode(bodyBase64, Base64.NO_WRAP)
                } catch (e: IllegalArgumentException) {
                    throw IllegalArgumentException("bodyBase64 is not valid base64")
                }
                builder.method(method, bytes.toRequestBody(contentType)).build()
            }
            else -> builder.method(method, null).build()
        }
    }

    private fun responseJson(res: Response): JSObject {
        val out = JSObject()
            .put("status", res.code)
            .put("statusText", res.message)
            .put("ok", res.isSuccessful)
        val headers = JSObject()
        res.headers.forEach { (name, value) -> headers.put(name.lowercase(), value) }
        out.put("headers", headers)
        return out
    }

    private fun notify(event: String, id: String, extra: JSObject = JSObject()) {
        notifyListeners(event, extra.put("id", id))
    }
}
