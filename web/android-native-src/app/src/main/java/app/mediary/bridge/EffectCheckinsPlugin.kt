package app.mediary.bridge

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import app.mediary.checkin.EffectCheckinScheduler
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import com.getcapacitor.annotation.Permission
import com.getcapacitor.annotation.PermissionCallback

/**
 * `EffectCheckins` — local notifications for the effect check-ins.
 *
 * The web app asks the server for the pending reminders and hands the list
 * to `sync`; the native side keeps one alarm per reminder. `cancel` drops
 * one, `requestPermission` asks for the notification permission (Android 13+).
 */
@CapacitorPlugin(
    name = "EffectCheckins",
    permissions = [Permission(strings = [Manifest.permission.POST_NOTIFICATIONS], alias = EffectCheckinsPlugin.NOTIFICATIONS)],
)
class EffectCheckinsPlugin : Plugin() {

    @PluginMethod
    fun sync(call: PluginCall) {
        val items = call.getArray("items")
        val reminders = if (items == null) {
            emptyList()
        } else {
            (0 until items.length()).mapNotNull { i ->
                val item = items.optJSONObject(i) ?: return@mapNotNull null
                EffectCheckinScheduler.Reminder(
                    id = item.optInt("id"),
                    dueAt = item.optString("dueAt"),
                    title = item.optString("title"),
                    body = item.optString("body"),
                )
            }
        }
        EffectCheckinScheduler.sync(context, reminders)
        call.resolve(JSObject().put("scheduled", reminders.count { it.id > 0 && it.dueAt.isNotBlank() }))
    }

    @PluginMethod
    fun cancel(call: PluginCall) {
        val id = call.getInt("id")
        if (id == null || id <= 0) {
            call.reject("id is required")
            return
        }
        EffectCheckinScheduler.cancel(context, id)
        call.resolve()
    }

    @PluginMethod
    fun requestPermission(call: PluginCall) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || granted()) {
            call.resolve(JSObject().put("granted", true))
            return
        }
        requestPermissionForAlias(NOTIFICATIONS, call, "permissionCallback")
    }

    @PermissionCallback
    private fun permissionCallback(call: PluginCall) {
        call.resolve(JSObject().put("granted", granted()))
    }

    private fun granted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    companion object {
        const val NOTIFICATIONS = "notifications"
    }
}
