package dev.mydiary

import java.util.Locale

// Android applies the per-app locale to the process default as well as to resources.
internal val english: Boolean get() = Locale.getDefault().language == "en"
internal val diaryLocale: Locale get() = if (english) Locale.ENGLISH else Locale.forLanguageTag("ru")
internal fun tr(ru: String, en: String): String = if (english) en else ru
