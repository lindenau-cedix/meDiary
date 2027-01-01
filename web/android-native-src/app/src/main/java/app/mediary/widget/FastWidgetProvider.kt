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
 * Provider for the 1×1 "meDiary Fast" widgets.
 *
 * One widget per substance with one fixed dose: every press logs that dose
 * right now — no dialog — through [FastWidgetReceiver]. The tile shows the
 * substance, the dose and the time of the last press.
 */
class FastWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { id -> updateAppWidget(context, appWidgetManager, id) }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { FastWidgetPrefs.delete(context, it) }
    }

    companion object {
        /** Broadcast of a press on a fast widget. */
        const val ACTION_FAST_ADD = "app.mediary.widget.ACTION_FAST_ADD"

        fun updateAppWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_sample)
            val binding = FastWidgetPrefs.read(context, widgetId)

            if (binding == null) {
                views.setTextViewText(R.id.widget_substance, "+")
                views.setTextViewText(R.id.widget_amount, "")
                views.setInt(R.id.widget_root, "setBackgroundColor", SampleWidgetProvider.fallbackColor(context))
                val config = Intent(context, FastWidgetConfigActivity::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(
                        context, widgetId, config,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            } else {
                views.setTextViewText(R.id.widget_substance, binding.substanceName)
                views.setTextViewText(
                    R.id.widget_amount,
                    IntakeDraft.fastTileLine(
                        binding.dose,
                        binding.lastTakenAt,
                        context.getString(R.string.widget_toast_default_intake),
                    ),
                )
                val bg = parseColor(binding.colorHex) ?: SampleWidgetProvider.fallbackColor(context)
                views.setInt(R.id.widget_root, "setBackgroundColor", bg)
                val press = Intent(context, FastWidgetReceiver::class.java).apply {
                    action = ACTION_FAST_ADD
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                }
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getBroadcast(
                        context, widgetId, press,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            }
            mgr.updateAppWidget(widgetId, views)
        }

        /** Redraws all instances. */
        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, FastWidgetProvider::class.java))
            ids.forEach { updateAppWidget(context, mgr, it) }
        }

        private fun parseColor(hex: String?): Int? = hex?.let {
            try {
                android.graphics.Color.parseColor(it)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}
