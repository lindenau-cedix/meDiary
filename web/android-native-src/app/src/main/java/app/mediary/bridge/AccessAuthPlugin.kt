package app.mediary.bridge

import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import app.mediary.auth.AccessAuth
import app.mediary.widget.SampleWidgetPrefs
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import java.security.SecureRandom

/**
 * `AccessAuth` — Cloudflare Access sign-in for the Android app.
 *
 * `login()` opens the server's handoff address in a Custom Tab (a real
 * browser, so every identity provider works). After the user signs in,
 * Cloudflare sends them back to `mediary://access-callback`, the system
 * delivers that intent to the running activity, and the plugin stores the
 * token. The pending call then resolves with the new status.
 */
@CapacitorPlugin(name = "AccessAuth")
class AccessAuthPlugin : Plugin() {

    private var pendingCall: PluginCall? = null
    private var pendingState: String? = null
    private var browserOpen: Boolean = false

    @PluginMethod
    fun status(call: PluginCall) {
        call.resolve(status())
    }

    private fun status(): JSObject {
        val source = AccessAuth.statusJson(context)
        val out = JSObject()
        val keys = source.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            out.put(key, source.opt(key))
        }
        return out
    }

    @PluginMethod
    fun login(call: PluginCall) {
        val apiBase = (call.getString("apiBase") ?: SampleWidgetPrefs.apiBase(context))
            ?.trim()?.trimEnd('/')
        if (apiBase.isNullOrBlank()) {
            call.reject("no-api-base", "Set the server address first")
            return
        }
        val activity = activity
        if (activity == null) {
            call.reject("no-activity", "The app is not in the foreground")
            return
        }
        pendingCall?.reject("superseded", "Another sign-in was started")
        val state = newState()
        pendingCall = call
        pendingState = state
        browserOpen = true

        val url = Uri.parse(AccessAuth.loginUrl(apiBase, state))
        try {
            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(activity, url)
        } catch (_: Exception) {
            try {
                activity.startActivity(Intent(Intent.ACTION_VIEW, url))
            } catch (e: Exception) {
                failPending("no-browser", e.message ?: "No browser available")
            }
        }
    }

    @PluginMethod
    fun logout(call: PluginCall) {
        val apiBase = SampleWidgetPrefs.apiBase(context)
        AccessAuth.clear(context)
        AccessAuth.removeFromWebView(apiBase)
        call.resolve()
    }

    override fun handleOnNewIntent(intent: Intent) {
        val data = intent.data ?: return
        val token = AccessAuth.handleCallback(context, data.toString(), pendingState) ?: return
        AccessAuth.mirrorToWebView(context, SampleWidgetPrefs.apiBase(context))
        val call = pendingCall
        pendingCall = null
        pendingState = null
        browserOpen = false
        call?.resolve(status().put("token", token.jwt))
    }

    /**
     * The browser came back without the callback (the user closed the tab):
     * the pending sign-in is cancelled. A deep link is delivered before
     * `onResume`, so the short delay only matters for the no-callback case.
     */
    override fun handleOnResume() {
        if (pendingCall == null || !browserOpen) return
        browserOpen = false
        val decor = activity?.window?.decorView ?: return
        decor.postDelayed({ failPending("cancelled", "Sign-in was cancelled") }, 600L)
    }

    override fun handleOnDestroy() {
        failPending("cancelled", "The app was closed")
        super.handleOnDestroy()
    }

    private fun failPending(code: String, message: String) {
        val call = pendingCall ?: return
        pendingCall = null
        pendingState = null
        browserOpen = false
        call.reject(code, message)
    }

    private fun newState(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
