package dev.mydiary.domain.usecase

import dev.mydiary.tr
import dev.mydiary.domain.model.*
import dev.mydiary.domain.repository.DiaryRepository
import javax.inject.Inject
class SaveEntry @Inject constructor(private val repository: DiaryRepository) {
    suspend operator fun invoke(entry: Entry) {
        require(entry.hasContent) { tr("Добавьте текст или заголовок", "Add text or a title") }
        repository.save(entry.copy(title = entry.title.trim(), draft = false))
    }
}
