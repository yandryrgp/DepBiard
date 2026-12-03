package com.example.data.repository

import androidx.room.withTransaction
import com.example.core.Constantes
import com.example.core.DeptBoardException
import com.example.core.NetworkMonitor
import com.example.core.OperationType
import com.example.core.SyncManager
import com.example.core.SyncReconciler
import com.example.core.logSupabaseError
import com.example.data.local.ChatDao
import com.example.data.local.ChatEntity
import com.example.data.local.DeptBoardDatabase
import com.example.data.local.DeptBoardDatabaseSeeder
import com.example.data.local.MensajeChatDao
import com.example.data.local.MensajeChatEntity
import com.example.data.local.PendingUploadDao
import com.example.data.local.SesionLocalDao
import com.example.data.local.SyncOperationDao
import com.example.data.local.SyncOperationEntity
import com.example.data.local.UsuarioDao
import com.example.data.remote.supabase.SupabaseChatDto
import com.example.data.remote.supabase.SupabaseClient
import com.example.data.remote.supabase.SupabaseMensajeChatDto
import com.example.data.remote.supabase.SupabaseRealtimeSync
import com.example.data.sync.ChatCreatePayload
import com.example.data.sync.DeleteEntityPayload
import com.example.data.sync.MensajeCreatePayload
import com.example.data.sync.SyncJson
import com.example.domain.model.Chat
import com.example.domain.model.MensajeChat
import com.example.domain.model.RolUsuario
import com.example.domain.model.SyncEntityType
import com.example.domain.model.SyncOpType
import com.example.domain.model.SyncStatus
import com.example.domain.model.TipoChat
import com.example.domain.model.TipoMensaje
import com.example.domain.repository.ChatRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChatRepositoryImpl @Inject constructor(
    private val supabase: SupabaseClient,
    private val realtimeSync: SupabaseRealtimeSync,
    private val networkMonitor: NetworkMonitor,
    private val localDb: DeptBoardDatabase,
    private val seeder: DeptBoardDatabaseSeeder,
    private val sesionLocalDao: SesionLocalDao,
    private val usuarioDao: UsuarioDao,
    private val chatDao: ChatDao,
    private val mensajeChatDao: MensajeChatDao,
    private val syncOperationDao: SyncOperationDao,
    private val pendingUploadDao: PendingUploadDao,
    private val syncManager: SyncManager,
    private val syncReconciler: SyncReconciler
) : ChatRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observarChats(uid: String): Flow<List<Chat>> = channelFlow {
        seeder.asegurarDatosIniciales()

        val syncJob = launch {
            combine(
                syncManager.observarRemoteUid(),
                networkMonitor.isConnected
            ) { remoteUid, conectado -> remoteUid to conectado }
                .flatMapLatest { (remoteUid, conectado) ->
                    if (conectado && supabase.config.estaConfigurado && remoteUid != null) {
                        realtimeSync.observarRefrescosTabla(Constantes.TABLA_CHATS).conflate()
                    } else {
                        emptyFlow()
                    }
                }
                .collect {
                    runCatching {
                        val chats = supabase.selectList<SupabaseChatDto>(
                            table = Constantes.TABLA_CHATS,
                            query = "select=*&order=ultimo_mensaje_millis.desc"
                        ).map { it.toDomain() }
                        syncReconciler.reconciliarChats(
                            remotos = chats,
                            isFromCache = false,
                            tiposParaBorrado = setOf(
                                TipoChat.GENERAL.name,
                                TipoChat.EQUIPO.name,
                                TipoChat.COMUNIDAD.name
                            )
                        )
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        logSupabaseError(err, OperationType.LIST, Constantes.TABLA_CHATS, supabase.currentUserId)
                    }
                }
        }

        chatDao.observarTodos()
            .map { entidades ->
                val usuarioActual = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
                val esAdmin = usuarioActual?.rol == RolUsuario.ADMIN
                entidades.map { it.toDomain() }
                    .filter { chat ->
                        chat.tipo == TipoChat.GENERAL || esAdmin || chat.incluyeUsuario(usuarioActual)
                    }
                    .sortedWith(
                        compareBy<Chat> { it.tipo != TipoChat.GENERAL }
                            .thenByDescending { it.ultimoMensajeMillis }
                            .thenBy { it.nombre.lowercase() }
                    )
            }
            .collect { send(it) }

        syncJob.cancel()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observarMensajes(chatId: String): Flow<List<MensajeChat>> = channelFlow {
        val syncJob = launch {
            combine(
                syncManager.observarRemoteUid(),
                networkMonitor.isConnected
            ) { remoteUid, conectado -> remoteUid to conectado }
                .flatMapLatest { (remoteUid, conectado) ->
                    if (conectado &&
                        supabase.config.estaConfigurado &&
                        remoteUid != null &&
                        chatId.isNotBlank()
                    ) {
                        realtimeSync.observarRefrescosTabla(Constantes.TABLA_MENSAJES_CHAT).conflate()
                    } else {
                        emptyFlow()
                    }
                }
                .collect {
                    runCatching {
                        val remotos = supabase.selectList<SupabaseMensajeChatDto>(
                            table = Constantes.TABLA_MENSAJES_CHAT,
                            query = "select=*&chat_id=eq.${supabase.encodeQuery(chatId)}&order=fecha_millis.asc,id.asc"
                        ).map { it.toDomain() }
                        syncReconciler.reconciliarMensajes(
                            chatId = chatId,
                            remotos = remotos,
                            isFromCache = false
                        )
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        logSupabaseError(err, OperationType.LIST, "${Constantes.TABLA_MENSAJES_CHAT}/$chatId", supabase.currentUserId)
                    }
                }
        }

        mensajeChatDao.observarPorChat(chatId)
            .map { lista -> lista.map { it.toDomain() } }
            .collect { send(it) }

        syncJob.cancel()
    }

    override suspend fun asegurarChatGeneral() {
        seeder.asegurarDatosIniciales()
        val uid = sesionLocalDao.obtenerUid() ?: supabase.currentUserId ?: return
        val ahora = System.currentTimeMillis()
        val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

        localDb.withTransaction {
            val existente = chatDao.obtenerPorId(Constantes.CHAT_GENERAL_ID)
            if (existente == null) {
                chatDao.upsert(
                    ChatEntity(
                        id = Constantes.CHAT_GENERAL_ID,
                        nombre = Constantes.CHAT_GENERAL_NOMBRE,
                        tipo = TipoChat.GENERAL.name,
                        miembros = listOf(uid),
                        syncStatus = estadoInicial.name,
                        eliminadoLocalmente = false,
                        updatedAtMillis = ahora
                    )
                )
            }
            val yaEnCola = syncOperationDao.contarPorEntidad(
                SyncEntityType.CHAT.name,
                Constantes.CHAT_GENERAL_ID
            ) > 0
            if (!yaEnCola && (existente == null || existente.syncStatus != SyncStatus.SINCRONIZADO.name)) {
                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.CHAT.name,
                        entityId = Constantes.CHAT_GENERAL_ID,
                        parentId = null,
                        operationType = SyncOpType.CREATE.name,
                        payloadJson = SyncJson.encode(
                            ChatCreatePayload(
                                nombre = Constantes.CHAT_GENERAL_NOMBRE,
                                tipo = TipoChat.GENERAL.name,
                                miembros = listOf(uid)
                            )
                        ),
                        ownerLocalUid = uid,
                        status = estadoInicial.name,
                        retryCount = 0,
                        lastError = null,
                        createdAtMillis = ahora,
                        updatedAtMillis = ahora
                    )
                )
            }
        }
        syncManager.programarSincronizacion()
    }

    override suspend fun crearChatEquipo(nombre: String, miembrosUids: List<String>): Result<String> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuarioActual = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
            if (usuarioActual == null || !usuarioActual.activo) {
                return Result.failure(DeptBoardException.SinPermiso())
            }
            val miembrosFinales = (miembrosUids + uid).distinct().take(100)
            val nuevoId = UUID.randomUUID().toString().replace("-", "").take(20)
            val nombreLimpio = nombre.trim()
            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

            localDb.withTransaction {
                chatDao.upsert(
                    ChatEntity(
                        id = nuevoId,
                        nombre = nombreLimpio,
                        tipo = TipoChat.EQUIPO.name,
                        miembros = miembrosFinales,
                        creadorId = uid,
                        syncStatus = estadoInicial.name,
                        eliminadoLocalmente = false,
                        updatedAtMillis = ahora
                    )
                )
                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.CHAT.name,
                        entityId = nuevoId,
                        parentId = null,
                        operationType = SyncOpType.CREATE.name,
                        payloadJson = SyncJson.encode(
                            ChatCreatePayload(
                                nombre = nombreLimpio,
                                tipo = TipoChat.EQUIPO.name,
                                miembros = miembrosFinales,
                                creadorId = uid
                            )
                        ),
                        ownerLocalUid = uid,
                        status = estadoInicial.name,
                        retryCount = 0,
                        lastError = null,
                        createdAtMillis = ahora,
                        updatedAtMillis = ahora
                    )
                )
            }

            syncManager.programarSincronizacion()
            Result.success(nuevoId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.CREATE, Constantes.TABLA_CHATS, supabase.currentUserId)
            Result.failure(e)
        }
    }

    override suspend fun eliminarChat(chatId: String): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuario = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val chat = chatDao.obtenerPorId(chatId)
                ?: return Result.failure(IllegalArgumentException("El chat ya no existe."))

            val esChatEliminable = chat.tipo == TipoChat.EQUIPO.name ||
                chat.tipo == TipoChat.COMUNIDAD.name
            val esCreador = usuario.activo && chat.creadorId?.let(usuario::coincideConAutor) == true
            if (!esChatEliminable || !esCreador || chatId == Constantes.CHAT_GENERAL_ID) {
                return Result.failure(DeptBoardException.SinPermiso())
            }

            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) {
                SyncStatus.PENDIENTE
            } else {
                SyncStatus.ESPERANDO_AUTH
            }
            val archivosLocales = mutableListOf<String>()

            localDb.withTransaction {
                val operacionesChat = syncOperationDao.obtenerPorEntidad(SyncEntityType.CHAT.name, chatId)
                val fechaDelete = maxOf(ahora, (operacionesChat.maxOfOrNull { it.createdAtMillis } ?: 0L) + 1L)
                val uploads = pendingUploadDao.obtenerPorParentId(chatId)
                archivosLocales += uploads.map { it.localFilePath }
                pendingUploadDao.eliminarPorParentId(chatId)
                syncOperationDao.eliminarPorParentId(chatId)
                mensajeChatDao.eliminarMensajesPorChat(chatId)

                // Conserva CREATE si todavía está en cola: primero se crea remotamente y
                // después se ejecuta DELETE. Así no se pierde una creación en vuelo.
                chatDao.marcarEliminadoLocalmente(chatId, estadoInicial.name, ahora)
                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.CHAT.name,
                        entityId = chatId,
                        parentId = null,
                        operationType = SyncOpType.DELETE.name,
                        payloadJson = SyncJson.encode(DeleteEntityPayload(chatId, null)),
                        ownerLocalUid = uid,
                        status = estadoInicial.name,
                        retryCount = 0,
                        lastError = null,
                        createdAtMillis = fechaDelete,
                        updatedAtMillis = fechaDelete
                    )
                )
            }

            archivosLocales.forEach { path -> runCatching { File(path).delete() } }
            syncManager.programarSincronizacion()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.DELETE, "${Constantes.TABLA_CHATS}/$chatId", supabase.currentUserId)
            Result.failure(e)
        }
    }

    override suspend fun enviarMensajeTexto(chatId: String, texto: String): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuarioActual = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
            if (usuarioActual == null || !usuarioActual.activo) {
                return Result.failure(DeptBoardException.SinPermiso())
            }
            val nuevoId = UUID.randomUUID().toString().replace("-", "").take(20)
            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

            localDb.withTransaction {
                val fechaMensaje = siguienteFechaMensaje(chatId, ahora)
                mensajeChatDao.upsert(
                    MensajeChatEntity(
                        id = nuevoId,
                        chatId = chatId,
                        autorId = uid,
                        texto = texto,
                        tipo = TipoMensaje.TEXTO.name,
                        url = null,
                        fechaMillis = fechaMensaje,
                        syncStatus = estadoInicial.name,
                        eliminadoLocalmente = false,
                        updatedAtMillis = ahora
                    )
                )
                chatDao.actualizarUltimoMensaje(
                    chatId = chatId,
                    texto = texto,
                    fechaMillis = fechaMensaje,
                    autorId = uid,
                    updatedAt = ahora
                )
                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.MENSAJE.name,
                        entityId = nuevoId,
                        parentId = chatId,
                        operationType = SyncOpType.CREATE.name,
                        payloadJson = SyncJson.encode(
                            MensajeCreatePayload(
                                chatId = chatId,
                                autorId = uid,
                                texto = texto,
                                tipo = TipoMensaje.TEXTO.name,
                                url = null
                            )
                        ),
                        ownerLocalUid = uid,
                        status = estadoInicial.name,
                        retryCount = 0,
                        lastError = null,
                        createdAtMillis = ahora,
                        updatedAtMillis = ahora
                    )
                )
            }

            syncManager.programarSincronizacion()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.CREATE, "${Constantes.TABLA_MENSAJES_CHAT}/$chatId", supabase.currentUserId)
            Result.failure(e)
        }
    }

    override suspend fun enviarMensajeImagen(
        chatId: String,
        mensajeId: String,
        urlImagen: String,
        pieFoto: String
    ): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuarioActual = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
            if (usuarioActual == null || !usuarioActual.activo) {
                return Result.failure(DeptBoardException.SinPermiso())
            }
            val pieLimpio = pieFoto.trim()
            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

            localDb.withTransaction {
                val fechaMensaje = siguienteFechaMensaje(chatId, ahora)
                mensajeChatDao.upsert(
                    MensajeChatEntity(
                        id = mensajeId,
                        chatId = chatId,
                        autorId = uid,
                        texto = pieLimpio,
                        tipo = TipoMensaje.IMAGEN.name,
                        url = urlImagen,
                        fechaMillis = fechaMensaje,
                        syncStatus = estadoInicial.name,
                        eliminadoLocalmente = false,
                        updatedAtMillis = ahora
                    )
                )
                val preview = pieLimpio.ifBlank { "Foto" }
                chatDao.actualizarUltimoMensaje(
                    chatId = chatId,
                    texto = preview,
                    fechaMillis = fechaMensaje,
                    autorId = uid,
                    updatedAt = ahora
                )
                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.MENSAJE.name,
                        entityId = mensajeId,
                        parentId = chatId,
                        operationType = SyncOpType.CREATE.name,
                        payloadJson = SyncJson.encode(
                            MensajeCreatePayload(
                                chatId = chatId,
                                autorId = uid,
                                texto = pieLimpio,
                                tipo = TipoMensaje.IMAGEN.name,
                                url = urlImagen
                            )
                        ),
                        ownerLocalUid = uid,
                        status = estadoInicial.name,
                        retryCount = 0,
                        lastError = null,
                        createdAtMillis = ahora,
                        updatedAtMillis = ahora
                    )
                )
            }

            syncManager.programarSincronizacion()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.CREATE, "${Constantes.TABLA_MENSAJES_CHAT}/$mensajeId", supabase.currentUserId)
            Result.failure(e)
        }
    }

    private suspend fun siguienteFechaMensaje(chatId: String, ahora: Long): Long {
        val ultimaFecha = mensajeChatDao.obtenerPorChatOnce(chatId).maxOfOrNull { it.fechaMillis }
        return maxOf(ahora, (ultimaFecha ?: 0L) + 1L)
    }

    override suspend fun eliminarMensaje(chatId: String, mensajeId: String): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuario = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
            val chat = chatDao.obtenerPorId(chatId)
            val mensaje = mensajeChatDao.obtenerPorId(mensajeId)
            val esCreadorChat = chat?.creadorId?.let { creadorId ->
                usuario?.coincideConAutor(creadorId) == true
            } == true
            val puedeEliminar = usuario != null && usuario.activo && mensaje != null &&
                (usuario.rol == RolUsuario.ADMIN || esCreadorChat || usuario.coincideConAutor(mensaje.autorId))
            if (!puedeEliminar) {
                return Result.failure(DeptBoardException.SinPermiso())
            }

            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH
            var archivoLocalAEliminar: String? = null

            localDb.withTransaction {
                val ops = syncOperationDao.obtenerPorEntidad(SyncEntityType.MENSAJE.name, mensajeId)
                val eraCreateSinSubir = ops.any { it.operationType == SyncOpType.CREATE.name }
                syncOperationDao.eliminarPorEntidad(SyncEntityType.MENSAJE.name, mensajeId)

                val upload = pendingUploadDao.obtenerPorEntidad(SyncEntityType.MENSAJE.name, mensajeId)
                if (upload != null) {
                    archivoLocalAEliminar = upload.localFilePath
                    pendingUploadDao.eliminarPorId(upload.id)
                }

                if (eraCreateSinSubir) {
                    mensajeChatDao.eliminarPorId(mensajeId)
                } else {
                    mensajeChatDao.marcarEliminadoLocalmente(mensajeId, estadoInicial.name, ahora)
                    syncOperationDao.upsert(
                        SyncOperationEntity(
                            id = UUID.randomUUID().toString().replace("-", "").take(20),
                            entityType = SyncEntityType.MENSAJE.name,
                            entityId = mensajeId,
                            parentId = chatId,
                            operationType = SyncOpType.DELETE.name,
                            payloadJson = SyncJson.encode(DeleteEntityPayload(mensajeId, chatId)),
                            ownerLocalUid = uid,
                            status = estadoInicial.name,
                            retryCount = 0,
                            lastError = null,
                            createdAtMillis = ahora,
                            updatedAtMillis = ahora
                        )
                    )
                }
            }

            archivoLocalAEliminar?.let { path -> runCatching { File(path).delete() } }
            syncManager.programarSincronizacion()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.DELETE, "${Constantes.TABLA_MENSAJES_CHAT}/$mensajeId", supabase.currentUserId)
            Result.failure(e)
        }
    }
}
