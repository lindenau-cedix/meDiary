package app.mediary.auth

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URLDecoder

/**
 * The Cloudflare Access token the Android app holds after a browser login,
 * and the parsing of the server's deep-link handoff. Pure Kotlin (no Android
 * types), so it runs in JVM unit tests.
 */
object AccessToken {

    /** Deep link the server redirects to after the Access login. */
    const val CALLBACK_SCHEME = "mediary"
    const val CALLBACK_HOST = "access-callback"

    data class Token(
        val jwt: String,
        /** Expiry in epoch milliseconds; 0 when unknown. */
        val expiresAtMs: Long,
        val email: String?,
    )

    /**
     * Parses `mediary://access-callback?token=…&exp=…&email=…&state=…`.
     *
     * Returns null when the URI is not our callback, carries no token, or the
     * state does not match [expectedState] (a non-null state is required to
     * match; null means "no login is pending", which is refused as well).
     */
    fun parseCallback(uri: String, expectedState: String?): Token? {
        val parsed = try {
            URI(uri)
        } catch (_: Exception) {
            return null
        }
        if (!CALLBACK_SCHEME.equals(parsed.scheme, ignoreCase = true)) return null
        if (!CALLBACK_HOST.equals(parsed.host, ignoreCase = true)) return null
        if (expectedState.isNullOrBlank()) return null
        val params = queryParams(parsed.rawQuery)
        if (params["state"] != expectedState) return null
        val jwt = params["token"]?.takeIf { it.isNotBlank() } ?: return null
        val expires = params["exp"]?.toLongOrNull()?.takeIf { it > 0 } ?: expiryMs(jwt)
        val email = params["email"]?.takeIf { it.isNotBlank() } ?: email(jwt)
        return Token(jwt, expires, email)
    }

    /** `exp` from the JWT payload (seconds → milliseconds); 0 when unknown. */
    fun expiryMs(jwt: String): Long {
        val exp = payload(jwt)?.optLong("exp", 0L) ?: 0L
        return if (exp > 0) exp * 1000L else 0L
    }

    /** `email` from the JWT payload; null when absent. */
    fun email(jwt: String): String? {
        val value = payload(jwt)?.optString("email", "")?.trim()
        return value?.takeIf { it.isNotEmpty() }
    }

    /** True when [expiresAtMs] is unknown-and-zero or lies within [skewMs] of [nowMs]. */
    fun isExpired(expiresAtMs: Long, nowMs: Long, skewMs: Long = 60_000L): Boolean =
        expiresAtMs <= nowMs + skewMs

    private fun payload(jwt: String): JSONObject? {
        val parts = jwt.split('.')
        if (parts.size != 3) return null
        val bytes = base64UrlDecode(parts[1]) ?: return null
        return try {
            JSONObject(String(bytes, Charsets.UTF_8))
        } catch (_: Exception) {
            null
        }
    }

    private fun queryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrEmpty()) return emptyMap()
        return rawQuery.split('&').mapNotNull { part ->
            if (part.isEmpty()) return@mapNotNull null
            val eq = part.indexOf('=')
            val key = if (eq < 0) part else part.substring(0, eq)
            val value = if (eq < 0) "" else part.substring(eq + 1)
            try {
                URLDecoder.decode(key, "UTF-8") to URLDecoder.decode(value, "UTF-8")
            } catch (_: Exception) {
                null
            }
        }.toMap()
    }

    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    /** Minimal base64url decoder (works on every supported API level and in plain JVM tests). */
    private fun base64UrlDecode(input: String): ByteArray? {
        val out = ByteArrayOutputStream(input.length * 3 / 4 + 3)
        var buffer = 0
        var bits = 0
        for (c in input) {
            if (c == '=') break
            val v = ALPHABET.indexOf(c)
            if (v < 0) return null
            buffer = (buffer shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }
}
