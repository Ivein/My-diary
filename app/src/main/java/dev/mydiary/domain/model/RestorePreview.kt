package dev.mydiary.domain.model

/** Derived from the checked database, never from the untrusted file name. */
data class RestorePreview(
    val entries: Int,
    val drafts: Int,
    val notebooks: Int,
    val first: Long?,
    val last: Long?,
    val replacesExisting: Boolean,
    val photos: Int = 0,
    val current: DiarySummary? = null
)

data class DiarySummary(
    val entries: Int, val drafts: Int, val notebooks: Int, val photos: Int,
    val first: Long?, val last: Long?
)

typealias ConfirmRestore = suspend (RestorePreview) -> Boolean
