package app.mediary.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import app.mediary.R
import java.util.Calendar

/**
 * What a press on a fast widget does: log the widget's fixed dose right now.
 *
 * No dialog, no date picker — `takenAt` is the moment of the press and the
 * dose is the one set when the widget was placed. The intake is an ordinary
 * one (`POST /api/intakes`), so it shows up in the app like any other.
 * A Toast says what happened; the tile then shows the time of the press.
 */
class FastWidgetReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != FastWidgetProvider.ACTION_FAST_ADD) return
        val widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        val binding = FastWidgetPrefs.read(context, widgetId)
        if (binding == null) {
            toast(context, context.getString(R.string.widget_toast_no_binding))
            return
        }

        // The relay call may take seconds; keep the receiver alive for it.
        val pending = goAsync()
        val app = context.applicationContext
        Thread {
            try {
                val takenAt = IntakeDraft.takenAt(Calendar.getInstance())
                val result = ApiClient.sendIntake(
                    app,
                    binding.substanceId,
                    binding.substanceName,
                    binding.dose,
                    takenAt,
                )
                if (result.ok) {
                    FastWidgetPrefs.updateLastTaken(app, widgetId, takenAt)
                    FastWidgetProvider.updateAppWidget(app, AppWidgetManager.getInstance(app), widgetId)
                    toast(
                        app,
                        app.getString(
                            R.string.widget_toast_success,
                            IntakeDraft.summary(
                                binding.substanceName,
                                binding.dose,
                                takenAt,
                                app.getString(R.string.widget_toast_default_intake),
                            ),
                        ),
                    )
                } else {
                    toast(app, errorText(app, result))
                }
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun errorText(context: Context, result: ApiClient.Result): String = when {
        result.status == 401 -> context.getString(R.string.widget_toast_unauth)
        result.status == 0 && result.message == "no-api-base" -> context.getString(R.string.widget_toast_no_api_base)
        result.status == 0 -> context.getString(R.string.widget_toast_offline)
        else -> context.getString(R.string.widget_toast_unknown, result.message)
    }

    private fun toast(context: Context, text: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        }
    }
}
