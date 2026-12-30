package dev.mydiary.presentation.viewmodel

import dev.mydiary.tr
import androidx.lifecycle.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.mydiary.domain.model.*
import dev.mydiary.domain.repository.DiaryRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@HiltViewModel
class EntryViewModel @Inject constructor(private val repository: DiaryRepository, private val session: dev.mydiary.data.local.DiarySession, state: SavedStateHandle) : ViewModel() {
    private val id: String = requireNotNull(state["id"])
    val entry = MutableStateFlow<Entry?>(null)
    val error = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    val versions = MutableStateFlow<List<Revision>?>(null)
    val preview = MutableStateFlow<Revision?>(null)
    private fun historyAction(action: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        error.value = null
        viewModelScope.launch {
            try { action() }
            catch (e: Exception) { error.value = tr("Не удалось открыть или восстановить версию", "Could not open or restore version") }
            finally { busy.value = false }
        }
    }
    fun history() = historyAction { versions.value = repository.history(id) }
    fun select(version: Revision) = historyAction {
        preview.value = version.copy(page = repository.revision(id, version.number))
    }
    fun closeHistory() { versions.value = null; preview.value = null }
    fun revert() = historyAction {
        entry.value = repository.revert(id, requireNotNull(preview.value).number)
        closeHistory()
    }
    private var reading: Job? = null
    suspend fun attachment(blockId: String) = repository.photo(id, blockId)

    fun reload() {
        reading?.cancel()
        reading = viewModelScope.launch {
            try {
                entry.value = requireNotNull(repository.readPage(id))
                error.value = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                entry.value = null
                error.value = tr("Не удалось прочитать запись", "Could not read entry")
            }
        }
    }
    val books = repository.books()
    fun move(book: String, back: () -> Unit) = organize(back) { repository.move(id, book) }
    fun seal(date: java.time.LocalDate, back: () -> Unit) = organize(back) { repository.seal(id, date) }
    private fun organize(back: () -> Unit, action: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try { action(); back() }
            catch (_: Exception) { error.value = tr("Не удалось переместить запись. Повторите попытку.", "Could not move entry. Try again.") }
            finally { busy.value = false }
        }
    }
    suspend fun insights(page: Entry) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        analyzePage(page, session.access { it.entries().neighbours(id) })
    }

    fun addTag(tag: String) {
        val page = entry.value ?: return
        val updated = page.copy(tags = Tags.normalize(page.tags + tag))
        if (busy.value || updated.tags == page.tags) return
        busy.value = true
        viewModelScope.launch {
            try { repository.save(updated); entry.value = updated }
            catch (e: Exception) { error.value = tr("Не удалось сохранить тег", "Could not save tag") }
            finally { busy.value = false }
        }
    }

    fun toggleTask(blockId: String) {
        val current = entry.value ?: return
        if (busy.value) return
        val updated = current.copy(blocks = current.blocks.map {
            if (it.id == blockId && it.kind == dev.mydiary.domain.model.BlockKind.TASK) it.copy(checked = !it.checked) else it
        })
        busy.value = true
        viewModelScope.launch {
            try { repository.save(updated); entry.value = updated }
            catch (e: Exception) { error.value = tr("Не удалось сохранить отметку", "Could not save selection") }
            finally { busy.value = false }
        }
    }
    fun toggleFavorite() {
        val current = entry.value ?: return
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                repository.favorite(id, !current.favorite)
                entry.value = current.copy(favorite = !current.favorite)
            } catch (e: Exception) { error.value = tr("Не удалось обновить избранное", "Could not update favorites") }
            finally { busy.value = false }
        }
    }
    fun delete(done: () -> Unit) { if (busy.value) return; busy.value = true
        viewModelScope.launch { try { repository.delete(id); done() }
        catch (e: Exception) { error.value = tr("Не удалось удалить запись", "Could not delete entry") }
        finally { busy.value = false } }
    }
}
