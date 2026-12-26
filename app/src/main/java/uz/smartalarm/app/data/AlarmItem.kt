package uz.smartalarm.app.data

data class AlarmItem(
    val id: Long,
    val hour: Int,
    val minute: Int,
    val label: String,
    val enabled: Boolean,
    val missionType: String, // "photo" or "math"
    val objectName: String,
    val mathCount: Int,
    val customAudioPath: String = "",
    val customAudioName: String = "",
    val photoPath: String = ""
) {
    fun formattedTime(): String = String.format("%02d:%02d", hour, minute)
}
