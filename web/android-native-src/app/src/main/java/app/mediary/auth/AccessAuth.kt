package app.mediary.auth

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.webkit.CookieManager
import okhttp3.Request
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the Cloudflare Access token the app got from the browser login and
 * attaches it to outgoing requests.
 *
 * The token is a bearer credential: it is encrypted with an AES-GCM key that
 * lives in the Android Keystore (API 23+; on older devices it is kept in the
 * app-private preferences). It is sent the way the browser sends it — as the
 * `CF_Authorization` cookie — plus the canonical `Cf-Access-Jwt-Assertion`
 * header.
 */
object AccessAuth {

    private const val FILE = "mediary_access"
    private const val KEY_TOKEN = "token"
    private const val KEY_EXPIRES = "expiresAt"
    private const val KEY_EMAIL = "email"
    private const val ALIAS = "mediary.access.token"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** The stored token, expired or not; null when there is none or it cannot be read. */
    fun token(ctx: Context): AccessToken.Token? {
        val p = prefs(ctx)
        val stored = p.getString(KEY_TOKEN, null) ?: return null
        val jwt = decrypt(stored) ?: return null
        val expires = p.getLong(KEY_EXPIRES, 0L).takeIf { it > 0 } ?: AccessToken.expiryMs(jwt)
        return AccessToken.Token(jwt, expires, p.getString(KEY_EMAIL, null))
    }

    /** The stored token if it is still valid, otherwise null. */
    fun validToken(ctx: Context): AccessToken.Token? =
        token(ctx)?.takeUnless { AccessToken.isExpired(it.expiresAtMs, System.currentTimeMillis()) }

    fun isSignedIn(ctx: Context): Boolean = validToken(ctx) != null

    fun store(ctx: Context, token: AccessToken.Token) {
        prefs(ctx).edit()
            .putString(KEY_TOKEN, encrypt(token.jwt))
            .putLong(KEY_EXPIRES, token.expiresAtMs)
            .putString(KEY_EMAIL, token.email)
            .apply()
    }

    fun clear(ctx: Context) {
        prefs(ctx).edit().clear().apply()
    }

    /** The address the browser login starts at (see `server/src/routes/auth.ts`). */
    fun loginUrl(apiBase: String, state: String): String =
        "${apiBase.trim().trimEnd('/')}/api/auth/access/handoff?state=$state"

    /**
     * Stores the token from a `mediary://access-callback` deep link. Returns
     * null (and stores nothing) when the link is not ours, the state does not
     * match [expectedState], or the token is already expired.
     */
    fun handleCallback(ctx: Context, uri: String, expectedState: String?): AccessToken.Token? {
        val token = AccessToken.parseCallback(uri, expectedState) ?: return null
        if (AccessToken.isExpired(token.expiresAtMs, System.currentTimeMillis())) return null
        store(ctx, token)
        return token
    }

    /**
     * Adds the Access cookie (and the assertion header) when a valid token is
     * stored. Returns false when there is none.
     */
    fun attach(req: Request.Builder, ctx: Context): Boolean {
        val t = validToken(ctx) ?: return false
        req.header("Cookie", "CF_Authorization=${t.jwt}")
        req.header("Cf-Access-Jwt-Assertion", t.jwt)
        return true
    }

    /**
     * Also puts the token into the WebView cookie jar for the API origin, so
     * that requests the WebView sends itself (not through the native HTTP
     * plugin) carry it as well. Best effort.
     */
    fun mirrorToWebView(ctx: Context, apiBase: String?) {
        val t = validToken(ctx) ?: return
        val base = apiBase?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val maxAge = ((t.expiresAtMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
        CookieManager.getInstance().setCookie(
            base,
            "CF_Authorization=${t.jwt}; Path=/; Secure; SameSite=None; Max-Age=$maxAge",
        )
    }

    fun removeFromWebView(apiBase: String?) {
        val base = apiBase?.trim()?.takeIf { it.isNotEmpty() } ?: return
        CookieManager.getInstance().setCookie(
            base,
            "CF_Authorization=; Path=/; Secure; SameSite=None; Max-Age=0",
        )
    }

    fun statusJson(ctx: Context): JSONObject {
        val t = validToken(ctx)
        return JSONObject()
            .put("signedIn", t != null)
            .put("email", t?.email ?: JSONObject.NULL)
            .put("expiresAt", t?.expiresAtMs ?: JSONObject.NULL)
    }

    // --- storage ---------------------------------------------------------

    private fun encrypted(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        if (!encrypted()) return plain
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val iv = cipher.iv
            val cipherText = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val out = ByteArray(iv.size + cipherText.size)
            System.arraycopy(iv, 0, out, 0, iv.size)
            System.arraycopy(cipherText, 0, out, iv.size, cipherText.size)
            Base64.encodeToString(out, Base64.NO_WRAP)
        } catch (_: Exception) {
            // Keystore unavailable (rare): fall back to app-private storage
            // rather than losing the sign-in.
            plain
        }
    }

    private fun decrypt(stored: String): String? {
        if (!encrypted()) return stored.takeIf { it.isNotEmpty() }
        return try {
            val raw = Base64.decode(stored, Base64.NO_WRAP)
            if (raw.size <= IV_BYTES) return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, raw, 0, IV_BYTES))
            String(cipher.doFinal(raw, IV_BYTES, raw.size - IV_BYTES), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }
}
