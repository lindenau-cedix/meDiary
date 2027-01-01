package app.mediary.checkin

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** An alarm went off: show the notification for that effect check-in. */
class EffectCheckinAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != EffectCheckinScheduler.ACTION_ALARM) return
        val id = intent.getIntExtra(EffectCheckinScheduler.EXTRA_ID, -1)
        if (id <= 0) return
        EffectCheckinNotifier.show(
            context,
            id,
            intent.getStringExtra(EffectCheckinScheduler.EXTRA_TITLE).orEmpty(),
            intent.getStringExtra(EffectCheckinScheduler.EXTRA_BODY).orEmpty(),
        )
    }
}
