package dev.mydiary.presentation.viewmodel

import dev.mydiary.tr
import androidx.lifecycle.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.mydiary.domain.model.*
import dev.mydiary.data.local.MoodStylePreferences
import dev.mydiary.domain.repository.DiaryRepository
import dev.mydiary.domain.usecase.SaveEntry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject

@HiltViewModel
class EditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: DiaryRepository,
    private val moodStyle: MoodStylePreferences,
    private val saveEntry: SaveEntry
) : ViewModel() {
    private val id: String = requireNotNull(savedStateHandle["id"])
    private val _entry = MutableStateFlow<Entry?>(null)
    val entry = _entry.asStateFlow()
    val error = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    private var autosave: Job? = null
    val autosaved = MutableStateFlow(false)
    private var dirty = false
    init { viewModelScope.launch {
        try {
            val time = savedStateHandle.get<Long>("time")?.takeUnless { it == 0L } ?: System.currentTimeMillis()
            val loaded = repository.get(id) ?: Entry(id, "", "", time, draft = true,
                pageStyle = moodStyle.newPageStyle(), bookId = repository.currentBook())
            _entry.value = loaded
        }
        catch (e: Exception) { error.value = tr("Не удалось открыть запись", "Could not open entry") }
    } }
    private val history = EditHistory()
    val canUndo = MutableStateFlow(false)
    val canRedo = MutableStateFlow(false)
    fun undo() { if (!busy.value) _entry.value?.let(history::undo)?.let(::applyChange) }
    fun redo() { if (!busy.value) _entry.value?.let(history::redo)?.let(::applyChange) }
    fun change(field: String? = null, transform: (Entry) -> Entry) {
        if (busy.value) return
        val before = _entry.value ?: return
        val e = transform(before)
        if (e == before) return
        history.record(before, field)
        applyChange(e)
    }
    fun selectMood(mood: Mood, sticker: String?, rememberStyle: Boolean) {
        if (busy.value || _entry.value == null) return
        // A style choice also applies when the current entry already uses that style.
        if (rememberStyle) moodStyle.select(sticker != null)
        change { it.copy(mood = mood, pageStyle = it.pageStyle.copy(sticker = sticker)) }
    }

    fun updateBlock(id: String, field: String? = null, update: (Block) -> Block) = change(field) { e ->
        e.copy(blocks = e.blocks.map { if (it.id == id) update(it) else it })
    }
    fun add(block: Block, after: String? = null) = change { e ->
        val position = if (after == null) e.blocks.size else e.blocks.indexOfFirst { it.id == after } + 1
        e.copy(blocks = e.blocks.toMutableList().apply { add(position, block) })
    }
    fun move(id: String, delta: Int) = change { e ->
        val list = e.blocks.toMutableList()
        val index = list.indexOfFirst { it.id == id }
        if (index >= 0 && index + delta in list.indices) list.add(index + delta, list.removeAt(index))
        e.copy(blocks = list)
    }
    fun attach(context: android.content.Context, uri: android.net.Uri, after: String?, offset: Int?, finished: () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                val bytes = dev.mydiary.data.local.importPhoto(context, uri)
                busy.value = false
                change { it.insertPhoto(Block(BlockKind.PHOTO, jpeg = bytes), after, offset) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error.value = tr("Не удалось загрузить фото. Выберите другое изображение.", "Could not load photo. Choose another image.") }
            finally { busy.value = false; finished() }
        }
    }
    private fun applyChange(e: Entry) {
        canUndo.value = history.canUndo
        canRedo.value = history.canRedo
        error.value = null
        _entry.value = e; dirty = true
        autosaved.value = false
        repository.stage(e)
        autosave?.cancel()
        autosave = viewModelScope.launch {
            delay(500)
            try {
                repository.flush()
                ensureActive()
                autosaved.value = true
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error.value = tr("Не удалось сохранить черновик. Проверьте свободное место.", "Could not save draft. Check available space.") }
        }
    }
    fun save(done: () -> Unit) {
        val e = _entry.value ?: return
        if (!e.hasContent) { error.value = tr("Добавьте текст или заголовок", "Add text or a title"); return }
        if (busy.value) return
        busy.value = true; autosave?.cancel()
        viewModelScope.launch {
            try { saveEntry(e); dirty = false; done() }
            catch (e: Exception) { error.value = tr("Не удалось сохранить запись. Повторите попытку.", "Could not save entry. Try again.") }
            finally { busy.value = false }
        }
    }
    fun leave(done: () -> Unit) {
        if (busy.value) return
        autosave?.cancel(); busy.value = true
        viewModelScope.launch {
            try { if (dirty) repository.flush(id); done() }
            catch (e: Exception) { error.value = tr("Не удалось сохранить черновик. Повторите попытку.", "Could not save draft. Try again.") }
            finally { busy.value = false }
        }
    }
}
