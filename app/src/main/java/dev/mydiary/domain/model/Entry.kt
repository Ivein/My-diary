package dev.mydiary.domain.model

import dev.mydiary.tr

enum class Mood(val emoji: String, private val caption: () -> String, val color: Long) {
    COOL("😎", { tr("Крутой", "Cool") }, 0xFFF1BC46),
    SMILE("🙂", { tr("Улыбающийся", "Smiling") }, 0xFFF0C55B),
    LAUGH("😆", { tr("Смеющийся", "Laughing") }, 0xFFF5B44D),
    SAD("😔", { tr("Грустный", "Sad") }, 0xFF9BAACE),
    TEARFUL("😢", { tr("Со слезинкой", "Teary") }, 0xFF89ACD4),
    CRYING("😭", { tr("Плачущий", "Crying") }, 0xFF8295CA),
    ANGRY("😠", { tr("Злой", "Angry") }, 0xFFE48A83),
    CALM("😌", { tr("Спокойный", "Calm") }, 0xFFA8B995),
    NEUTRAL("😐", { tr("Нейтральный", "Neutral") }, 0xFFF8B350),
    AFFECTION("🥰", { tr("Нежность", "Affection") }, 0xFFF1ACC0);

    val label get() = caption()

    companion object {
        fun fromStored(value: String): Mood = when (value) {
            "JOY", "LOVE" -> SMILE
            "THOUGHTFUL", "TIRED" -> CALM
            else -> entries.firstOrNull { it.name == value } ?: CALM
        }
    }
}
data class Entry(
    val id: String, val title: String, val body: String, val createdAt: Long,
    val mood: Mood = Mood.CALM, val draft: Boolean = false, val tags: List<String> = emptyList(),
    val formatting: List<BodyFormat> = emptyList(),
    val pageStyle: PageStyle = PageStyle(),
    val favorite: Boolean = false, val deletedAt: Long? = null, val blocks: List<Block> = emptyList(),
    val bookId: String = "main",
    val timeUnknown: Boolean = false,
    val moodUnknown: Boolean = false
)
data class Notebook(val id: String, val name: String, val active: Boolean) {
    val displayName: String get() = if (id == "main" && name == "Мои страницы") tr(name, "My pages") else name
}
data class Capsule(val id: String, val createdAt: Long, val opensOn: Long)

data class DriveBackup(val id: String, val name: String, val createdTime: String)
data class ImportProgress(val stage: String, val done: Int = 0, val total: Int? = null)

data class ImportPreview(val entries: List<Entry>, val warnings: List<String> = emptyList(),
    val pdf: Boolean = false, val fixedMoods: Set<String> = emptySet(),
    val reviewIds: Set<String> = emptySet(),
    val sources: Map<String, String> = emptyMap(),
    val staging: java.io.Closeable? = null) : java.io.Closeable {
    override fun close() { staging?.close() }
}

data class Revision(val number: Long, val savedAt: Long, val page: Entry)
