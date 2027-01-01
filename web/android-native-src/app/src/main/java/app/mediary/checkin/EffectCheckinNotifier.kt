package app.mediary.checkin

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.mediary.MainActivity
import app.mediary.R

/**
 * The notification of a due effect check-in. Tapping it opens the app on the
 * check-in (`mediary://checkin/<id>`), which the web app picks up as an
 * `appUrlOpen` event.
 */
object EffectCheckinNotifier {

    private const val CHANNEL_ID = "effect_checkins"

    fun show(context: Context, id: Int, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            // Without the permission the reminder only shows inside the app.
            return
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.checkin_channel_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply { description = context.getString(R.string.checkin_channel_description) },
            )
        }

        val open = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("mediary://checkin/$id"),
            context,
            MainActivity::class.java,
        ).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP }
        val contentIntent = PendingIntent.getActivity(
            context,
            id,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(context.getString(R.string.checkin_notification_title, title))
            .setContentText(context.getString(R.string.checkin_notification_text))
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    listOf(body, context.getString(R.string.checkin_notification_text)).filter { it.isNotBlank() }.joinToString("\n"),
                ),
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()
        manager.notify(id, notification)
    }
}
