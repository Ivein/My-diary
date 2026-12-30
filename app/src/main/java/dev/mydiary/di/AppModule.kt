package dev.mydiary.di
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.mydiary.data.repository.*
import dev.mydiary.data.local.DiarySession
import dagger.BindsOptionalOf
import dev.mydiary.domain.repository.*
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
@Module
@InstallIn(SingletonComponent::class)
interface OptionalDriveModule {
    @BindsOptionalOf fun drive(): BackupRepository
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides fun repository(impl: DiaryRepositoryImpl): DiaryRepository = impl
    @Provides fun session(impl: DiarySession): SessionRepository = impl
    @Provides fun imports(impl: ImportRepositoryImpl): ImportRepository = impl
    @Provides @Singleton fun http(): OkHttpClient = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).writeTimeout(90, TimeUnit.SECONDS).build()
}
