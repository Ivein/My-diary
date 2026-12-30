package dev.mydiary.domain.repository
import dev.mydiary.domain.model.*
import kotlinx.coroutines.flow.Flow
interface DiaryRepository {
    fun books(): Flow<List<Notebook>>
    suspend fun currentBook(): String
    suspend fun nameBook(id: String?, name: String)
    suspend fun switchBook(id: String)
    suspend fun move(id: String, book: String)
    fun capsules(): Flow<List<Capsule>>
    suspend fun seal(id: String, date: java.time.LocalDate)
    suspend fun unseal(id: String)
    fun stage(entry: Entry)
    suspend fun flush(finished: String? = null)
    fun observe(query: String, mood: Mood?, tag: String? = null, scope: SearchScope = SearchScope()): Flow<List<Entry>>
    fun feed(limit: Int): Flow<List<Entry>>
    fun memories(day: java.time.LocalDate, zone: java.time.ZoneId): Flow<List<Entry>>
    fun observeTags(): Flow<List<String>>
    suspend fun photo(entryId: String, blockId: String): ByteArray?
    suspend fun readPage(id: String): Entry?
    suspend fun get(id: String): Entry?
    suspend fun save(entry: Entry)
    fun trash(): Flow<List<Entry>>
    suspend fun history(id: String): List<Revision>
    suspend fun revision(id: String, number: Long): Entry
    suspend fun revert(id: String, number: Long): Entry
    suspend fun favorite(id: String, favorite: Boolean)
    suspend fun restore(id: String)
    suspend fun purge(id: String)
    suspend fun delete(id: String)
    suspend fun importEntries(entries: List<Entry>, progress: (Int, Int) -> Unit = { _, _ -> }): Int
}
