package uz.smartalarm.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.app.AlarmManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.OpenableColumns
import android.provider.Settings
import java.io.File
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.TextView
import android.widget.TimePicker
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.switchmaterial.SwitchMaterial
import uz.smartalarm.app.alarm.AlarmScheduler
import uz.smartalarm.app.alarm.AlarmService
import uz.smartalarm.app.data.AlarmItem
import uz.smartalarm.app.data.AlarmStorage

class MainActivity : AppCompatActivity() {
    private lateinit var rvAlarms: RecyclerView
    private lateinit var tvEmpty: TextView
    private lateinit var adapter: AlarmAdapter
    private val alarms = mutableListOf<AlarmItem>()
    private var pendingAudioPath = ""
    private var pendingAudioName = ""
    private var currentTvSelectedMp3: TextView? = null

    private val audioPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val fileName = getDisplayName(uri) ?: "budilnik_musiqa.mp3"
            val destFile = File(filesDir, "alarm_audio_${System.currentTimeMillis()}.mp3")
            try {
                contentResolver.openInputStream(uri)?.use { input ->
                    destFile.outputStream().use { output -> input.copyTo(output) }
                }
                pendingAudioPath = destFile.absolutePath
                pendingAudioName = fileName
                currentTvSelectedMp3?.text = "🎵 Tanlangan: $fileName"
                Toast.makeText(this, "MP3 saqlandi: $fileName", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(this, "MP3 faylni nusxalab boʻlmadi", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private var pendingPhotoPath = ""
    private var currentIvRef: android.widget.ImageView? = null

    private val refCameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap: android.graphics.Bitmap? ->
        if (bitmap != null) {
            val file = File(filesDir, "ref_${System.currentTimeMillis()}.jpg")
            file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, it) }
            pendingPhotoPath = file.absolutePath
            currentIvRef?.setImageBitmap(bitmap)
            currentIvRef?.visibility = View.VISIBLE
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    private fun getDisplayName(uri: Uri): String? {
        var name: String? = null
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) name = c.getString(0)
        }
        return name
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        rvAlarms = findViewById(R.id.rvAlarms)
        tvEmpty = findViewById(R.id.tvEmpty)

        alarms.addAll(AlarmStorage.load(this))
        adapter = AlarmAdapter(
            items = alarms,
            onToggle = { item, enabled ->
                val idx = alarms.indexOfFirst { it.id == item.id }
                if (idx >= 0) {
                    val updated = item.copy(enabled = enabled)
                    alarms[idx] = updated
                    AlarmStorage.save(this, alarms)
                    if (enabled) {
                        AlarmScheduler.schedule(this, updated)
                        Toast.makeText(this, "${updated.formattedTime()} ga budilnik yoqildi", Toast.LENGTH_SHORT).show()
                    } else {
                        AlarmScheduler.cancel(this, updated.id)
                        Toast.makeText(this, "${updated.formattedTime()} oʻchirildi", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDelete = { item ->
                AlarmScheduler.cancel(this, item.id)
                alarms.removeAll { it.id == item.id }
                AlarmStorage.save(this, alarms)
                refreshList()
            }
        )

        rvAlarms.layoutManager = LinearLayoutManager(this)
        rvAlarms.adapter = adapter

        findViewById<Button>(R.id.btnAddAlarm).setOnClickListener { showAddDialog() }
        findViewById<Button>(R.id.btnTestAlarm).setOnClickListener { testFirstAlarm() }

        requestNeededPermissions()
        alarms.filter { it.enabled }.forEach { AlarmScheduler.schedule(this, it) }
        AlarmStorage.save(this, alarms)
        refreshList()
    }

    private fun requestNeededPermissions() {
        val list = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            list.add(Manifest.permission.CAMERA)
        }
        if (list.isNotEmpty()) {
            permissionLauncher.launch(list.toTypedArray())
        }
        // Ekran oʻchiq boʻlganda ham tizim budilnikni toʻxtatmasligi uchun batareya cheklovini olib tashlash
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            try {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:$packageName")
                    }
                )
            } catch (_: Exception) {}
        }
        // Android 14+ da qulflangan ekranda ochilish ruxsati
        if (Build.VERSION.SDK_INT >= 34) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
            if (!nm.canUseFullScreenIntent()) {
                try {
                    startActivity(
                        Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                            .setData(Uri.parse("package:$packageName"))
                    )
                } catch (_: Exception) {}
            }
        }
        // Android 12+ da aniq vaqtli budilnik (Exact Alarm) ruxsati
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = getSystemService(ALARM_SERVICE) as AlarmManager
            if (!am.canScheduleExactAlarms()) {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                } catch (_: Exception) {}
            }
        }
    }

    private fun refreshList() {
        alarms.sortBy { it.hour * 60 + it.minute }
        adapter.notifyDataSetChanged()
        tvEmpty.visibility = if (alarms.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showAddDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_add_alarm, null)
        val timePicker = view.findViewById<TimePicker>(R.id.timePicker).apply { setIs24HourView(true) }
        val etLabel = view.findViewById<EditText>(R.id.etLabel)
        val rgMission = view.findViewById<RadioGroup>(R.id.rgMission)
        val rbPhoto = view.findViewById<RadioButton>(R.id.rbPhoto)
        val layoutRef = view.findViewById<View>(R.id.layoutRef)
        pendingPhotoPath = ""
        currentIvRef = view.findViewById(R.id.ivRef)
        view.findViewById<Button>(R.id.btnRefPhoto).setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                refCameraLauncher.launch(null)
            } else {
                permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
            }
        }
        val spMathCount = view.findViewById<Spinner>(R.id.spMathCount)
        val btnPickMp3 = view.findViewById<Button>(R.id.btnPickMp3)
        val tvSelectedMp3 = view.findViewById<TextView>(R.id.tvSelectedMp3)
        pendingAudioPath = ""
        pendingAudioName = ""
        currentTvSelectedMp3 = tvSelectedMp3
        btnPickMp3.setOnClickListener { audioPickerLauncher.launch(arrayOf("audio/*")) }

        spMathCount.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            arrayOf("1 ta misol (yengil)", "2 ta misol (oʻrtacha)", "3 ta misol (qiyin)")
        )
        spMathCount.setSelection(1)

        rgMission.setOnCheckedChangeListener { _, checkedId ->
            if (checkedId == R.id.rbPhoto) {
                layoutRef.visibility = View.VISIBLE
                spMathCount.visibility = View.GONE
            } else {
                layoutRef.visibility = View.GONE
                spMathCount.visibility = View.VISIBLE
            }
        }

        fun saveAlarm() {
            val item = AlarmItem(
                id = System.currentTimeMillis(),
                hour = timePicker.hour,
                minute = timePicker.minute,
                label = etLabel.text.toString().trim().ifEmpty { "Budilnik" },
                enabled = true,
                missionType = if (rbPhoto.isChecked) "photo" else "math",
                objectName = "",
                mathCount = spMathCount.selectedItemPosition + 1,
                customAudioPath = pendingAudioPath,
                customAudioName = pendingAudioName,
                photoPath = if (rbPhoto.isChecked) pendingPhotoPath else ""
            )
            alarms.add(item)
            AlarmStorage.save(this, alarms)
            AlarmScheduler.schedule(this, item)
            refreshList()
            Toast.makeText(this, "${item.formattedTime()} ga saqlandi", Toast.LENGTH_SHORT).show()
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Yangi budilnik")
            .setView(view)
            .setNegativeButton("Bekor qilish", null)
            .setPositiveButton("Saqlash", null)
            .create()

        // Rasm olinmagan boʻlsa oyna yopilmaydi
        dialog.setOnShowListener {
            val save = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            save.setOnClickListener {
                if (rbPhoto.isChecked && pendingPhotoPath.isEmpty()) {
                    Toast.makeText(this, "Avval narsani rasmga oling", Toast.LENGTH_SHORT).show()
                } else {
                    saveAlarm()
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun testFirstAlarm() {
        val sample = alarms.firstOrNull { it.enabled } ?: alarms.firstOrNull()
            ?: AlarmItem(999L, 7, 0, "Sinov budilnigi", true, "math", "", 2)
        val i = Intent(this, AlarmService::class.java).apply {
            putExtra("ALARM_TIME", sample.formattedTime())
            putExtra("ALARM_LABEL", sample.label)
            putExtra("MISSION_TYPE", sample.missionType)
            putExtra("OBJECT_NAME", sample.objectName)
            putExtra("MATH_COUNT", sample.mathCount)
            putExtra("CUSTOM_AUDIO_PATH", sample.customAudioPath)
            putExtra("PHOTO_PATH", sample.photoPath)
        }
        ContextCompat.startForegroundService(this, i)
    }
}

class AlarmAdapter(
    private val items: List<AlarmItem>,
    private val onToggle: (AlarmItem, Boolean) -> Unit,
    private val onDelete: (AlarmItem) -> Unit
) : RecyclerView.Adapter<AlarmAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvTime: TextView = v.findViewById(R.id.tvTime)
        val tvLabel: TextView = v.findViewById(R.id.tvLabel)
        val tvMission: TextView = v.findViewById(R.id.tvMission)
        val swEnabled: SwitchMaterial = v.findViewById(R.id.swEnabled)
        val btnDelete: Button = v.findViewById(R.id.btnDelete)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_alarm, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.tvTime.text = item.formattedTime()
        holder.tvLabel.text = item.label
        val missionStr = if (item.missionType == "photo") {
            if (item.photoPath.isNotEmpty()) "📷 Rasm orqali" else "📷 Rasm yoʻq: matematika beriladi"
        } else {
            "🧮 ${item.mathCount} ta 3 xonali misol"
        }
        holder.tvMission.text = if (item.customAudioName.isNotEmpty()) {
            "$missionStr  •  🎵 ${item.customAudioName}"
        } else {
            missionStr
        }
        holder.swEnabled.setOnCheckedChangeListener(null)
        holder.swEnabled.isChecked = item.enabled
        holder.swEnabled.setOnCheckedChangeListener { _, isChecked -> onToggle(item, isChecked) }
        holder.btnDelete.setOnClickListener { onDelete(item) }
    }

    override fun getItemCount(): Int = items.size
}
