package uz.smartalarm.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import uz.smartalarm.app.data.AlarmStorage

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val serviceIntent = Intent(context, AlarmService::class.java).apply {
            putExtras(intent)
        }
        ContextCompat.startForegroundService(context, serviceIntent)

        // Keyingi kun uchun qayta rejalashtirish
        val id = intent.getLongExtra("ALARM_ID", -1L)
        AlarmStorage.load(context)
            .firstOrNull { it.id == id && it.enabled }
            ?.let { AlarmScheduler.schedule(context, it) }
    }
}
