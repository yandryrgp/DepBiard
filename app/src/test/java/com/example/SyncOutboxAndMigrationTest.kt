package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.NetworkMonitor
import com.example.core.PasswordHasher
import com.example.core.SyncManager
import com.example.core.SyncReconciler
import com.example.data.local.ComunidadEntity
import com.example.data.local.DeptBoardDatabase
import com.example.data.local.HistoriaEntity
import com.example.data.local.PublicacionEntity
import com.example.data.local.SesionLocalEntity
import com.example.data.local.SyncOperationEntity
import com.example.data.local.UsuarioEntity
import com.example.data.repository.MuroRepositoryImpl
import com.example.data.sync.PublicacionCreatePayload
import com.example.data.sync.SyncJson
import com.example.domain.model.CategoriaPublicacion
import com.example.domain.model.Comunidad
import com.example.domain.model.Historia
import com.example.domain.model.Publicacion
import com.example.domain.model.RolUsuario
import com.example.domain.model.SyncEntityType
import com.example.domain.model.SyncOpType
import com.example.domain.model.SyncStatus
import com.example.domain.model.TipoHistoria
import com.example.domain.model.TipoPublicacion
import com.example.data.remote.supabase.SupabaseClient
import com.example.data.remote.supabase.SupabaseRealtimeSync
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SyncOutboxAndMigrationTest {

    private lateinit var context: Context
    private val dbsToClose = mutableListOf<DeptBoardDatabase>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        dbsToClose.forEach { runCatching { it.close() } }
        dbsToClose.clear()
    }

    @Test
    fun `migracion 1 a 2 conserva datos previos y crea tablas outbox`() = runTest {
        val dbName = "deptboard_migration_test.db"
        context.deleteDatabase(dbName)

        // Crear base SQLite con el esquema exacto de la versión 1 y poblarla
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `sesion_local` (`id` INTEGER NOT NULL, `uid` TEXT, PRIMARY KEY(`id`))")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `usuarios` (
                                `uid` TEXT NOT NULL, `username` TEXT NOT NULL, `rol` TEXT NOT NULL,
                                `fechaAltaMillis` INTEGER NOT NULL, `activo` INTEGER NOT NULL,
                                `nombreVisible` TEXT, `fotoUrl` TEXT, `fcmToken` TEXT,
                                `passwordSalt` TEXT, `passwordHash` TEXT, `esCuentaFirebase` INTEGER NOT NULL,
                                PRIMARY KEY(`uid`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_usuarios_username` ON `usuarios` (`username`)")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `perfiles_publicos` (
                                `uid` TEXT NOT NULL, `username` TEXT NOT NULL, `nombreVisible` TEXT,
                                `fotoUrl` TEXT, `rol` TEXT NOT NULL, PRIMARY KEY(`uid`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `publicaciones` (
                                `id` TEXT NOT NULL, `autorId` TEXT NOT NULL, `titulo` TEXT NOT NULL,
                                `texto` TEXT NOT NULL, `tipo` TEXT NOT NULL, `url` TEXT,
                                `categoria` TEXT NOT NULL, `fechaMillis` INTEGER NOT NULL,
                                `destacada` INTEGER NOT NULL, PRIMARY KEY(`id`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `comentarios` (
                                `id` TEXT NOT NULL, `publicacionId` TEXT NOT NULL, `autorId` TEXT NOT NULL,
                                `texto` TEXT NOT NULL, `fechaMillis` INTEGER NOT NULL, PRIMARY KEY(`id`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_comentarios_publicacionId` ON `comentarios` (`publicacionId`)")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `chats` (
                                `id` TEXT NOT NULL, `nombre` TEXT NOT NULL, `tipo` TEXT NOT NULL,
                                `miembros` TEXT NOT NULL, PRIMARY KEY(`id`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `mensajes_chat` (
                                `id` TEXT NOT NULL, `chatId` TEXT NOT NULL, `autorId` TEXT NOT NULL,
                                `texto` TEXT NOT NULL, `tipo` TEXT NOT NULL, `url` TEXT,
                                `fechaMillis` INTEGER NOT NULL, PRIMARY KEY(`id`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_mensajes_chat_chatId` ON `mensajes_chat` (`chatId`)")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `invitaciones` (
                                `codigo` TEXT NOT NULL, `creadaPor` TEXT NOT NULL,
                                `usada` INTEGER NOT NULL, `rolAsignado` TEXT NOT NULL, PRIMARY KEY(`codigo`)
                            )
                            """.trimIndent()
                        )

                        db.execSQL(
                            "INSERT INTO `usuarios` (`uid`, `username`, `rol`, `fechaAltaMillis`, `activo`, `nombreVisible`, `fotoUrl`, `fcmToken`, `passwordSalt`, `passwordHash`, `esCuentaFirebase`) " +
                                "VALUES ('admin_yandry', 'yandry', 'ADMIN', 1000, 1, 'Yandry', NULL, NULL, 'salt', 'hash', 0)"
                        )
                        db.execSQL(
                            "INSERT INTO `publicaciones` (`id`, `autorId`, `titulo`, `texto`, `tipo`, `url`, `categoria`, `fechaMillis`, `destacada`) " +
                                "VALUES ('pub_v1', 'admin_yandry', 'Bienvenida', 'Texto local', 'TEXTO', NULL, 'OFICIAL', 2000, 1)"
                        )
                        db.execSQL(
                            "INSERT INTO `invitaciones` (`codigo`, `creadaPor`, `usada`, `rolAsignado`) " +
                                "VALUES ('DEPT-ABC123', 'admin_yandry', 0, 'MIEMBRO')"
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.close()
        helper.close()

        // Abrir Room v3 aplicando MIGRATION_1_2 y MIGRATION_2_3
        val migratedDb = Room.databaseBuilder(context, DeptBoardDatabase::class.java, dbName)
            .addMigrations(DeptBoardDatabase.MIGRATION_1_2, DeptBoardDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
            .also { dbsToClose += it }

        val admin = migratedDb.usuarioDao().obtenerPorUsername("yandry")
        assertNotNull(admin)
        assertEquals("admin_yandry", admin?.uid)
        assertNull(admin?.remoteUid)

        val pub = migratedDb.publicacionDao().obtenerPorId("pub_v1")
        assertNotNull(pub)
        assertEquals("Bienvenida", pub?.titulo)
        assertEquals(false, pub?.eliminadoLocalmente)

        val inv = migratedDb.invitacionDao().obtenerPorCodigo("DEPT-ABC123")
        assertNotNull(inv)
        assertEquals("DEPT-ABC123", inv?.codigo)

        // Comprobar escritura en la nueva tabla sync_operations
        migratedDb.syncOperationDao().upsert(
            SyncOperationEntity(
                id = "op_1",
                entityType = SyncEntityType.PUBLICACION.name,
                entityId = "pub_v1",
                parentId = null,
                operationType = SyncOpType.CREATE.name,
                payloadJson = "{}",
                ownerLocalUid = "admin_yandry",
                status = SyncStatus.ESPERANDO_AUTH.name,
                retryCount = 0,
                lastError = null,
                createdAtMillis = 1000L,
                updatedAtMillis = 1000L
            )
        )
        assertEquals(1, migratedDb.syncOperationDao().obtenerTodasOnce().size)
        context.deleteDatabase(dbName)
    }

    @Test
    fun `reconciler protege operaciones pendientes y tombstones locales pero elimina borrados confirmados`() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, DeptBoardDatabase::class.java)
            .allowMainThreadQueries()
            .build()
            .also { dbsToClose += it }

        val reconciler = SyncReconciler(
            localDb = db,
            usuarioDao = db.usuarioDao(),
            perfilPublicoDao = db.perfilPublicoDao(),
            publicacionDao = db.publicacionDao(),
            comentarioDao = db.comentarioDao(),
            chatDao = db.chatDao(),
            mensajeChatDao = db.mensajeChatDao(),
            historiaDao = db.historiaDao(),
            comunidadDao = db.comunidadDao(),
            invitacionDao = db.invitacionDao(),
            syncOperationDao = db.syncOperationDao()
        )

        // 1) Publicación local con operación CREATE pendiente no debe perderse ni sobrescribirse
        db.publicacionDao().upsert(
            PublicacionEntity(
                id = "pub_local_pendiente",
                autorId = "admin_yandry",
                titulo = "Borrador offline",
                texto = "Contenido local",
                tipo = TipoPublicacion.TEXTO.name,
                categoria = CategoriaPublicacion.AVISO.name,
                fechaMillis = 1000L,
                destacada = false,
                syncStatus = SyncStatus.PENDIENTE.name
            )
        )
        db.syncOperationDao().upsert(
            SyncOperationEntity(
                id = "op_pending",
                entityType = SyncEntityType.PUBLICACION.name,
                entityId = "pub_local_pendiente",
                operationType = SyncOpType.CREATE.name,
                payloadJson = "{}",
                ownerLocalUid = "admin_yandry",
                status = SyncStatus.PENDIENTE.name,
                createdAtMillis = 1000L,
                updatedAtMillis = 1000L
            )
        )

        // 2) Publicación eliminada localmente (tombstone) no debe resucitar aunque el servidor la devuelva todavía
        db.publicacionDao().upsert(
            PublicacionEntity(
                id = "pub_tombstone",
                autorId = "admin_yandry",
                titulo = "Eliminada",
                texto = "No resucitar",
                tipo = TipoPublicacion.TEXTO.name,
                categoria = CategoriaPublicacion.AVISO.name,
                fechaMillis = 1000L,
                destacada = false,
                syncStatus = SyncStatus.PENDIENTE.name,
                eliminadoLocalmente = true
            )
        )

        // 3) Publicación previamente sincronizada que desaparece en snapshot de servidor
        db.publicacionDao().upsert(
            PublicacionEntity(
                id = "pub_remota_borrada",
                autorId = "otro_uid",
                titulo = "Antigua",
                texto = "Ya borrada en servidor",
                tipo = TipoPublicacion.TEXTO.name,
                categoria = CategoriaPublicacion.OFICIAL.name,
                fechaMillis = 1000L,
                destacada = false,
                syncStatus = SyncStatus.SINCRONIZADO.name,
                eliminadoLocalmente = false
            )
        )

        val snapshotRemoto = listOf(
            Publicacion(
                id = "pub_tombstone",
                autorId = "admin_yandry",
                titulo = "Eliminada",
                texto = "No resucitar",
                tipo = TipoPublicacion.TEXTO,
                categoria = CategoriaPublicacion.AVISO,
                fechaMillis = 1000L,
                destacada = false
            ),
            Publicacion(
                id = "pub_nueva_remota",
                autorId = "otro_uid",
                titulo = "Nueva en nube",
                texto = "Desde otro dispositivo",
                tipo = TipoPublicacion.TEXTO,
                categoria = CategoriaPublicacion.OFICIAL,
                fechaMillis = 2000L,
                destacada = true
            )
        )

        // Con isFromCache = true NO debe eliminar pub_remota_borrada
        reconciler.reconciliarPublicaciones(snapshotRemoto, null, isFromCache = true)
        assertNotNull(db.publicacionDao().obtenerPorId("pub_remota_borrada"))
        assertNotNull(db.publicacionDao().obtenerPorId("pub_local_pendiente"))
        assertNotNull(db.publicacionDao().obtenerPorId("pub_nueva_remota"))
        assertTrue(db.publicacionDao().obtenerPorId("pub_tombstone")?.eliminadoLocalmente == true)

        // Con isFromCache = false SÍ debe eliminar pub_remota_borrada, pero conservar pub_local_pendiente
        reconciler.reconciliarPublicaciones(snapshotRemoto, null, isFromCache = false)
        assertNull(db.publicacionDao().obtenerPorId("pub_remota_borrada"))
        assertNotNull(db.publicacionDao().obtenerPorId("pub_local_pendiente"))
        assertNotNull(db.publicacionDao().obtenerPorId("pub_nueva_remota"))
        assertTrue(db.publicacionDao().obtenerPorId("pub_tombstone")?.eliminadoLocalmente == true)
    }

    @Test
    fun `muro outbox fusiona destacada y cancela create pendiente al eliminar offline`() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, DeptBoardDatabase::class.java)
            .allowMainThreadQueries()
            .build()
            .also { dbsToClose += it }

        val supabase = mockk<SupabaseClient>(relaxed = true)
        every { supabase.currentUserId } returns null
        val realtimeSync = mockk<SupabaseRealtimeSync>(relaxed = true)
        val networkMonitor = mockk<NetworkMonitor>(relaxed = true)
        val syncManager = mockk<SyncManager>(relaxed = true)
        val reconciler = SyncReconciler(
            localDb = db,
            usuarioDao = db.usuarioDao(),
            perfilPublicoDao = db.perfilPublicoDao(),
            publicacionDao = db.publicacionDao(),
            comentarioDao = db.comentarioDao(),
            chatDao = db.chatDao(),
            mensajeChatDao = db.mensajeChatDao(),
            historiaDao = db.historiaDao(),
            comunidadDao = db.comunidadDao(),
            invitacionDao = db.invitacionDao(),
            syncOperationDao = db.syncOperationDao()
        )

        db.usuarioDao().upsert(
            UsuarioEntity(
                uid = PasswordHasher.INITIAL_ADMIN_UID,
                username = PasswordHasher.INITIAL_ADMIN_USERNAME,
                rol = RolUsuario.ADMIN.name,
                fechaAltaMillis = 1000L,
                activo = true,
                esCuentaRemota = false
            )
        )
        db.sesionLocalDao().guardarSesion(SesionLocalEntity(uid = PasswordHasher.INITIAL_ADMIN_UID))

        val repo = MuroRepositoryImpl(
            supabase = supabase,
            realtimeSync = realtimeSync,
            networkMonitor = networkMonitor,
            localDb = db,
            sesionLocalDao = db.sesionLocalDao(),
            usuarioDao = db.usuarioDao(),
            publicacionDao = db.publicacionDao(),
            comentarioDao = db.comentarioDao(),
            syncOperationDao = db.syncOperationDao(),
            pendingUploadDao = db.pendingUploadDao(),
            syncManager = syncManager,
            syncReconciler = reconciler
        )

        val creada = repo.crearPublicacion(
            idDocumento = "pub_offline_1",
            titulo = "Aviso sin red",
            texto = "Guardado en outbox",
            tipo = TipoPublicacion.TEXTO,
            url = null,
            categoria = CategoriaPublicacion.AVISO
        )
        assertTrue(creada.isSuccess)
        verify(atLeast = 1) { syncManager.programarSincronizacion() }

        var ops = db.syncOperationDao().obtenerPorEntidad(SyncEntityType.PUBLICACION.name, "pub_offline_1")
        assertEquals(1, ops.size)
        assertEquals(SyncOpType.CREATE.name, ops.first().operationType)
        assertEquals(SyncStatus.ESPERANDO_AUTH.name, ops.first().status)

        // Destacar mientras CREATE sigue en cola debe actualizar el payload CREATE en lugar de duplicar
        val destacadaRes = repo.alternarDestacada("pub_offline_1", true)
        assertTrue(destacadaRes.isSuccess)
        ops = db.syncOperationDao().obtenerPorEntidad(SyncEntityType.PUBLICACION.name, "pub_offline_1")
        assertEquals(1, ops.size)
        assertTrue(SyncJson.decode<PublicacionCreatePayload>(ops.first().payloadJson).destacada)

        // Eliminar antes de subir debe limpiar tanto la fila local como la operación CREATE pendiente
        val elimRes = repo.eliminarPublicacion("pub_offline_1")
        assertTrue(elimRes.isSuccess)
        assertNull(db.publicacionDao().obtenerPorId("pub_offline_1"))
        assertTrue(db.syncOperationDao().obtenerPorEntidad(SyncEntityType.PUBLICACION.name, "pub_offline_1").isEmpty())
    }

    @Test
    fun `migracion 2 a 3 conserva chats previos y crea historias y comunidades`() = runTest {
        val dbName = "deptboard_migration_v2_v3_test.db"
        context.deleteDatabase(dbName)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `sesion_local` (`id` INTEGER NOT NULL, `uid` TEXT, PRIMARY KEY(`id`))")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `usuarios` (
                                `uid` TEXT NOT NULL, `username` TEXT NOT NULL, `rol` TEXT NOT NULL,
                                `fechaAltaMillis` INTEGER NOT NULL, `activo` INTEGER NOT NULL,
                                `nombreVisible` TEXT, `fotoUrl` TEXT, `fcmToken` TEXT,
                                `passwordSalt` TEXT, `passwordHash` TEXT, `esCuentaFirebase` INTEGER NOT NULL,
                                `firebaseUid` TEXT, `codigoInvitacionUsado` TEXT,
                                `syncStatus` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL,
                                PRIMARY KEY(`uid`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_usuarios_username` ON `usuarios` (`username`)")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `perfiles_publicos` (
                                `uid` TEXT NOT NULL, `username` TEXT NOT NULL, `nombreVisible` TEXT,
                                `fotoUrl` TEXT, `rol` TEXT NOT NULL,
                                `syncStatus` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL,
                                PRIMARY KEY(`uid`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `publicaciones` (
                                `id` TEXT NOT NULL, `autorId` TEXT NOT NULL, `titulo` TEXT NOT NULL,
                                `texto` TEXT NOT NULL, `tipo` TEXT NOT NULL, `url` TEXT,
                                `categoria` TEXT NOT NULL, `fechaMillis` INTEGER NOT NULL,
                                `destacada` INTEGER NOT NULL, `syncStatus` TEXT NOT NULL,
                                `eliminadoLocalmente` INTEGER NOT NULL, `updatedAtMillis` INTEGER NOT NULL,
                                PRIMARY KEY(`id`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `comentarios` (
                                `id` TEXT NOT NULL, `publicacionId` TEXT NOT NULL, `autorId` TEXT NOT NULL,
                                `texto` TEXT NOT NULL, `fechaMillis` INTEGER NOT NULL,
                                `syncStatus` TEXT NOT NULL, `eliminadoLocalmente` INTEGER NOT NULL,
                                `updatedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`id`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_comentarios_publicacionId` ON `comentarios` (`publicacionId`)")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `chats` (
                                `id` TEXT NOT NULL, `nombre` TEXT NOT NULL, `tipo` TEXT NOT NULL,
                                `miembros` TEXT NOT NULL, `syncStatus` TEXT NOT NULL,
                                `eliminadoLocalmente` INTEGER NOT NULL, `updatedAtMillis` INTEGER NOT NULL,
                                PRIMARY KEY(`id`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `mensajes_chat` (
                                `id` TEXT NOT NULL, `chatId` TEXT NOT NULL, `autorId` TEXT NOT NULL,
                                `texto` TEXT NOT NULL, `tipo` TEXT NOT NULL, `url` TEXT,
                                `fechaMillis` INTEGER NOT NULL, `syncStatus` TEXT NOT NULL,
                                `eliminadoLocalmente` INTEGER NOT NULL, `updatedAtMillis` INTEGER NOT NULL,
                                PRIMARY KEY(`id`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_mensajes_chat_chatId` ON `mensajes_chat` (`chatId`)")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `invitaciones` (
                                `codigo` TEXT NOT NULL, `creadaPor` TEXT NOT NULL, `usada` INTEGER NOT NULL,
                                `rolAsignado` TEXT NOT NULL, `syncStatus` TEXT NOT NULL,
                                `eliminadoLocalmente` INTEGER NOT NULL, `updatedAtMillis` INTEGER NOT NULL,
                                PRIMARY KEY(`codigo`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `sync_operations` (
                                `id` TEXT NOT NULL, `entityType` TEXT NOT NULL, `entityId` TEXT NOT NULL,
                                `parentId` TEXT, `operationType` TEXT NOT NULL, `payloadJson` TEXT NOT NULL,
                                `ownerLocalUid` TEXT NOT NULL, `status` TEXT NOT NULL, `retryCount` INTEGER NOT NULL,
                                `lastError` TEXT, `createdAtMillis` INTEGER NOT NULL, `updatedAtMillis` INTEGER NOT NULL,
                                PRIMARY KEY(`id`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sync_operations_status` ON `sync_operations` (`status`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sync_operations_entityType_entityId` ON `sync_operations` (`entityType`, `entityId`)")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `pending_uploads` (
                                `id` TEXT NOT NULL, `entityType` TEXT NOT NULL, `entityId` TEXT NOT NULL,
                                `parentId` TEXT, `ownerLocalUid` TEXT NOT NULL, `localFilePath` TEXT NOT NULL,
                                `storagePath` TEXT NOT NULL, `remoteDownloadUrl` TEXT, `status` TEXT NOT NULL,
                                `retryCount` INTEGER NOT NULL, `lastError` TEXT,
                                `createdAtMillis` INTEGER NOT NULL, `updatedAtMillis` INTEGER NOT NULL,
                                PRIMARY KEY(`id`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_uploads_status` ON `pending_uploads` (`status`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_uploads_entityType_entityId` ON `pending_uploads` (`entityType`, `entityId`)")

                        db.execSQL(
                            "INSERT INTO `chats` (`id`, `nombre`, `tipo`, `miembros`, `syncStatus`, `eliminadoLocalmente`, `updatedAtMillis`) " +
                                "VALUES ('general', 'Chat general del departamento', 'GENERAL', '[\"admin_yandry\"]', 'SINCRONIZADO', 0, 1000)"
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.close()
        helper.close()

        val migratedDb = Room.databaseBuilder(context, DeptBoardDatabase::class.java, dbName)
            .addMigrations(DeptBoardDatabase.MIGRATION_1_2, DeptBoardDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
            .also { dbsToClose += it }

        val chat = migratedDb.chatDao().obtenerPorId("general")
        assertNotNull(chat)
        assertEquals(0L, chat?.ultimoMensajeMillis)
        assertNull(chat?.comunidadId)

        val ahora = System.currentTimeMillis()
        migratedDb.historiaDao().upsert(
            HistoriaEntity(
                id = "his_test_1",
                autorId = "admin_yandry",
                tipo = TipoHistoria.TEXTO.name,
                texto = "Estado de prueba",
                colorFondoArgb = 0xFF008069,
                fechaMillis = ahora,
                expiraMillis = ahora + 86_400_000L,
                syncStatus = SyncStatus.PENDIENTE.name,
                updatedAtMillis = ahora
            )
        )
        migratedDb.comunidadDao().upsert(
            ComunidadEntity(
                id = "com_test_1",
                nombre = "Soporte TI",
                descripcion = "Canal interno",
                creadorId = "admin_yandry",
                canalAvisosId = "chat_avisos_1",
                gruposIds = listOf("chat_grupo_1"),
                miembros = listOf("admin_yandry"),
                fechaMillis = ahora,
                syncStatus = SyncStatus.PENDIENTE.name,
                updatedAtMillis = ahora
            )
        )

        assertNotNull(migratedDb.historiaDao().obtenerPorId("his_test_1"))
        assertNotNull(migratedDb.comunidadDao().obtenerPorId("com_test_1"))
        context.deleteDatabase(dbName)
    }

    @Test
    fun `reconciler protege historias y comunidades pendientes ante snapshot remoto`() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, DeptBoardDatabase::class.java)
            .allowMainThreadQueries()
            .build()
            .also { dbsToClose += it }

        val reconciler = SyncReconciler(
            localDb = db,
            usuarioDao = db.usuarioDao(),
            perfilPublicoDao = db.perfilPublicoDao(),
            publicacionDao = db.publicacionDao(),
            comentarioDao = db.comentarioDao(),
            chatDao = db.chatDao(),
            mensajeChatDao = db.mensajeChatDao(),
            historiaDao = db.historiaDao(),
            comunidadDao = db.comunidadDao(),
            invitacionDao = db.invitacionDao(),
            syncOperationDao = db.syncOperationDao()
        )

        val ahora = System.currentTimeMillis()
        db.historiaDao().upsert(
            HistoriaEntity(
                id = "his_local",
                autorId = "admin_yandry",
                tipo = TipoHistoria.TEXTO.name,
                texto = "Offline",
                colorFondoArgb = 0xFF008069,
                fechaMillis = ahora,
                expiraMillis = ahora + 60_000L,
                syncStatus = SyncStatus.PENDIENTE.name,
                updatedAtMillis = ahora
            )
        )
        db.syncOperationDao().upsert(
            SyncOperationEntity(
                id = "op_his",
                entityType = SyncEntityType.HISTORIA.name,
                entityId = "his_local",
                operationType = SyncOpType.CREATE.name,
                payloadJson = "{}",
                ownerLocalUid = "admin_yandry",
                status = SyncStatus.PENDIENTE.name,
                createdAtMillis = ahora,
                updatedAtMillis = ahora
            )
        )

        reconciler.reconciliarHistorias(
            remotas = listOf(
                Historia(
                    id = "his_remota",
                    autorId = "otro",
                    tipo = TipoHistoria.TEXTO,
                    texto = "Desde otro móvil",
                    colorFondoArgb = 0xFF075E54,
                    fechaMillis = ahora,
                    expiraMillis = ahora + 120_000L
                )
            ),
            isFromCache = false
        )

        assertNotNull(db.historiaDao().obtenerPorId("his_local"))
        assertNotNull(db.historiaDao().obtenerPorId("his_remota"))

        db.comunidadDao().upsert(
            ComunidadEntity(
                id = "com_local",
                nombre = "Guardia",
                descripcion = "Local",
                creadorId = "admin_yandry",
                canalAvisosId = "av_1",
                gruposIds = emptyList(),
                miembros = listOf("admin_yandry"),
                fechaMillis = ahora,
                syncStatus = SyncStatus.PENDIENTE.name,
                updatedAtMillis = ahora
            )
        )
        db.syncOperationDao().upsert(
            SyncOperationEntity(
                id = "op_com",
                entityType = SyncEntityType.COMUNIDAD.name,
                entityId = "com_local",
                operationType = SyncOpType.CREATE.name,
                payloadJson = "{}",
                ownerLocalUid = "admin_yandry",
                status = SyncStatus.PENDIENTE.name,
                createdAtMillis = ahora,
                updatedAtMillis = ahora
            )
        )

        reconciler.reconciliarComunidades(
            remotas = listOf(
                Comunidad(
                    id = "com_remota",
                    nombre = "Operaciones",
                    descripcion = "Nube",
                    creadorId = "otro",
                    canalAvisosId = "av_2",
                    gruposIds = listOf("g_2"),
                    miembros = listOf("otro", "admin_yandry"),
                    fechaMillis = ahora
                )
            ),
            isFromCache = false
        )

        assertNotNull(db.comunidadDao().obtenerPorId("com_local"))
        assertNotNull(db.comunidadDao().obtenerPorId("com_remota"))
    }
}
