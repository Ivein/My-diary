package dev.mydiary.presentation.viewmodel

import dev.mydiary.tr
import androidx.lifecycle.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.mydiary.domain.model.*
import dev.mydiary.domain.repository.DiaryRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
@HiltViewModel
class EntriesViewModel @Inject constructor(private val repository: DiaryRepository) : ViewModel() {
    val books = repository.books().stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, 0), emptyList())
    val capsules = repository.capsules().stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, 0), emptyList())
    val changing = MutableStateFlow(false)
    val bookError = MutableStateFlow<String?>(null)
    private fun manage(done: () -> Unit, action: suspend () -> Unit) {
        if (changing.value) return
        changing.value = true
        bookError.value = null
        viewModelScope.launch {
            try {
                action()
                feedLimit.value = FIRST_PAGE
                resetFilters()
                done()
            } catch (e: IllegalArgumentException) {
                bookError.value = tr("Проверьте название. Дневник с таким названием уже может существовать.", "Check the name. A diary with this name may already exist.")
            } catch (_: Exception) {
                bookError.value = tr("Не удалось выполнить действие. Повторите попытку.", "Action failed. Try again.")
            } finally { changing.value = false }
        }
    }
    fun nameBook(id: String?, name: String, done: () -> Unit) = manage(done) { repository.nameBook(id, name) }
    fun switchBook(id: String, done: () -> Unit) = manage(done) { repository.switchBook(id) }
    fun release(id: String, done: () -> Unit) = manage(done) { repository.unseal(id) }

    val scope = MutableStateFlow(SearchScope())
    val query = MutableStateFlow("")
    val mood = MutableStateFlow<Mood?>(null)
    val tag = MutableStateFlow<String?>(null)
    fun selectTag(value: String?) { tag.value = value }
    fun searchTag(value: String) { resetFilters(); tag.value = value }
    fun resetFilters() { scope.value = SearchScope(); query.value = ""; mood.value = null; tag.value = null }
    val tags = repository.observeTags().stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, 0), emptyList())
    val error = MutableStateFlow<String?>(null)
    val trash = repository.trash().catch { error.value = tr("Не удалось открыть корзину", "Could not open trash") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, 0), emptyList())

    private fun update(block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block(); error.value = null }
            catch (e: Exception) { error.value = tr("Не удалось изменить запись", "Could not update entry") }
        }
    }
    suspend fun photo(entryId: String, blockId: String) = repository.photo(entryId, blockId)
    fun toggleFavorite(entry: Entry) = update { repository.favorite(entry.id, !entry.favorite) }
    fun restore(id: String) = update { repository.restore(id) }
    fun purge(id: String) = update { repository.purge(id) }
    fun discard(id: String) = update { repository.delete(id) }

    private companion object { const val FIRST_PAGE = 64 }
    private val feedLimit = MutableStateFlow(FIRST_PAGE)
    fun loadMore(shown: Int) {
        if (shown == feedLimit.value) feedLimit.compareAndSet(shown, (shown.toLong() * 2).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    }
    val feed = feedLimit.flatMapLatest { repository.feed(it) }
        .catch { error.value = tr("Не удалось прочитать записи", "Could not read entries"); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000, 0), emptyList())
    fun memories(day: java.time.LocalDate, zone: java.time.ZoneId) =
        repository.memories(day, zone).catch { error.value = tr("Не удалось загрузить воспоминания", "Could not load memories"); emit(emptyList()) }

    val allEntries = repository.observe("", null, null)
        .catch { error.value = tr("Не удалось прочитать записи", "Could not read entries"); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, replayExpirationMillis = 0), emptyList())
    val entries = combine(query.debounce { if (it.isBlank()) 0L else 200L }, mood, tag, scope) { q, m, t, s -> Triple(q, m, t) to s }
        .flatMapLatest { (filters, range) ->
            val (q, m, t) = filters
            if (q.isBlank() && m == null && t == null && !range.active) allEntries else repository.observe(q, m, t, range).catch { error.value = tr("Не удалось прочитать записи", "Could not read entries"); emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, 0), emptyList())
}
