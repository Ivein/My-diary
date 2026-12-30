package dev.mydiary.domain.repository
import dev.mydiary.domain.model.ImportPreview
import dev.mydiary.domain.model.ImportProgress
interface ImportRepository {
    suspend fun preview(documentUri: String): ImportPreview = preview(listOf(documentUri))
    suspend fun preview(documents: List<String>, progress: (ImportProgress) -> Unit = {}): ImportPreview
}
