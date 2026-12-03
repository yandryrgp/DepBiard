package com.example.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.example.core.Constantes
import com.example.core.PasswordHasher
import com.example.domain.model.RolUsuario
import com.example.domain.model.TipoChat
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Database(
    entities = [
        SesionLocalEntity::class,
        UsuarioEntity::class,
        PerfilPublicoEntity::class,
        PublicacionEntity::class,
        ComentarioEntity::class,
        ChatEntity::class,
        MensajeChatEntity::class,
        InvitacionEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(RoomConverters::class)
abstract class DeptBoardDatabase : RoomDatabase() {
    abstract fun sesionLocalDao(): SesionLocalDao
    abstract fun usuarioDao(): UsuarioDao
    abstract fun perfilPublicoDao(): PerfilPublicoDao
    abstract fun publicacionDao(): PublicacionDao
    abstract fun comentarioDao(): ComentarioDao
    abstract fun chatDao(): ChatDao
    abstract fun mensajeChatDao(): MensajeChatDao
    abstract fun invitacionDao(): InvitacionDao
}

/**
 * Garantiza de forma idempotente la existencia del primer administrador (Yandry)
 * y del canal de chat general del departamento en almacenamiento local persistente.
 */
@Singleton
class DeptBoardDatabaseSeeder @Inject constructor(
    private val usuarioDao: UsuarioDao,
    private val perfilPublicoDao: PerfilPublicoDao,
    private val chatDao: ChatDao
) {
    private val mutex = Mutex()

    @Volatile
    private var inicializado = false

    suspend fun asegurarDatosIniciales() {
        if (inicializado) return
        mutex.withLock {
            if (inicializado) return

            val adminExistente = usuarioDao.obtenerPorUsername(PasswordHasher.INITIAL_ADMIN_USERNAME)
            if (adminExistente == null) {
                val adminEntity = UsuarioEntity(
                    uid = PasswordHasher.INITIAL_ADMIN_UID,
                    username = PasswordHasher.INITIAL_ADMIN_USERNAME,
                    rol = RolUsuario.ADMIN.name,
                    fechaAltaMillis = System.currentTimeMillis(),
                    activo = true,
                    nombreVisible = PasswordHasher.INITIAL_ADMIN_NOMBRE_VISIBLE,
                    fotoUrl = null,
                    fcmToken = null,
                    passwordSalt = PasswordHasher.INITIAL_ADMIN_SALT_HEX,
                    passwordHash = PasswordHasher.INITIAL_ADMIN_HASH_HEX,
                    esCuentaFirebase = false
                )
                usuarioDao.upsert(adminEntity)
                perfilPublicoDao.upsert(adminEntity.toPerfilPublicoEntity())
            } else if (adminExistente.passwordHash.isNullOrBlank()) {
                usuarioDao.upsert(
                    adminExistente.copy(
                        passwordSalt = PasswordHasher.INITIAL_ADMIN_SALT_HEX,
                        passwordHash = PasswordHasher.INITIAL_ADMIN_HASH_HEX
                    )
                )
            }

            if (chatDao.obtenerPorId(Constantes.CHAT_GENERAL_ID) == null) {
                chatDao.upsert(
                    ChatEntity(
                        id = Constantes.CHAT_GENERAL_ID,
                        nombre = Constantes.CHAT_GENERAL_NOMBRE,
                        tipo = TipoChat.GENERAL.name,
                        miembros = listOf(PasswordHasher.INITIAL_ADMIN_UID)
                    )
                )
            }

            inicializado = true
        }
    }
}
