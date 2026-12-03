package com.example.data.repository

import androidx.room.withTransaction
import com.example.core.Constantes
import com.example.core.DeptBoardException
import com.example.core.NetworkMonitor
import com.example.core.OperationType
import com.example.core.SyncManager
import com.example.core.SyncReconciler
import com.example.core.logSupabaseError
import com.example.data.local.ComentarioDao
import com.example.data.local.ComentarioEntity
import com.example.data.local.DeptBoardDatabase
import com.example.data.local.PendingUploadDao
import com.example.data.local.PublicacionDao
import com.example.data.local.PublicacionEntity
import com.example.data.local.SesionLocalDao
import com.example.data.local.SyncOperationDao
import com.example.data.local.SyncOperationEntity
import com.example.data.local.UsuarioDao
import com.example.data.remote.supabase.SupabaseClient
import com.example.data.remote.supabase.SupabaseComentarioDto
import com.example.data.remote.supabase.SupabasePublicacionDto
import com.example.data.remote.supabase.SupabaseRealtimeSync
import com.example.data.sync.ComentarioCreatePayload
import com.example.data.sync.DeleteEntityPayload
import com.example.data.sync.PublicacionCreatePayload
import com.example.data.sync.PublicacionUpdateDestacadaPayload
import com.example.data.sync.SyncJson
import com.example.domain.model.CategoriaPublicacion
import com.example.domain.model.Comentario
import com.example.domain.model.Publicacion
import com.example.domain.model.RolUsuario
import com.example.domain.model.SyncEntityType
import com.example.domain.model.SyncOpType
import com.example.domain.model.SyncStatus
import com.example.domain.model.TipoPublicacion
import com.example.domain.repository.MuroRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MuroRepositoryImpl @Inject constructor(
    private val supabase: SupabaseClient,
    private val realtimeSync: SupabaseRealtimeSync,
    private val networkMonitor: NetworkMonitor,
    private val localDb: DeptBoardDatabase,
    private val sesionLocalDao: SesionLocalDao,
    private val usuarioDao: UsuarioDao,
    private val publicacionDao: PublicacionDao,
    private val comentarioDao: ComentarioDao,
    private val syncOperationDao: SyncOperationDao,
    private val pendingUploadDao: PendingUploadDao,
    private val syncManager: SyncManager,
    private val syncReconciler: SyncReconciler
) : MuroRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observarPublicaciones(categoria: CategoriaPublicacion?): Flow<List<Publicacion>> = channelFlow {
        val syncJob = launch {
            combine(
                syncManager.observarRemoteUid(),
                networkMonitor.isConnected
            ) { remoteUid, conectado -> remoteUid to conectado }
                .flatMapLatest { (remoteUid, conectado) ->
                    if (conectado && supabase.config.estaConfigurado && remoteUid != null) {
                        realtimeSync.observarRefrescosTabla(Constantes.TABLA_PUBLICACIONES)
                    } else {
                        emptyFlow()
                    }
                }
                .collect {
                    runCatching {
                        val query = if (categoria != null) {
                            "select=*&categoria=eq.${supabase.encodeQuery(categoria.name)}&order=fecha_millis.desc"
                        } else {
                            "select=*&order=destacada.desc,fecha_millis.desc"
                        }
                        val remotas = supabase.selectList<SupabasePublicacionDto>(
                            table = Constantes.TABLA_PUBLICACIONES,
                            query = query
                        ).map { it.toDomain() }
                        syncReconciler.reconciliarPublicaciones(
                            remotas = remotas,
                            categoriaFiltro = categoria,
                            isFromCache = false
                        )
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        logSupabaseError(err, OperationType.LIST, Constantes.TABLA_PUBLICACIONES, supabase.currentUserId)
                    }
                }
        }

        val localFlow = if (categoria != null) {
            publicacionDao.observarPorCategoria(categoria.name)
        } else {
            publicacionDao.observarTodas()
        }

        localFlow.map { lista -> lista.map { it.toDomain() } }
            .collect { send(it) }

        syncJob.cancel()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observarPublicacion(publicacionId: String): Flow<Publicacion?> = channelFlow {
        val syncJob = launch {
            combine(
                syncManager.observarRemoteUid(),
                networkMonitor.isConnected
            ) { remoteUid, conectado -> remoteUid to conectado }
                .flatMapLatest { (remoteUid, conectado) ->
                    if (conectado &&
                        supabase.config.estaConfigurado &&
                        remoteUid != null &&
                        publicacionId.isNotBlank()
                    ) {
                        realtimeSync.observarRefrescosTabla(Constantes.TABLA_PUBLICACIONES)
                    } else {
                        emptyFlow()
                    }
                }
                .collect {
                    runCatching {
                        val remota = supabase.selectSingleOrNull<SupabasePublicacionDto>(
                            table = Constantes.TABLA_PUBLICACIONES,
                            query = "select=*&id=eq.${supabase.encodeQuery(publicacionId)}"
                        )?.toDomain()
                        syncReconciler.reconciliarPublicacion(
                            publicacionId = publicacionId,
                            remota = remota,
                            existeEnServidor = remota != null,
                            isFromCache = false
                        )
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        logSupabaseError(err, OperationType.GET, "${Constantes.TABLA_PUBLICACIONES}/$publicacionId", supabase.currentUserId)
                    }
                }
        }

        publicacionDao.observarPorId(publicacionId)
            .map { it?.toDomain() }
            .collect { send(it) }

        syncJob.cancel()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observarComentarios(publicacionId: String): Flow<List<Comentario>> = channelFlow {
        val syncJob = launch {
            combine(
                syncManager.observarRemoteUid(),
                networkMonitor.isConnected
            ) { remoteUid, conectado -> remoteUid to conectado }
                .flatMapLatest { (remoteUid, conectado) ->
                    if (conectado &&
                        supabase.config.estaConfigurado &&
                        remoteUid != null &&
                        publicacionId.isNotBlank()
                    ) {
                        realtimeSync.observarRefrescosTabla(Constantes.TABLA_COMENTARIOS)
                    } else {
                        emptyFlow()
                    }
                }
                .collect {
                    runCatching {
                        val remotos = supabase.selectList<SupabaseComentarioDto>(
                            table = Constantes.TABLA_COMENTARIOS,
                            query = "select=*&publicacion_id=eq.${supabase.encodeQuery(publicacionId)}&order=fecha_millis.asc"
                        ).map { it.toDomain() }
                        syncReconciler.reconciliarComentarios(
                            publicacionId = publicacionId,
                            remotos = remotos,
                            isFromCache = false
                        )
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        logSupabaseError(err, OperationType.LIST, Constantes.TABLA_COMENTARIOS, supabase.currentUserId)
                    }
                }
        }

        comentarioDao.observarPorPublicacion(publicacionId)
            .map { lista -> lista.map { it.toDomain() } }
            .collect { send(it) }

        syncJob.cancel()
    }

    override suspend fun crearPublicacion(
        idDocumento: String,
        titulo: String,
        texto: String,
        tipo: TipoPublicacion,
        url: String?,
        categoria: CategoriaPublicacion
    ): Result<String> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.failure(DeptBoardException.SinPermiso())

            val usuarioActual = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
            if (usuarioActual == null || !usuarioActual.activo || !usuarioActual.rol.puedePublicarEnMuro) {
                return Result.failure(
                    DeptBoardException.SinPermiso("Solo administradores o editores activos pueden publicar en el muro.")
                )
            }

            val finalId = idDocumento.takeIf { it.isNotBlank() }
                ?: UUID.randomUUID().toString().replace("-", "").take(20)
            val urlLimpia = url?.takeIf { it.isNotBlank() }
            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

            val payload = SyncJson.encode(
                PublicacionCreatePayload(
                    autorId = uid,
                    titulo = titulo,
                    texto = texto,
                    tipo = tipo.name,
                    url = urlLimpia,
                    categoria = categoria.name,
                    destacada = false
                )
            )

            localDb.withTransaction {
                publicacionDao.upsert(
                    PublicacionEntity(
                        id = finalId,
                        autorId = uid,
                        titulo = titulo,
                        texto = texto,
                        tipo = tipo.name,
                        url = urlLimpia,
                        categoria = categoria.name,
                        fechaMillis = ahora,
                        destacada = false,
                        syncStatus = estadoInicial.name,
                        eliminadoLocalmente = false,
                        updatedAtMillis = ahora
                    )
                )
                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.PUBLICACION.name,
                        entityId = finalId,
                        parentId = null,
                        operationType = SyncOpType.CREATE.name,
                        payloadJson = payload,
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
            Result.success(finalId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.CREATE, Constantes.TABLA_PUBLICACIONES, supabase.currentUserId)
            Result.failure(e)
        }
    }

    override suspend fun eliminarPublicacion(publicacionId: String): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuario = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
            val pub = publicacionDao.obtenerPorId(publicacionId)
            val puedeEliminar = usuario != null && usuario.activo &&
                (usuario.rol == RolUsuario.ADMIN || (pub != null && usuario.coincideConAutor(pub.autorId)))
            if (!puedeEliminar) {
                return Result.failure(DeptBoardException.SinPermiso())
            }

            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH
            var archivoAEliminar: String? = null

            localDb.withTransaction {
                val opsExistentes = syncOperationDao.obtenerPorEntidad(
                    SyncEntityType.PUBLICACION.name,
                    publicacionId
                )
                val eraCreateSinSubir = opsExistentes.any { it.operationType == SyncOpType.CREATE.name }

                syncOperationDao.eliminarPorEntidad(SyncEntityType.PUBLICACION.name, publicacionId)
                val comentariosLocales = comentarioDao.obtenerPorPublicacionOnce(publicacionId)
                comentariosLocales.forEach { com ->
                    syncOperationDao.eliminarPorEntidad(SyncEntityType.COMENTARIO.name, com.id)
                }

                val upload = pendingUploadDao.obtenerPorEntidad(SyncEntityType.PUBLICACION.name, publicacionId)
                if (upload != null) {
                    archivoAEliminar = upload.localFilePath
                    pendingUploadDao.eliminarPorId(upload.id)
                }

                if (eraCreateSinSubir) {
                    publicacionDao.eliminarPorId(publicacionId)
                    comentarioDao.eliminarPorPublicacion(publicacionId)
                } else {
                    publicacionDao.marcarEliminadaLocalmente(publicacionId, estadoInicial.name, ahora)
                    comentarioDao.eliminarPorPublicacion(publicacionId)
                    syncOperationDao.upsert(
                        SyncOperationEntity(
                            id = UUID.randomUUID().toString().replace("-", "").take(20),
                            entityType = SyncEntityType.PUBLICACION.name,
                            entityId = publicacionId,
                            parentId = null,
                            operationType = SyncOpType.DELETE.name,
                            payloadJson = SyncJson.encode(DeleteEntityPayload(publicacionId)),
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

            archivoAEliminar?.let { path -> runCatching { File(path).delete() } }
            syncManager.programarSincronizacion()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.DELETE, "${Constantes.TABLA_PUBLICACIONES}/$publicacionId", supabase.currentUserId)
            Result.failure(e)
        }
    }

    override suspend fun alternarDestacada(publicacionId: String, destacada: Boolean): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuario = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
            if (usuario == null || !usuario.activo || usuario.rol != RolUsuario.ADMIN) {
                return Result.failure(DeptBoardException.SinPermiso())
            }

            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

            localDb.withTransaction {
                publicacionDao.actualizarDestacada(publicacionId, destacada, estadoInicial.name, ahora)
                val ops = syncOperationDao.obtenerPorEntidad(SyncEntityType.PUBLICACION.name, publicacionId)
                val createOp = ops.firstOrNull { it.operationType == SyncOpType.CREATE.name }
                if (createOp != null) {
                    val payload = SyncJson.decode<PublicacionCreatePayload>(createOp.payloadJson)
                    syncOperationDao.actualizarPayload(
                        createOp.id,
                        SyncJson.encode(payload.copy(destacada = destacada)),
                        ahora
                    )
                } else {
                    syncOperationDao.eliminarPorEntidadYTipo(
                        SyncEntityType.PUBLICACION.name,
                        publicacionId,
                        SyncOpType.UPDATE.name
                    )
                    syncOperationDao.upsert(
                        SyncOperationEntity(
                            id = UUID.randomUUID().toString().replace("-", "").take(20),
                            entityType = SyncEntityType.PUBLICACION.name,
                            entityId = publicacionId,
                            parentId = null,
                            operationType = SyncOpType.UPDATE.name,
                            payloadJson = SyncJson.encode(PublicacionUpdateDestacadaPayload(destacada)),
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
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.UPDATE, "${Constantes.TABLA_PUBLICACIONES}/$publicacionId", supabase.currentUserId)
            Result.failure(e)
        }
    }

    override suspend fun agregarComentario(publicacionId: String, texto: String): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuario = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
            if (usuario == null || !usuario.activo) {
                return Result.failure(DeptBoardException.SinPermiso())
            }

            val nuevoId = UUID.randomUUID().toString().replace("-", "").take(20)
            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH
            val payload = SyncJson.encode(
                ComentarioCreatePayload(
                    publicacionId = publicacionId,
                    autorId = uid,
                    texto = texto
                )
            )

            localDb.withTransaction {
                comentarioDao.upsert(
                    ComentarioEntity(
                        id = nuevoId,
                        publicacionId = publicacionId,
                        autorId = uid,
                        texto = texto,
                        fechaMillis = ahora,
                        syncStatus = estadoInicial.name,
                        eliminadoLocalmente = false,
                        updatedAtMillis = ahora
                    )
                )
                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.COMENTARIO.name,
                        entityId = nuevoId,
                        parentId = publicacionId,
                        operationType = SyncOpType.CREATE.name,
                        payloadJson = payload,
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
            logSupabaseError(e, OperationType.CREATE, Constantes.TABLA_COMENTARIOS, supabase.currentUserId)
            Result.failure(e)
        }
    }

    override suspend fun eliminarComentario(comentarioId: String): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuario = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
            val comentario = comentarioDao.obtenerPorId(comentarioId)
            val puedeEliminar = usuario != null && usuario.activo &&
                (usuario.rol == RolUsuario.ADMIN || (comentario != null && usuario.coincideConAutor(comentario.autorId)))
            if (!puedeEliminar) {
                return Result.failure(DeptBoardException.SinPermiso())
            }

            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

            localDb.withTransaction {
                val ops = syncOperationDao.obtenerPorEntidad(SyncEntityType.COMENTARIO.name, comentarioId)
                val eraCreateSinSubir = ops.any { it.operationType == SyncOpType.CREATE.name }
                syncOperationDao.eliminarPorEntidad(SyncEntityType.COMENTARIO.name, comentarioId)

                if (eraCreateSinSubir) {
                    comentarioDao.eliminarPorId(comentarioId)
                } else {
                    comentarioDao.marcarEliminadoLocalmente(comentarioId, estadoInicial.name, ahora)
                    syncOperationDao.upsert(
                        SyncOperationEntity(
                            id = UUID.randomUUID().toString().replace("-", "").take(20),
                            entityType = SyncEntityType.COMENTARIO.name,
                            entityId = comentarioId,
                            parentId = comentario?.publicacionId,
                            operationType = SyncOpType.DELETE.name,
                            payloadJson = SyncJson.encode(
                                DeleteEntityPayload(comentarioId, comentario?.publicacionId)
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
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.DELETE, "${Constantes.TABLA_COMENTARIOS}/$comentarioId", supabase.currentUserId)
            Result.failure(e)
        }
    }
}
