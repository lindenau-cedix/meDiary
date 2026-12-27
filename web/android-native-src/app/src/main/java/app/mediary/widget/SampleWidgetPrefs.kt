package app.mediary.widget

import android.content.Context

/**
 * SharedPreferences schema for the meDiary substance widgets.
 *
 * One binding is stored per widget instance (Android app-widget ID), plus an
 * app-global apiBase key mirrored by the WebView at startup (see
 * `app.mediary.bridge.WidgetBridgePlugin`).
 *
 * File: `mediary_widgets` (MODE_PRIVATE). Resetting app data removes all widget
 * bindings, so the user must add the widgets again afterward.
 */
object SampleWidgetPrefs {

    private const val FILE = "mediary_widgets"
    private const val KEY_API_BASE = "apiBase"

    /**
     * A widget binding: one substance per widget.
     *
     * [defaultDose] is the dose from DEFAULTS.md at the time of the last
     * sync. The dialog refreshes it from the API when it opens and falls
     * back to this value when the server cannot be reached.
     */
    data class Binding(
        val substanceId: Long,
        val substanceName: String,
        val defaultDose: String?,
        val colorHex: String?,
    )

    fun open(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun write(ctx: Context, widgetId: Int, b: Binding) {
        open(ctx).edit().apply {
            putLong("$widgetId.substanceId", b.substanceId)
            putString("$widgetId.substanceName", b.substanceName)
            putString("$widgetId.defaultDose", b.defaultDose)
            putString("$widgetId.colorHex", b.colorHex)
            apply()
        }
    }

    fun read(ctx: Context, widgetId: Int): Binding? {
        val p = open(ctx)
        val name = p.getString("$widgetId.substanceName", null) ?: return null
        return Binding(
            substanceId = p.getLong("$widgetId.substanceId", 0L),
            substanceName = name,
            defaultDose = p.getString("$widgetId.defaultDose", null),
            colorHex = p.getString("$widgetId.colorHex", null),
        )
    }

    /** Stores a freshly fetched DEFAULTS.md dose for the widget's substance. */
    fun updateDefaultDose(ctx: Context, widgetId: Int, defaultDose: String?) {
        open(ctx).edit().putString("$widgetId.defaultDose", defaultDose).apply()
    }

    fun delete(ctx: Context, widgetId: Int) {
        open(ctx).edit()
            .remove("$widgetId.substanceId")
            .remove("$widgetId.substanceName")
            .remove("$widgetId.defaultDose")
            .remove("$widgetId.colorHex")
            .apply()
    }

    /** API base URL, set by the WebView via `WidgetBridgePlugin.setApiBase`. */
    fun apiBase(ctx: Context): String? =
        open(ctx).getString(KEY_API_BASE, null)?.takeIf { it.isNotBlank() }

    fun setApiBase(ctx: Context, url: String) {
        val normalized = url.trim().trimEnd('/')
        open(ctx).edit().putString(KEY_API_BASE, normalized).apply()
    }
}
