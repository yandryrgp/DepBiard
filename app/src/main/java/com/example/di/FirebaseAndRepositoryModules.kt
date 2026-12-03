package com.example.di

import android.content.Context
import androidx.room.Room
import com.example.R
import com.example.data.local.ChatDao
import com.example.data.local.ComentarioDao
import com.example.data.local.DeptBoardDatabase
import com.example.data.local.InvitacionDao
import com.example.data.local.MensajeChatDao
import com.example.data.local.PerfilPublicoDao
import com.example.data.local.PublicacionDao
import com.example.data.local.SesionLocalDao
import com.example.data.local.UsuarioDao
import com.example.data.repository.AdminRepositoryImpl
import com.example.data.repository.AuthRepositoryImpl
import com.example.data.repository.ChatRepositoryImpl
import com.example.data.repository.MuroRepositoryImpl
import com.example.data.repository.StorageRepositoryImpl
import com.example.data.repository.UsuarioRepositoryImpl
import com.example.domain.repository.AdminRepository
import com.example.domain.repository.AuthRepository
import com.example.domain.repository.ChatRepository
import com.example.domain.repository.MuroRepository
import com.example.domain.repository.StorageRepository
import com.example.domain.repository.UsuarioRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.messaging
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.storage
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object FirebaseModule {

    @Provides
    @Singleton
    fun provideFirebaseAuth(): FirebaseAuth = Firebase.auth

    /**
     * Resuelve siempre el ID de base de datos provisionado en firebase_applet_config.xml
     * y habilita la caché persistente en disco de Firestore para soporte sin conexión.
     */
    @Provides
    @Singleton
    fun provideFirebaseFirestore(@ApplicationContext context: Context): FirebaseFirestore {
        val databaseId = context.getString(R.string.firestore_database_id)
        val db = if (databaseId.isNotBlank()) {
            FirebaseFirestore.getInstance(databaseId)
        } else {
            FirebaseFirestore.getInstance()
        }
        runCatching {
            val settings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(
                    PersistentCacheSettings.newBuilder()
                        .setSizeBytes(FirebaseFirestoreSettings.CACHE_SIZE_UNLIMITED)
                        .build()
                )
                .build()
            db.firestoreSettings = settings
        }
        return db
    }

    @Provides
    @Singleton
    fun provideFirebaseStorage(): FirebaseStorage = Firebase.storage

    @Provides
    @Singleton
    fun provideFirebaseMessaging(): FirebaseMessaging = Firebase.messaging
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
            .fallbackToDestructiveMigration(dropAllTables = false)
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
    fun provideInvitacionDao(db: DeptBoardDatabase): InvitacionDao = db.invitacionDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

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
    abstract fun bindAdminRepository(impl: AdminRepositoryImpl): AdminRepository

    @Binds
    @Singleton
    abstract fun bindStorageRepository(impl: StorageRepositoryImpl): StorageRepository
}
