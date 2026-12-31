package dev.mydiary.domain.model

/** Derived from the checked database, never from the untrusted file name. */
data class RestorePreview(
    val entries: Int,
    val drafts: Int,
    val notebooks: Int,
    val first: Long?,
    val last: Long?,
    val replacesExisting: Boolean
)

typealias ConfirmRestore = suspend (RestorePreview) -> Boolean
