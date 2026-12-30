package dev.mydiary.domain.repository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class PinTiming(val checkMs: Long, val databaseMs: Long, val feedMs: Long? = null)

interface SessionRepository {
    val pinTiming: StateFlow<PinTiming?>
    val unlocked: Flow<Boolean>
    val isSetup: Boolean
    val biometricEnabled: Boolean
    fun disableBiometric()
    suspend fun unlock(pin: CharArray, confirm: CharArray? = null)
    suspend fun lock()
}
