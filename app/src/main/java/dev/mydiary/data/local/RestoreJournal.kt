package dev.mydiary.data.local

import android.system.Os
import android.system.OsConstants
import java.io.File

/** The pending file IS the old encrypted database. An empty marker means first install.
 * All moves are in one directory with Room closed and its TRUNCATE journal clean.
 * Delete only after reopening the replacement. Recovery is idempotent across restarts. */
internal class RestoreJournal(private val live: File) {
    private val dir = requireNotNull(live.parentFile)
    private val pending = File(dir, "diary.pending-restore")
    private fun sync() {
        val fd = Os.open(dir.path, OsConstants.O_RDONLY, 0)
        try { Os.fsync(fd) } finally { Os.close(fd) }
    }
    fun prepare() {
        check(!pending.exists())
        if (live.exists()) {
            check(!File(live.path + "-journal").let { it.exists() && it.length() > 0L })
            Os.rename(live.path, pending.path)
        } else check(pending.createNewFile())
        sync()
    }
    fun install(target: File) {
        check(pending.exists())
        Os.rename(target.path, live.path)
        sync()
    }
    fun commit() {
        Os.remove(pending.path)
        sync()
    }
    fun recover() {
        if (!pending.exists()) return
        for (suffix in listOf("-wal", "-shm", "-journal")) {
            val sidecar = File(live.path + suffix)
            if (sidecar.exists()) Os.remove(sidecar.path)
        }
        if (pending.length() > 0L) Os.rename(pending.path, live.path)
        else {
            if (live.exists()) Os.remove(live.path)
            Os.remove(pending.path)
        }
        sync()
    }
}
