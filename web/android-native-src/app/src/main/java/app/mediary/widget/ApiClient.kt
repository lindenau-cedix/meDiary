package app.mediary.widget

import android.content.Context
import android.webkit.CookieManager
import app.mediary.auth.AccessAuth
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Winziger OkHttp-Wrapper für die zwei Endpunkte, die das Widget braucht:
 *
 *  - `GET  /api/substances` (offen, kein Auth) — füllt den Spinner der
 *    Config-Activity und liefert die aktuelle Standarddosis aus DEFAULTS.md.
 *  - `POST /api/intakes` (offen, kein CF-Access-Auth) — legt eine
 *    einzelne Einnahme an. Server-seitig greifen DEFAULTS (Menge/Notiz
 *    falls leer) und `Mit:`-Begleitsubstanzen werden automatisch
 *    miterfasst, genauso wie der in-app `submitInstant`-Button.
 *
 * Cloudflare-Access: Der `CF_Authorization`-Cookie aus dem WebView-
 * CookieManager wird sowohl als `Cookie`-Header als auch (kanonisch) als
 * `Cf-Access-Jwt-Assertion`-Header mitgeschickt. Für lokale Deployments
 * (`CF_ACCESS_DISABLED=true` serverseitig) ist beides nicht nötig.
 */
object ApiClient {

    private val JSON = "application/json; charset=utf-8".toMediaType()

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            // An unauthenticated request to a Cloudflare Access origin is
            // redirected to the login page; following it would read as success.
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    data class Result(
        val ok: Boolean,
        val status: Int,
        val message: String,
    )

    /**
     * Authentifiziert den Request: zuerst das Token aus dem Browser-Login
     * (`AccessAuth`), sonst — wie bisher — der `CF_Authorization`-Cookie aus
     * dem WebView-CookieManager, jeweils zusätzlich als kanonischer
     * `Cf-Access-Jwt-Assertion`-Header.
     */
    fun attachCookie(req: Request.Builder, apiBase: String, ctx: Context? = null) {
        if (ctx != null && AccessAuth.attach(req, ctx)) return
        val raw = CookieManager.getInstance().getCookie(apiBase)
        if (!raw.isNullOrBlank()) {
            req.header("Cookie", raw)
            val cf = raw.split(";")
                .map { it.trim() }
                .firstOrNull { it.startsWith("CF_Authorization=") }
                ?.removePrefix("CF_Authorization=")
            if (!cf.isNullOrBlank()) {
                req.header("Cf-Access-Jwt-Assertion", cf)
            }
        }
    }

    /** Die aktiven Substanzen samt Standarddosis aus DEFAULTS.md. */
    fun listSubstances(apiBase: String, ctx: Context? = null): List<IntakeDraft.Substance> {
        if (apiBase.isBlank()) return emptyList()
        val req = Request.Builder()
            .url("$apiBase/api/substances")
            .header("Accept", "application/json")
            .apply { attachCookie(this, apiBase, ctx) }
            .get()
            .build()
        return try {
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) return emptyList()
                IntakeDraft.parseSubstances(body)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Sendet `POST /api/intakes` mit `substanceId`/`amount`/`takenAt`.
     *
     * [takenAt] ist die lokale Wanduhrzeit aus dem Dialog
     * (`IntakeDraft.takenAt`). [amount] darf `null` oder leer sein — dann
     * greift die DEFAULTS-Standarddosis serverseitig. `Mit:`-Begleitsubstanzen
     * werden wie bei `POST /` automatisch miterfasst (Server-Default
     * `companions: true`).
     */
    fun sendIntake(
        ctx: Context,
        substanceId: Long,
        substanceName: String,
        amount: String?,
        takenAt: String,
    ): Result {
        val apiBase = SampleWidgetPrefs.apiBase(ctx)
            ?: return Result(false, 0, "no-api-base")
        if (substanceId <= 0 && substanceName.isBlank()) return Result(false, 0, "no-substance")
        val payload = IntakeDraft.payload(substanceId, substanceName, amount, takenAt)
        val req = Request.Builder()
            .url("$apiBase/api/intakes")
            .post(payload.toRequestBody(JSON))
            .header("Accept", "application/json")
            .apply { attachCookie(this, apiBase, ctx) }
            .build()
        return try {
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                // 3xx = Cloudflare Access wants a sign-in first.
                if (res.code in 300..399) Result(false, 401, "unauth")
                else if (res.isSuccessful) Result(true, res.code, "ok")
                else Result(false, res.code, parseError(raw) ?: "HTTP ${res.code}")
            }
        } catch (e: Exception) {
            Result(false, 0, e.message ?: "Netzwerkfehler")
        }
    }

    private fun parseError(raw: String): String? = try {
        JSONObject(raw).optString("error").takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }
}
