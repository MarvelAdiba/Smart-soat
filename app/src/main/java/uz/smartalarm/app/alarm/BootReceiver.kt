package uz.smartalarm.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import uz.smartalarm.app.data.AlarmStorage

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            AlarmStorage.load(context)
                .filter { it.enabled }
                .forEach { AlarmScheduler.schedule(context, it) }

            if (AlarmService.isRinging(context)) {
                ContextCompat.startForegroundService(context, AlarmService.buildResumeIntent(context))
            }
        }
    }
}
