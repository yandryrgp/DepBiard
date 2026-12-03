package com.example.di

import android.content.Context
import androidx.room.Room
import com.example.BuildConfig
import com.example.data.local.ChatDao
import com.example.data.local.ComentarioDao
import com.example.data.local.ComunidadDao
import com.example.data.local.DeptBoardDatabase
import com.example.data.local.HistoriaDao
import com.example.data.local.InvitacionDao
import com.example.data.local.MensajeChatDao
import com.example.data.local.PendingUploadDao
import com.example.data.local.PerfilPublicoDao
import com.example.data.local.PublicacionDao
import com.example.data.local.SesionLocalDao
import com.example.data.local.SyncOperationDao
import com.example.data.local.UsuarioDao
import com.example.data.remote.supabase.DataStoreSupabaseSessionStore
import com.example.data.remote.supabase.SupabaseSessionStore
import com.example.data.repository.AdminRepositoryImpl
import com.example.data.repository.AuthRepositoryImpl
import com.example.data.repository.ChatRepositoryImpl
import com.example.data.repository.ComunidadesRepositoryImpl
import com.example.data.repository.HistoriasRepositoryImpl
import com.example.data.repository.MuroRepositoryImpl
import com.example.data.repository.StorageRepositoryImpl
import com.example.data.repository.UsuarioRepositoryImpl
import com.example.domain.repository.AdminRepository
import com.example.domain.repository.AuthRepository
import com.example.domain.repository.ChatRepository
import com.example.domain.repository.ComunidadRepository
import com.example.domain.repository.HistoriaRepository
import com.example.domain.repository.MuroRepository
import com.example.domain.repository.StorageRepository
import com.example.domain.repository.UsuarioRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
            redactHeader("Authorization")
            redactHeader("apikey")
        }

        return OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .pingInterval(25, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDeptBoardDatabase(@ApplicationContext context: Context): DeptBoardDatabase {
        return Room.databaseBuilder(
            context,
            DeptBoardDatabase::class.java,
            "deptboard.db"
        )
            .addMigrations(
                DeptBoardDatabase.MIGRATION_1_2,
                DeptBoardDatabase.MIGRATION_2_3,
                DeptBoardDatabase.MIGRATION_3_4
            )
            .build()
    }

    @Provides
    fun provideSesionLocalDao(db: DeptBoardDatabase): SesionLocalDao = db.sesionLocalDao()

    @Provides
    fun provideUsuarioDao(db: DeptBoardDatabase): UsuarioDao = db.usuarioDao()

    @Provides
    fun providePerfilPublicoDao(db: DeptBoardDatabase): PerfilPublicoDao = db.perfilPublicoDao()

    @Provides
    fun providePublicacionDao(db: DeptBoardDatabase): PublicacionDao = db.publicacionDao()

    @Provides
    fun provideComentarioDao(db: DeptBoardDatabase): ComentarioDao = db.comentarioDao()

    @Provides
    fun provideChatDao(db: DeptBoardDatabase): ChatDao = db.chatDao()

    @Provides
    fun provideMensajeChatDao(db: DeptBoardDatabase): MensajeChatDao = db.mensajeChatDao()

    @Provides
    fun provideHistoriaDao(db: DeptBoardDatabase): HistoriaDao = db.historiaDao()

    @Provides
    fun provideComunidadDao(db: DeptBoardDatabase): ComunidadDao = db.comunidadDao()

    @Provides
    fun provideInvitacionDao(db: DeptBoardDatabase): InvitacionDao = db.invitacionDao()

    @Provides
    fun provideSyncOperationDao(db: DeptBoardDatabase): SyncOperationDao = db.syncOperationDao()

    @Provides
    fun providePendingUploadDao(db: DeptBoardDatabase): PendingUploadDao = db.pendingUploadDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindSupabaseSessionStore(impl: DataStoreSupabaseSessionStore): SupabaseSessionStore

    @Binds
    @Singleton
    abstract fun bindAuthRepository(impl: AuthRepositoryImpl): AuthRepository

    @Binds
    @Singleton
    abstract fun bindUsuarioRepository(impl: UsuarioRepositoryImpl): UsuarioRepository

    @Binds
    @Singleton
    abstract fun bindMuroRepository(impl: MuroRepositoryImpl): MuroRepository

    @Binds
    @Singleton
    abstract fun bindChatRepository(impl: ChatRepositoryImpl): ChatRepository

    @Binds
    @Singleton
    abstract fun bindHistoriaRepository(impl: HistoriasRepositoryImpl): HistoriaRepository

    @Binds
    @Singleton
    abstract fun bindComunidadRepository(impl: ComunidadesRepositoryImpl): ComunidadRepository

    @Binds
    @Singleton
    abstract fun bindAdminRepository(impl: AdminRepositoryImpl): AdminRepository

    @Binds
    @Singleton
    abstract fun bindStorageRepository(impl: StorageRepositoryImpl): StorageRepository
}
