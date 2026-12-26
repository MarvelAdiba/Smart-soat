package uz.smartalarm.app.alarm

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.io.File
import androidx.core.app.NotificationCompat
import uz.smartalarm.app.AlarmRingActivity

class AlarmService : Service() {
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var isStoppingVerified = false

    companion object {
        const val CHANNEL_ID = "smart_alarm_channel_v2"
        const val NOTIF_ID = 1001
        const val ACTION_STOP = "uz.smartalarm.app.ACTION_STOP"
        const val EXTRA_MISSION_COMPLETED = "MISSION_COMPLETED"

        private const val RING_PREFS = "active_ring_prefs"
        private const val KEY_IS_RINGING = "is_ringing"

        fun isRinging(context: Context): Boolean =
            context.getSharedPreferences(RING_PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_IS_RINGING, false)

        fun saveRingingState(
            context: Context,
            timeStr: String,
            label: String,
            missionType: String,
            objectName: String,
            mathCount: Int,
            customAudioPath: String,
            photoPath: String
        ) {
            context.getSharedPreferences(RING_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_IS_RINGING, true)
                .putString("ALARM_TIME", timeStr)
                .putString("ALARM_LABEL", label)
                .putString("MISSION_TYPE", missionType)
                .putString("OBJECT_NAME", objectName)
                .putInt("MATH_COUNT", mathCount)
                .putString("CUSTOM_AUDIO_PATH", customAudioPath)
                .putString("PHOTO_PATH", photoPath)
                .apply()
        }

        fun clearRingingState(context: Context) {
            context.getSharedPreferences(RING_PREFS, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply()
        }

        fun buildResumeIntent(context: Context): Intent {
            val sp = context.getSharedPreferences(RING_PREFS, Context.MODE_PRIVATE)
            return Intent(context, AlarmService::class.java).apply {
                putExtra("ALARM_TIME", sp.getString("ALARM_TIME", "07:00"))
                putExtra("ALARM_LABEL", sp.getString("ALARM_LABEL", "Budilnik"))
                putExtra("MISSION_TYPE", sp.getString("MISSION_TYPE", "photo"))
                putExtra("OBJECT_NAME", sp.getString("OBJECT_NAME", "Televizor"))
                putExtra("MATH_COUNT", sp.getInt("MATH_COUNT", 2))
                putExtra("CUSTOM_AUDIO_PATH", sp.getString("CUSTOM_AUDIO_PATH", ""))
                putExtra("PHOTO_PATH", sp.getString("PHOTO_PATH", ""))
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Faqat rasm yoki matematika misoli bajarilgandan keyin toʻxtatiladi!
        if (intent?.action == ACTION_STOP && intent.getBooleanExtra(EXTRA_MISSION_COMPLETED, false)) {
            isStoppingVerified = true
            clearRingingState(this)
            stopAlarmAndSelf()
            return START_NOT_STICKY
        }

        val sp = getSharedPreferences(RING_PREFS, Context.MODE_PRIVATE)
        val timeStr = intent?.getStringExtra("ALARM_TIME") ?: sp.getString("ALARM_TIME", "07:00") ?: "07:00"
        val label = intent?.getStringExtra("ALARM_LABEL") ?: sp.getString("ALARM_LABEL", "Budilnik") ?: "Budilnik"
        val missionType = intent?.getStringExtra("MISSION_TYPE") ?: sp.getString("MISSION_TYPE", "photo") ?: "photo"
        val objectName = intent?.getStringExtra("OBJECT_NAME") ?: sp.getString("OBJECT_NAME", "Televizor") ?: "Televizor"
        val mathCount = intent?.getIntExtra("MATH_COUNT", sp.getInt("MATH_COUNT", 2)) ?: 2
        val customAudioPath = intent?.getStringExtra("CUSTOM_AUDIO_PATH") ?: sp.getString("CUSTOM_AUDIO_PATH", "") ?: ""

        val photoPath = intent?.getStringExtra("PHOTO_PATH") ?: sp.getString("PHOTO_PATH", "") ?: ""
        saveRingingState(this, timeStr, label, missionType, objectName, mathCount, customAudioPath, photoPath)
        createNotificationChannel()

        val ringIntent = Intent(this, AlarmRingActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("ALARM_TIME", timeStr)
            putExtra("ALARM_LABEL", label)
            putExtra("MISSION_TYPE", missionType)
            putExtra("OBJECT_NAME", objectName)
            putExtra("MATH_COUNT", mathCount)
            putExtra("PHOTO_PATH", photoPath)
        }

        val fullScreenPi = PendingIntent.getActivity(
            this,
            0,
            ringIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bodyText = if (missionType == "photo") {
            "Oʻchirish uchun tanlangan narsani rasmga oling"
        } else {
            "Oʻchirish uchun $mathCount ta 3 xonali misolni yeching"
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("⏰ $timeStr — $label")
            .setContentText(bodyText)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPi, true)
            .setContentIntent(fullScreenPi)
            .build()

        startForeground(NOTIF_ID, notification)
        if (mediaPlayer == null || mediaPlayer?.isPlaying != true) {
            startSoundAndVibration(customAudioPath)
        }

        try {
            startActivity(ringIntent)
        } catch (_: Exception) {}

        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Foydalanuvchi ilovani roʻyxatdan surib yopsa ham budilnik toʻxtamaydi — 1 soniyada qayta ishga tushadi!
        if (!isStoppingVerified && isRinging(this)) {
            val restartIntent = buildResumeIntent(this)
            val pi = PendingIntent.getService(
                this,
                991,
                restartIntent,
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
            )
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 1000L, pi)
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun startSoundAndVibration(customAudioPath: String = "") {
        try {
            mediaPlayer?.release()
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val mp = MediaPlayer().apply { setAudioAttributes(attrs) }
            val customFile = if (customAudioPath.isNotEmpty()) File(customAudioPath) else null
            if (customFile != null && customFile.exists()) {
                mp.setDataSource(customFile.absolutePath)
            } else {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                mp.setDataSource(this@AlarmService, uri)
            }
            mp.isLooping = true
            mp.prepare()
            mp.start()
            mediaPlayer = mp
        } catch (_: Exception) {
            try {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                mediaPlayer = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(this@AlarmService, uri)
                    isLooping = true
                    prepare()
                    start()
                }
            } catch (_: Exception) {}
        }

        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        val pattern = longArrayOf(0, 600, 300, 600)
        vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
    }

    private fun stopAlarmAndSelf() {
        try { mediaPlayer?.stop() } catch (_: Exception) {}
        mediaPlayer?.release()
        mediaPlayer = null
        vibrator?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Budilnik signali",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Ekran oʻchiq yoki ilova yopiq boʻlganda ham jiringlaydigan budilnik"
            enableVibration(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
            // Ovozni MediaPlayer chaladi, aks holda ikki ovoz ustma-ust tushadi
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        try { mediaPlayer?.stop() } catch (_: Exception) {}
        mediaPlayer?.release()
        vibrator?.cancel()
        // Agar missiya bajarilmagan boʻlsa, tizim oʻldirsa ham qayta tiklash
        if (!isStoppingVerified && isRinging(this)) {
            val restartIntent = buildResumeIntent(this)
            try { startForegroundService(restartIntent) } catch (_: Exception) {}
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
