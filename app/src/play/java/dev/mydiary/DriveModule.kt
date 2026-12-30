package dev.mydiary

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.mydiary.data.remote.DriveBackupManager
import dev.mydiary.domain.repository.BackupRepository

@Module
@InstallIn(SingletonComponent::class)
interface DriveModule {
    @Binds fun drive(manager: DriveBackupManager): BackupRepository
}
