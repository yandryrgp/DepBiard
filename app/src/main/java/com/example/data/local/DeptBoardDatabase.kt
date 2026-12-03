package com.example.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.core.Constantes
import com.example.core.PasswordHasher
import com.example.domain.model.RolUsuario
import com.example.domain.model.SyncStatus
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
        HistoriaEntity::class,
        ComunidadEntity::class,
        InvitacionEntity::class,
        SyncOperationEntity::class,
        PendingUploadEntity::class
    ],
    version = 4,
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
    abstract fun historiaDao(): HistoriaDao
    abstract fun comunidadDao(): ComunidadDao
    abstract fun invitacionDao(): InvitacionDao
    abstract fun syncOperationDao(): SyncOperationDao
    abstract fun pendingUploadDao(): PendingUploadDao

    companion object {
        /**
         * Migración no destructiva 1 -> 2:
         * Conserva el admin inicial Yandry, publicaciones, mensajes e invitaciones locales existentes
         * y añade columnas de sincronización, tombstones y las tablas Outbox (`sync_operations`, `pending_uploads`).
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `usuarios` ADD COLUMN `firebaseUid` TEXT")
                db.execSQL("ALTER TABLE `usuarios` ADD COLUMN `codigoInvitacionUsado` TEXT")
                db.execSQL("ALTER TABLE `usuarios` ADD COLUMN `syncStatus` TEXT NOT NULL DEFAULT 'SINCRONIZADO'")
                db.execSQL("ALTER TABLE `usuarios` ADD COLUMN `updatedAtMillis` INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE `perfiles_publicos` ADD COLUMN `syncStatus` TEXT NOT NULL DEFAULT 'SINCRONIZADO'")
                db.execSQL("ALTER TABLE `perfiles_publicos` ADD COLUMN `updatedAtMillis` INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE `publicaciones` ADD COLUMN `syncStatus` TEXT NOT NULL DEFAULT 'SINCRONIZADO'")
                db.execSQL("ALTER TABLE `publicaciones` ADD COLUMN `eliminadoLocalmente` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `publicaciones` ADD COLUMN `updatedAtMillis` INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE `comentarios` ADD COLUMN `syncStatus` TEXT NOT NULL DEFAULT 'SINCRONIZADO'")
                db.execSQL("ALTER TABLE `comentarios` ADD COLUMN `eliminadoLocalmente` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `comentarios` ADD COLUMN `updatedAtMillis` INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE `chats` ADD COLUMN `syncStatus` TEXT NOT NULL DEFAULT 'SINCRONIZADO'")
                db.execSQL("ALTER TABLE `chats` ADD COLUMN `eliminadoLocalmente` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `chats` ADD COLUMN `updatedAtMillis` INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE `mensajes_chat` ADD COLUMN `syncStatus` TEXT NOT NULL DEFAULT 'SINCRONIZADO'")
                db.execSQL("ALTER TABLE `mensajes_chat` ADD COLUMN `eliminadoLocalmente` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `mensajes_chat` ADD COLUMN `updatedAtMillis` INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE `invitaciones` ADD COLUMN `syncStatus` TEXT NOT NULL DEFAULT 'SINCRONIZADO'")
                db.execSQL("ALTER TABLE `invitaciones` ADD COLUMN `eliminadoLocalmente` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `invitaciones` ADD COLUMN `updatedAtMillis` INTEGER NOT NULL DEFAULT 0")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sync_operations` (
                        `id` TEXT NOT NULL,
                        `entityType` TEXT NOT NULL,
                        `entityId` TEXT NOT NULL,
                        `parentId` TEXT,
                        `operationType` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `ownerLocalUid` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `retryCount` INTEGER NOT NULL,
                        `lastError` TEXT,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sync_operations_status` ON `sync_operations` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sync_operations_entityType_entityId` ON `sync_operations` (`entityType`, `entityId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pending_uploads` (
                        `id` TEXT NOT NULL,
                        `entityType` TEXT NOT NULL,
                        `entityId` TEXT NOT NULL,
                        `parentId` TEXT,
                        `ownerLocalUid` TEXT NOT NULL,
                        `localFilePath` TEXT NOT NULL,
                        `storagePath` TEXT NOT NULL,
                        `remoteDownloadUrl` TEXT,
                        `status` TEXT NOT NULL,
                        `retryCount` INTEGER NOT NULL,
                        `lastError` TEXT,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_uploads_status` ON `pending_uploads` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_uploads_entityType_entityId` ON `pending_uploads` (`entityType`, `entityId`)")
            }
        }

        /**
         * Migración no destructiva 2 -> 3:
         * Conserva todos los chats, mensajes, usuarios, muro y outbox de v2
         * y añade metadatos de último mensaje/comunidad en `chats` junto con `historias` y `comunidades`.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `chats` ADD COLUMN `comunidadId` TEXT")
                db.execSQL("ALTER TABLE `chats` ADD COLUMN `ultimoMensajeTexto` TEXT")
                db.execSQL("ALTER TABLE `chats` ADD COLUMN `ultimoMensajeMillis` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `chats` ADD COLUMN `ultimoMensajeAutorId` TEXT")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `historias` (
                        `id` TEXT NOT NULL,
                        `autorId` TEXT NOT NULL,
                        `tipo` TEXT NOT NULL,
                        `texto` TEXT NOT NULL,
                        `imagenUrl` TEXT,
                        `colorFondoArgb` INTEGER NOT NULL,
                        `fechaMillis` INTEGER NOT NULL,
                        `expiraMillis` INTEGER NOT NULL,
                        `vistaPorUids` TEXT NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        `eliminadoLocalmente` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_historias_expiraMillis` ON `historias` (`expiraMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_historias_autorId` ON `historias` (`autorId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `comunidades` (
                        `id` TEXT NOT NULL,
                        `nombre` TEXT NOT NULL,
                        `descripcion` TEXT NOT NULL,
                        `creadorId` TEXT NOT NULL,
                        `canalAvisosId` TEXT NOT NULL,
                        `gruposIds` TEXT NOT NULL,
                        `miembros` TEXT NOT NULL,
                        `fechaMillis` INTEGER NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        `eliminadoLocalmente` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * Migración no destructiva 3 -> 4: registra el creador de cada chat/canal.
         * Los chats históricos quedan con creador NULL y no se pueden eliminar desde clientes.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `chats` ADD COLUMN `creadorId` TEXT")
                db.execSQL("UPDATE chats SET creadorId = (SELECT creadorId FROM comunidades WHERE comunidades.id = chats.comunidadId) WHERE tipo = 'COMUNIDAD' AND comunidadId IS NOT NULL AND EXISTS (SELECT 1 FROM comunidades WHERE comunidades.id = chats.comunidadId)")
            }
        }
    }
}

/**
 * Garantiza de forma idempotente la existencia del primer administrador (Yandry),
 * del canal de chat general y de la comunidad principal del departamento en SQLite.
 */
@Singleton
class DeptBoardDatabaseSeeder @Inject constructor(
    private val usuarioDao: UsuarioDao,
    private val perfilPublicoDao: PerfilPublicoDao,
    private val chatDao: ChatDao,
    private val comunidadDao: ComunidadDao
) {
    private val mutex = Mutex()

    @Volatile
    private var inicializado = false

    suspend fun asegurarDatosIniciales() {
        if (inicializado) return
        mutex.withLock {
            if (inicializado) return

            val ahora = System.currentTimeMillis()
            val adminExistente = usuarioDao.obtenerPorUsername(PasswordHasher.INITIAL_ADMIN_USERNAME)
            if (adminExistente == null) {
                val adminEntity = UsuarioEntity(
                    uid = PasswordHasher.INITIAL_ADMIN_UID,
                    username = PasswordHasher.INITIAL_ADMIN_USERNAME,
                    rol = RolUsuario.ADMIN.name,
                    fechaAltaMillis = ahora,
                    activo = true,
                    nombreVisible = PasswordHasher.INITIAL_ADMIN_NOMBRE_VISIBLE,
                    fotoUrl = null,
                    pushToken = null,
                    passwordSalt = PasswordHasher.INITIAL_ADMIN_SALT_HEX,
                    passwordHash = PasswordHasher.INITIAL_ADMIN_HASH_HEX,
                    esCuentaRemota = false,
                    remoteUid = null,
                    syncStatus = SyncStatus.ESPERANDO_AUTH.name,
                    updatedAtMillis = ahora
                )
                usuarioDao.upsert(adminEntity)
                perfilPublicoDao.upsert(adminEntity.toPerfilPublicoEntity())
            } else if (adminExistente.passwordHash.isNullOrBlank()) {
                usuarioDao.upsert(
                    adminExistente.copy(
                        passwordSalt = PasswordHasher.INITIAL_ADMIN_SALT_HEX,
                        passwordHash = PasswordHasher.INITIAL_ADMIN_HASH_HEX,
                        updatedAtMillis = ahora
                    )
                )
            }

            if (chatDao.obtenerPorId(Constantes.CHAT_GENERAL_ID) == null) {
                chatDao.upsert(
                    ChatEntity(
                        id = Constantes.CHAT_GENERAL_ID,
                        nombre = Constantes.CHAT_GENERAL_NOMBRE,
                        tipo = TipoChat.GENERAL.name,
                        miembros = listOf(PasswordHasher.INITIAL_ADMIN_UID),
                        comunidadId = Constantes.COMUNIDAD_GENERAL_ID,
                        syncStatus = SyncStatus.SINCRONIZADO.name,
                        updatedAtMillis = ahora
                    )
                )
            }

            if (comunidadDao.obtenerPorId(Constantes.COMUNIDAD_GENERAL_ID) == null) {
                comunidadDao.upsert(
                    ComunidadEntity(
                        id = Constantes.COMUNIDAD_GENERAL_ID,
                        nombre = Constantes.COMUNIDAD_GENERAL_NOMBRE,
                        descripcion = Constantes.COMUNIDAD_GENERAL_DESCRIPCION,
                        creadorId = PasswordHasher.INITIAL_ADMIN_UID,
                        canalAvisosId = Constantes.CHAT_GENERAL_ID,
                        gruposIds = emptyList(),
                        miembros = listOf(PasswordHasher.INITIAL_ADMIN_UID),
                        fechaMillis = ahora,
                        syncStatus = SyncStatus.SINCRONIZADO.name,
                        updatedAtMillis = ahora
                    )
                )
            }

            inicializado = true
        }
    }
}
