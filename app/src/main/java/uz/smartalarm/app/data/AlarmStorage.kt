package uz.smartalarm.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object AlarmStorage {
    private const val PREFS = "smart_alarm_prefs"
    private const val KEY = "alarms_json"

    fun load(context: Context): MutableList<AlarmItem> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return mutableListOf(
                AlarmItem(1L, 6, 30, "Ertalabki uygʻonish", false, "math", "Televizor", 2),
                AlarmItem(2L, 7, 15, "Ishga tayyorgarlik", false, "math", "Kitob", 2)
            )
        val arr = JSONArray(raw)
        val list = mutableListOf<AlarmItem>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                AlarmItem(
                    id = o.getLong("id"),
                    hour = o.getInt("hour"),
                    minute = o.getInt("minute"),
                    label = o.optString("label", "Budilnik"),
                    enabled = o.optBoolean("enabled", true),
                    missionType = o.optString("missionType", "photo"),
                    objectName = o.optString("objectName", "Televizor"),
                    mathCount = o.optInt("mathCount", 2),
                    customAudioPath = o.optString("customAudioPath", ""),
                    customAudioName = o.optString("customAudioName", ""),
                    photoPath = o.optString("photoPath", "")
                )
            )
        }
        return list
    }

    fun save(context: Context, list: List<AlarmItem>) {
        val arr = JSONArray()
        for (a in list) {
            val o = JSONObject().apply {
                put("id", a.id)
                put("hour", a.hour)
                put("minute", a.minute)
                put("label", a.label)
                put("enabled", a.enabled)
                put("missionType", a.missionType)
                put("objectName", a.objectName)
                put("mathCount", a.mathCount)
                put("customAudioPath", a.customAudioPath)
                put("customAudioName", a.customAudioName)
                put("photoPath", a.photoPath)
            }
            arr.put(o)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, arr.toString())
            .apply()
    }
}
