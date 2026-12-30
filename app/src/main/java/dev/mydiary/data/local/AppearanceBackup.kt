package dev.mydiary.data.local

import android.content.Context
import org.json.JSONObject

internal class AppearanceBackup(context: Context) {
    private val prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    private val names = listOf("scene", "heading", "feedMode", "paper", "sceneMotion", "size", "spacing", MoodStylePreferences.KEY)

    suspend fun store(db: DiaryDatabase) {
        val data = JSONObject()
        val values = prefs.all
        for (name in names) values[name]?.let { data.put(name, it) }
        val value = data.toString()
        if (db.entries().appearance() != value) db.entries().preferences(PreferenceRow("appearance", value))
    }

    fun apply(data: JSONObject) {
        val editor = prefs.edit()
        names.forEach { editor.remove(it) }
        for (key in names.take(4)) {
            val value = data.optString(key)
            if (value.matches(Regex("[A-Z_]{1,40}"))) editor.putString(key, value)
        }
        editor.putInt("size", data.optInt("size", 17).coerceIn(12, 32))
        editor.putInt("spacing", data.optInt("spacing", 153).coerceIn(100, 240))
        editor.putBoolean("sceneMotion", data.optBoolean("sceneMotion", true))
        editor.putBoolean(MoodStylePreferences.KEY, data.optBoolean(MoodStylePreferences.KEY, false))
        editor.putLong("restored", System.nanoTime()).apply()
    }
}
