package uz.smartalarm.app

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import uz.smartalarm.app.alarm.AlarmService
import kotlin.random.Random

class AlarmRingActivity : AppCompatActivity() {

    private var missionType = "photo"
    private var targetObjectName = "Televizor"
    private var mathTotal = 2
    private var mathDone = 0
    private var missionCompleted = false
    private var currentSum = 0
    private var cameraOpen = false
    private var failedPhotos = 0
    private var referencePath = ""

    private lateinit var ivPreview: ImageView
    private lateinit var tvPhotoStatus: TextView

    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        cameraOpen = false
        if (bitmap != null) {
            ivPreview.setImageBitmap(bitmap)
            analyzePhotoOffline(bitmap)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLockScreenDisplay()
        setContentView(R.layout.activity_alarm_ring)

        // Android 13/14+ da ham Orqaga qaytish tugmasini bloklash
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Missiya bajarilmaguncha yopilmaydi
            }
        })

        val timeStr = intent.getStringExtra("ALARM_TIME") ?: "07:00"
        val label = intent.getStringExtra("ALARM_LABEL") ?: "Budilnik"
        missionType = intent.getStringExtra("MISSION_TYPE") ?: "photo"
        targetObjectName = intent.getStringExtra("OBJECT_NAME") ?: "Televizor"
        mathTotal = intent.getIntExtra("MATH_COUNT", 2)
        referencePath = intent.getStringExtra("PHOTO_PATH") ?: ""

        findViewById<TextView>(R.id.tvRingTime).text = timeStr
        findViewById<TextView>(R.id.tvRingLabel).text = label

        if (missionType == "math" || !java.io.File(referencePath).exists()) {
            setupMathMission()
        } else {
            setupPhotoMission()
        }
    }

    private fun enableLockScreenDisplay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            km.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
    }

    private fun setupMathMission() {
        findViewById<LinearLayout>(R.id.layoutMath).visibility = View.VISIBLE
        findViewById<LinearLayout>(R.id.layoutPhoto).visibility = View.GONE

        val tvProgress = findViewById<TextView>(R.id.tvMathProgress)
        val tvQuestion = findViewById<TextView>(R.id.tvMathQuestion)
        val etAnswer = findViewById<EditText>(R.id.etMathAnswer)
        val btnCheck = findViewById<Button>(R.id.btnCheckMath)
        val tvFeedback = findViewById<TextView>(R.id.tvMathFeedback)

        fun nextQuestion() {
            val a = Random.nextInt(100, 900)
            val b = Random.nextInt(100, 900)
            currentSum = a + b
            tvProgress.text = "${mathDone + 1} / $mathTotal misol"
            tvQuestion.text = "$a + $b = ?"
            etAnswer.setText("")
            tvFeedback.text = ""
        }

        nextQuestion()

        btnCheck.setOnClickListener {
            val ans = etAnswer.text.toString().trim().toIntOrNull()
            if (ans == currentSum) {
                mathDone++
                if (mathDone >= mathTotal) {
                    stopAlarmAndFinish()
                } else {
                    nextQuestion()
                }
            } else {
                tvFeedback.text = "Notoʻgʻri! Qayta hisoblab koʻring."
                etAnswer.setText("")
            }
        }
    }

    private fun setupPhotoMission() {
        findViewById<LinearLayout>(R.id.layoutPhoto).visibility = View.VISIBLE
        findViewById<LinearLayout>(R.id.layoutMath).visibility = View.GONE

        ivPreview = findViewById(R.id.ivPreview)
        tvPhotoStatus = findViewById(R.id.tvPhotoStatus)

        findViewById<TextView>(R.id.tvTargetObject).text = "Shu narsani rasmga oling"
        ivPreview.setImageBitmap(android.graphics.BitmapFactory.decodeFile(referencePath))
        findViewById<Button>(R.id.btnTakePhoto).setOnClickListener {
            if (checkSelfPermission(android.Manifest.permission.CAMERA) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                setupMathMission()
            } else {
                cameraOpen = true
                try {
                    cameraLauncher.launch(null)
                } catch (_: Exception) {
                    cameraOpen = false
                    setupMathMission()
                }
            }
        }
    }

    private fun analyzePhotoOffline(bitmap: Bitmap) {
        tvPhotoStatus.text = "Oflayn tekshirilmoqda..."
        Thread {
            val score = try {
                PhotoMatcher.similarity(this, referencePath, bitmap)
            } catch (_: Throwable) {
                null
            }
            runOnUiThread {
                when {
                    score == null -> photoFailed("Rasmni tekshirib boʻlmadi. Qayta urinib koʻring.")
                    score >= PhotoMatcher.THRESHOLD -> stopAlarmAndFinish()
                    else -> photoFailed(
                        "Mos kelmadi (${(score * 100).toInt()}%). Oʻsha narsani oʻsha tomondan oling."
                    )
                }
            }
        }.start()
    }

    // Telefon oʻchirib boʻlmas holga tushmasligi uchun: 5 marta mos kelmasa, 3 ta misol
    private fun photoFailed(message: String) {
        failedPhotos++
        if (failedPhotos >= 5) {
            mathTotal = 3
            setupMathMission()
        } else {
            tvPhotoStatus.text = message
        }
    }

    private fun stopAlarmAndFinish() {
        missionCompleted = true
        val stopIntent = Intent(this, AlarmService::class.java).apply {
            action = AlarmService.ACTION_STOP
            putExtra(AlarmService.EXTRA_MISSION_COMPLETED, true)
        }
        startService(stopIntent)
        finish()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Uy (Home) yoki boshqa ilovaga oʻtganda ham budilnik jiringlashda davom etadi
        if (!missionCompleted && !cameraOpen && AlarmService.isRinging(this)) {
            startForegroundService(AlarmService.buildResumeIntent(this))
        }
    }

    @Suppress("MissingSuperCall")
    override fun onBackPressed() {
        // Миссия бажарилмагунча ортга қайтиш блокланган
    }
}
