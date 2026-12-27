package app.mediary.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.mediary.R

/**
 * Provider for the 1×1 meDiary home-screen widgets — one widget per substance.
 *
 * Each instance has a `Binding` stored in `SampleWidgetPrefs`. Tapping it
 * opens [IntakeDialogActivity], which asks for date/time and dosage and
 * creates the intake.
 *
 * `updatePeriodMillis` is 0 (see `sample_widget_info.xml`), so the widget
 * renders only when needed (configuration changes or onUpdate after re-adding).
 */
class SampleWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { id -> updateAppWidget(context, appWidgetManager, id) }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { SampleWidgetPrefs.delete(context, it) }
    }

    companion object {
        /**
         * Sets the RemoteViews for one widget instance. If no binding exists
         * (for example, because the user canceled the add wizard with Back),
         * an empty tile is rendered and tapping it reopens the configuration
         * activity.
         */
        fun updateAppWidget(
            context: Context,
            mgr: AppWidgetManager,
            widgetId: Int,
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_sample)
            val binding = SampleWidgetPrefs.read(context, widgetId)

            if (binding == null) {
                views.setTextViewText(R.id.widget_substance, "+")
                views.setTextViewText(R.id.widget_amount, "")
                views.setInt(R.id.widget_root, "setBackgroundColor", fallbackColor(context))
                val i = Intent(context, SampleWidgetConfigActivity::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(
                        context, widgetId, i,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            } else {
                views.setTextViewText(R.id.widget_substance, binding.substanceName)
                views.setTextViewText(R.id.widget_amount, binding.defaultDose.orEmpty())
                val bg = parseColor(binding.colorHex) ?: fallbackColor(context)
                views.setInt(R.id.widget_root, "setBackgroundColor", bg)
                val tap = Intent(context, IntakeDialogActivity::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(
                        context, widgetId, tap,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            }
            mgr.updateAppWidget(widgetId, views)
        }

        /** Redraws all instances, for example after an API base update. */
        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, SampleWidgetProvider::class.java))
            ids.forEach { updateAppWidget(context, mgr, it) }
        }

        /** Used when the substance has no color of its own. */
        fun fallbackColor(ctx: Context): Int = ctx.getColor(R.color.widget_slot_now)

        private fun parseColor(hex: String?): Int? = hex?.let {
            try { android.graphics.Color.parseColor(it) } catch (_: IllegalArgumentException) { null }
        }
    }
}
