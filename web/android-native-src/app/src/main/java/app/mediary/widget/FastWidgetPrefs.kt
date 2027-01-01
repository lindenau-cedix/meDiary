package app.mediary.widget

import android.content.Context

/**
 * SharedPreferences of the fast widgets: one binding per widget instance.
 *
 * File: `mediary_fast_widgets` (MODE_PRIVATE). The API base and the Cloudflare
 * Access token are shared with the other widgets (see [SampleWidgetPrefs]).
 */
object FastWidgetPrefs {

    private const val FILE = "mediary_fast_widgets"

    /**
     * A fast widget: one substance and the fixed dose that every press logs.
     *
     * [dose] is what the user set when placing the widget; null or blank means
     * "let the server take the dose from DEFAULTS.md".
     */
    data class Binding(
        val substanceId: Long,
        val substanceName: String,
        val dose: String?,
        val colorHex: String?,
        /** `takenAt` of the last press that reached the server, or null. */
        val lastTakenAt: String?,
    )

    private fun open(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun write(ctx: Context, widgetId: Int, b: Binding) {
        open(ctx).edit().apply {
            putLong("$widgetId.substanceId", b.substanceId)
            putString("$widgetId.substanceName", b.substanceName)
            putString("$widgetId.dose", b.dose)
            putString("$widgetId.colorHex", b.colorHex)
            putString("$widgetId.lastTakenAt", b.lastTakenAt)
            apply()
        }
    }

    fun read(ctx: Context, widgetId: Int): Binding? {
        val p = open(ctx)
        val name = p.getString("$widgetId.substanceName", null) ?: return null
        return Binding(
            substanceId = p.getLong("$widgetId.substanceId", 0L),
            substanceName = name,
            dose = p.getString("$widgetId.dose", null),
            colorHex = p.getString("$widgetId.colorHex", null),
            lastTakenAt = p.getString("$widgetId.lastTakenAt", null),
        )
    }

    /** Remembers when the widget last logged an entry, so the tile can show it. */
    fun updateLastTaken(ctx: Context, widgetId: Int, takenAt: String) {
        open(ctx).edit().putString("$widgetId.lastTakenAt", takenAt).apply()
    }

    fun delete(ctx: Context, widgetId: Int) {
        open(ctx).edit()
            .remove("$widgetId.substanceId")
            .remove("$widgetId.substanceName")
            .remove("$widgetId.dose")
            .remove("$widgetId.colorHex")
            .remove("$widgetId.lastTakenAt")
            .apply()
    }
}
