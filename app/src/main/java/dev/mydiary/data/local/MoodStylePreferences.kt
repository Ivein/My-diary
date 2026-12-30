package dev.mydiary.data.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.mydiary.domain.model.PageStyle
import javax.inject.Inject

class MoodStylePreferences @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    fun newPageStyle() = PageStyle(sticker = if (prefs.getBoolean(KEY, false)) "calm" else null)

    fun select(cats: Boolean) {
        prefs.edit().putBoolean(KEY, cats).apply()
    }

    companion object {
        const val KEY = "catMoods"
    }
}
