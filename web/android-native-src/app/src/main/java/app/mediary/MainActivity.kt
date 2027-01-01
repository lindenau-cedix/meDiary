package app.mediary

import android.os.Bundle
import app.mediary.bridge.AccessAuthPlugin
import app.mediary.bridge.EffectCheckinsPlugin
import app.mediary.bridge.MediaryHttpPlugin
import app.mediary.bridge.WidgetBridgePlugin
import com.getcapacitor.BridgeActivity

/**
 * App entry point.
 *
 * Capacitor registers the plugins listed in `capacitor.plugins.json`, and
 * that list is generated from the packages in `node_modules`. The plugins
 * that live in this app's own sources (widget bridge, Cloudflare Access
 * sign-in, native HTTP) are not in it and have to be added here.
 */
class MainActivity : BridgeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        registerPlugin(WidgetBridgePlugin::class.java)
        registerPlugin(AccessAuthPlugin::class.java)
        registerPlugin(MediaryHttpPlugin::class.java)
        registerPlugin(EffectCheckinsPlugin::class.java)
        super.onCreate(savedInstanceState)
    }
}
