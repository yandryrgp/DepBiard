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
import com.example.data.local.ComunidadDao
import com.example.data.local.ComunidadEntity
import com.example.data.local.DeptBoardDatabase
import com.example.data.local.DeptBoardDatabaseSeeder
import com.example.data.local.HistoriaDao
import com.example.data.local.HistoriaEntity
import com.example.data.local.PendingUploadDao
import com.example.data.local.SesionLocalDao
import com.example.data.local.SyncOperationDao
import com.example.data.local.SyncOperationEntity
import com.example.data.local.UsuarioDao
import com.example.data.remote.supabase.SupabaseClient
import com.example.data.remote.supabase.SupabaseComunidadDto
import com.example.data.remote.supabase.SupabaseHistoriaDto
import com.example.data.remote.supabase.SupabaseRealtimeSync
import com.example.data.sync.ChatCreatePayload
import com.example.data.sync.ComunidadAddGrupoPayload
import com.example.data.sync.ComunidadCreatePayload
import com.example.data.sync.DeleteEntityPayload
import com.example.data.sync.HistoriaCreatePayload
import com.example.data.sync.HistoriaVistaPayload
import com.example.data.sync.SyncJson
import com.example.domain.model.Comunidad
import com.example.domain.model.Historia
import com.example.domain.model.RolUsuario
import com.example.domain.model.SyncEntityType
import com.example.domain.model.SyncOpType
import com.example.domain.model.SyncStatus
import com.example.domain.model.TipoChat
import com.example.domain.model.TipoHistoria
import com.example.domain.repository.ComunidadRepository
import com.example.domain.repository.HistoriaRepository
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
class HistoriasRepositoryImpl @Inject constructor(
    private val supabase: SupabaseClient,
    private val realtimeSync: SupabaseRealtimeSync,
    private val networkMonitor: NetworkMonitor,
    private val localDb: DeptBoardDatabase,
    private val sesionLocalDao: SesionLocalDao,
    private val usuarioDao: UsuarioDao,
    private val historiaDao: HistoriaDao,
    private val syncOperationDao: SyncOperationDao,
    private val pendingUploadDao: PendingUploadDao,
    private val syncManager: SyncManager,
    private val syncReconciler: SyncReconciler
) : HistoriaRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observarHistorias(): Flow<List<Historia>> = channelFlow {
        val syncJob = launch {
            combine(
                syncManager.observarRemoteUid(),
                networkMonitor.isConnected
            ) { remoteUid, conectado -> remoteUid to conectado }
                .flatMapLatest { (remoteUid, conectado) ->
                    if (conectado && supabase.config.estaConfigurado && remoteUid != null) {
                        realtimeSync.observarRefrescosTabla(Constantes.TABLA_HISTORIAS)
                    } else {
                        emptyFlow()
                    }
                }
                .collect {
                    runCatching {
                        val ahora = System.currentTimeMillis()
                        val historias = supabase.selectList<SupabaseHistoriaDto>(
                            table = Constantes.TABLA_HISTORIAS,
                            query = "select=*&expira_millis=gt.$ahora&order=expira_millis.desc"
                        ).map { it.toDomain() }
                        syncReconciler.reconciliarHistorias(
                            remotas = historias,
                            isFromCache = false
                        )
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        logSupabaseError(err, OperationType.LIST, Constantes.TABLA_HISTORIAS, supabase.currentUserId)
                    }
                }
        }

        historiaDao.observarVigentes(System.currentTimeMillis())
            .map { entidades ->
                val ahora = System.currentTimeMillis()
                entidades.map { it.toDomain() }
                    .filter { it.estaVigente(ahora) }
                    .sortedByDescending { it.fechaMillis }
            }
            .collect { send(it) }

        syncJob.cancel()
    }

    override suspend fun publicarHistoriaTexto(texto: String, colorFondoArgb: Long): Result<String> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuario = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
            if (usuario == null || !usuario.activo) {
                return Result.failure(DeptBoardException.SinPermiso("Debes tener una cuenta activa para publicar historias."))
            }
            val textoLimpio = texto.trim().take(Constantes.MAX_TEXTO_HISTORIA)
            if (textoLimpio.isBlank()) {
                return Result.failure(IllegalArgumentException("Escribe un mensaje para publicar tu estado."))
            }

            val nuevoId = "his_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val ahora = System.currentTimeMillis()
            val expira = ahora + Constantes.DURACION_HISTORIA_MILLIS
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

            localDb.withTransaction {
                historiaDao.upsert(
                    HistoriaEntity(
                        id = nuevoId,
                        autorId = uid,
                        tipo = TipoHistoria.TEXTO.name,
                        texto = textoLimpio,
                        imagenUrl = null,
                        colorFondoArgb = colorFondoArgb,
                        fechaMillis = ahora,
                        expiraMillis = expira,
                        vistaPorUids = listOf(uid),
                        syncStatus = estadoInicial.name,
                        eliminadoLocalmente = false,
                        updatedAtMillis = ahora
                    )
                )
                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.HISTORIA.name,
                        entityId = nuevoId,
                        parentId = null,
                        operationType = SyncOpType.CREATE.name,
                        payloadJson = SyncJson.encode(
                            HistoriaCreatePayload(
                                autorId = uid,
                                tipo = TipoHistoria.TEXTO.name,
                                texto = textoLimpio,
                                imagenUrl = null,
                                colorFondoArgb = colorFondoArgb,
                                expiraMillis = expira,
                                vistaPorUids = listOf(uid)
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
            logSupabaseError(e, OperationType.CREATE, Constantes.TABLA_HISTORIAS, supabase.currentUserId)
            Result.failure(e)
        }
    }

    override suspend fun publicarHistoriaImagen(
        historiaId: String,
        imagenUrl: String,
        pieFoto: String
    ): Result<String> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuario = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
            if (usuario == null || !usuario.activo) {
                return Result.failure(DeptBoardException.SinPermiso("Debes tener una cuenta activa para publicar historias."))
            }
            val pieLimpio = pieFoto.trim().take(Constantes.MAX_TEXTO_HISTORIA)
            val ahora = System.currentTimeMillis()
            val expira = ahora + Constantes.DURACION_HISTORIA_MILLIS
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH
            val colorPorDefecto = 0xFF0B141A

            localDb.withTransaction {
                historiaDao.upsert(
                    HistoriaEntity(
                        id = historiaId,
                        autorId = uid,
                        tipo = TipoHistoria.IMAGEN.name,
                        texto = pieLimpio,
                        imagenUrl = imagenUrl,
                        colorFondoArgb = colorPorDefecto,
                        fechaMillis = ahora,
                        expiraMillis = expira,
                        vistaPorUids = listOf(uid),
                        syncStatus = estadoInicial.name,
                        eliminadoLocalmente = false,
                        updatedAtMillis = ahora
                    )
                )
                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.HISTORIA.name,
                        entityId = historiaId,
                        parentId = null,
                        operationType = SyncOpType.CREATE.name,
                        payloadJson = SyncJson.encode(
                            HistoriaCreatePayload(
                                autorId = uid,
                                tipo = TipoHistoria.IMAGEN.name,
                                texto = pieLimpio,
                                imagenUrl = imagenUrl,
                                colorFondoArgb = colorPorDefecto,
                                expiraMillis = expira,
                                vistaPorUids = listOf(uid)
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
            Result.success(historiaId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.CREATE, "${Constantes.TABLA_HISTORIAS}/$historiaId", supabase.currentUserId)
            Result.failure(e)
        }
    }

    override suspend fun marcarHistoriaVista(historiaId: String): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.success(Unit)
            val usuario = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
            val historia = historiaDao.obtenerPorId(historiaId) ?: return Result.success(Unit)

            if (historia.toDomain().fueVistaPor(usuario)) {
                return Result.success(Unit)
            }

            val ahora = System.currentTimeMillis()
            val nuevasVistas = (historia.vistaPorUids + uid).distinct()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

            localDb.withTransaction {
                historiaDao.actualizarVistas(historiaId, nuevasVistas, ahora)
                val opsExistentes = syncOperationDao.obtenerPorEntidad(SyncEntityType.HISTORIA.name, historiaId)
                val tieneCreatePendiente = opsExistentes.any { it.operationType == SyncOpType.CREATE.name }
                if (!tieneCreatePendiente) {
                    syncOperationDao.upsert(
                        SyncOperationEntity(
                            id = UUID.randomUUID().toString().replace("-", "").take(20),
                            entityType = SyncEntityType.HISTORIA.name,
                            entityId = historiaId,
                            parentId = null,
                            operationType = SyncOpType.UPDATE.name,
                            payloadJson = SyncJson.encode(HistoriaVistaPayload(viewerUid = uid)),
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
            Result.failure(e)
        }
    }

    override suspend fun eliminarHistoria(historiaId: String): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuario = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
            val historia = historiaDao.obtenerPorId(historiaId)
            val puedeEliminar = usuario != null && usuario.activo &&
                (usuario.rol == RolUsuario.ADMIN || (historia != null && usuario.coincideConAutor(historia.autorId)))
            if (!puedeEliminar) {
                return Result.failure(DeptBoardException.SinPermiso())
            }

            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH
            var archivoLocalAEliminar: String? = null

            localDb.withTransaction {
                val ops = syncOperationDao.obtenerPorEntidad(SyncEntityType.HISTORIA.name, historiaId)
                val eraCreateSinSubir = ops.any { it.operationType == SyncOpType.CREATE.name }
                syncOperationDao.eliminarPorEntidad(SyncEntityType.HISTORIA.name, historiaId)

                val upload = pendingUploadDao.obtenerPorEntidad(SyncEntityType.HISTORIA.name, historiaId)
                if (upload != null) {
                    archivoLocalAEliminar = upload.localFilePath
                    pendingUploadDao.eliminarPorId(upload.id)
                }

                if (eraCreateSinSubir) {
                    historiaDao.eliminarPorId(historiaId)
                } else {
                    historiaDao.marcarEliminadaLocalmente(historiaId, estadoInicial.name, ahora)
                    syncOperationDao.upsert(
                        SyncOperationEntity(
                            id = UUID.randomUUID().toString().replace("-", "").take(20),
                            entityType = SyncEntityType.HISTORIA.name,
                            entityId = historiaId,
                            parentId = null,
                            operationType = SyncOpType.DELETE.name,
                            payloadJson = SyncJson.encode(DeleteEntityPayload(historiaId)),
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
            logSupabaseError(e, OperationType.DELETE, "${Constantes.TABLA_HISTORIAS}/$historiaId", supabase.currentUserId)
            Result.failure(e)
        }
    }
}

@Singleton
class ComunidadesRepositoryImpl @Inject constructor(
    private val supabase: SupabaseClient,
    private val realtimeSync: SupabaseRealtimeSync,
    private val networkMonitor: NetworkMonitor,
    private val localDb: DeptBoardDatabase,
    private val seeder: DeptBoardDatabaseSeeder,
    private val sesionLocalDao: SesionLocalDao,
    private val usuarioDao: UsuarioDao,
    private val chatDao: ChatDao,
    private val comunidadDao: ComunidadDao,
    private val syncOperationDao: SyncOperationDao,
    private val syncManager: SyncManager,
    private val syncReconciler: SyncReconciler
) : ComunidadRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observarComunidades(uid: String): Flow<List<Comunidad>> = channelFlow {
        seeder.asegurarDatosIniciales()

        val syncJob = launch {
            combine(
                syncManager.observarRemoteUid(),
                networkMonitor.isConnected
            ) { remoteUid, conectado -> remoteUid to conectado }
                .flatMapLatest { (remoteUid, conectado) ->
                    if (conectado && supabase.config.estaConfigurado && remoteUid != null) {
                        realtimeSync.observarRefrescosTabla(Constantes.TABLA_COMUNIDADES)
                    } else {
                        emptyFlow()
                    }
                }
                .collect {
                    runCatching {
                        val comunidades = supabase.selectList<SupabaseComunidadDto>(
                            table = Constantes.TABLA_COMUNIDADES,
                            query = "select=*&order=fecha_millis.asc"
                        ).map { it.toDomain() }
                        syncReconciler.reconciliarComunidades(
                            remotas = comunidades,
                            isFromCache = false,
                            limpiarFaltantes = true
                        )
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        logSupabaseError(err, OperationType.LIST, Constantes.TABLA_COMUNIDADES, supabase.currentUserId)
                    }
                }
        }

        comunidadDao.observarTodas()
            .map { entidades ->
                val usuarioActual = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
                val esAdmin = usuarioActual?.rol == RolUsuario.ADMIN
                entidades.map { it.toDomain() }
                    .filter { comunidad ->
                        comunidad.id == Constantes.COMUNIDAD_GENERAL_ID ||
                            esAdmin ||
                            comunidad.incluyeUsuario(usuarioActual)
                    }
                    .sortedWith(
                        compareBy<Comunidad> { it.id != Constantes.COMUNIDAD_GENERAL_ID }
                            .thenBy { it.nombre.lowercase() }
                    )
            }
            .collect { send(it) }

        syncJob.cancel()
    }

    override suspend fun asegurarComunidadDepartamento() {
        seeder.asegurarDatosIniciales()
        val uid = sesionLocalDao.obtenerUid() ?: supabase.currentUserId ?: return
        val ahora = System.currentTimeMillis()
        val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

        localDb.withTransaction {
            val existente = comunidadDao.obtenerPorId(Constantes.COMUNIDAD_GENERAL_ID)
            if (existente == null) {
                comunidadDao.upsert(
                    ComunidadEntity(
                        id = Constantes.COMUNIDAD_GENERAL_ID,
                        nombre = Constantes.COMUNIDAD_GENERAL_NOMBRE,
                        descripcion = Constantes.COMUNIDAD_GENERAL_DESCRIPCION,
                        creadorId = uid,
                        canalAvisosId = Constantes.CHAT_GENERAL_ID,
                        gruposIds = emptyList(),
                        miembros = listOf(uid),
                        fechaMillis = ahora,
                        syncStatus = estadoInicial.name,
                        eliminadoLocalmente = false,
                        updatedAtMillis = ahora
                    )
                )
            }
            val yaEnCola = syncOperationDao.contarPorEntidad(
                SyncEntityType.COMUNIDAD.name,
                Constantes.COMUNIDAD_GENERAL_ID
            ) > 0
            if (!yaEnCola && (existente == null || existente.syncStatus != SyncStatus.SINCRONIZADO.name)) {
                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.COMUNIDAD.name,
                        entityId = Constantes.COMUNIDAD_GENERAL_ID,
                        parentId = null,
                        operationType = SyncOpType.CREATE.name,
                        payloadJson = SyncJson.encode(
                            ComunidadCreatePayload(
                                nombre = Constantes.COMUNIDAD_GENERAL_NOMBRE,
                                descripcion = Constantes.COMUNIDAD_GENERAL_DESCRIPCION,
                                creadorId = uid,
                                canalAvisosId = Constantes.CHAT_GENERAL_ID,
                                gruposIds = emptyList(),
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

    override suspend fun crearComunidad(
        nombre: String,
        descripcion: String,
        miembrosUids: List<String>
    ): Result<String> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuarioActual = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
            if (usuarioActual == null || !usuarioActual.activo) {
                return Result.failure(DeptBoardException.SinPermiso())
            }
            val nombreLimpio = nombre.trim().take(Constantes.MAX_NOMBRE_COMUNIDAD)
            val descLimpia = descripcion.trim().take(Constantes.MAX_DESC_COMUNIDAD)
            if (nombreLimpio.length < 2) {
                return Result.failure(IllegalArgumentException("El nombre debe tener al menos 2 caracteres."))
            }

            val miembrosFinales = (miembrosUids + uid).distinct().take(100)
            val comunidadId = "com_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val canalAvisosId = "${Constantes.CANAL_AVISOS_COMUNIDAD_PREFIX}${comunidadId.take(14)}"
            val nombreAvisos = "Avisos · $nombreLimpio".take(80)
            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

            localDb.withTransaction {
                chatDao.upsert(
                    ChatEntity(
                        id = canalAvisosId,
                        nombre = nombreAvisos,
                        tipo = TipoChat.COMUNIDAD.name,
                        miembros = miembrosFinales,
                        comunidadId = comunidadId,
                        creadorId = uid,
                        syncStatus = estadoInicial.name,
                        eliminadoLocalmente = false,
                        updatedAtMillis = ahora
                    )
                )
                comunidadDao.upsert(
                    ComunidadEntity(
                        id = comunidadId,
                        nombre = nombreLimpio,
                        descripcion = descLimpia,
                        creadorId = uid,
                        canalAvisosId = canalAvisosId,
                        gruposIds = emptyList(),
                        miembros = miembrosFinales,
                        fechaMillis = ahora,
                        syncStatus = estadoInicial.name,
                        eliminadoLocalmente = false,
                        updatedAtMillis = ahora
                    )
                )
                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.COMUNIDAD.name,
                        entityId = comunidadId,
                        parentId = null,
                        operationType = SyncOpType.CREATE.name,
                        payloadJson = SyncJson.encode(
                            ComunidadCreatePayload(
                                nombre = nombreLimpio,
                                descripcion = descLimpia,
                                creadorId = uid,
                                canalAvisosId = canalAvisosId,
                                gruposIds = emptyList(),
                                miembros = miembrosFinales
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
                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.CHAT.name,
                        entityId = canalAvisosId,
                        parentId = null,
                        operationType = SyncOpType.CREATE.name,
                        payloadJson = SyncJson.encode(
                            ChatCreatePayload(
                                nombre = nombreAvisos,
                                tipo = TipoChat.COMUNIDAD.name,
                                miembros = miembrosFinales,
                                comunidadId = comunidadId,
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
            Result.success(comunidadId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.CREATE, Constantes.TABLA_COMUNIDADES, supabase.currentUserId)
            Result.failure(e)
        }
    }

    override suspend fun agregarGrupoAComunidad(
        comunidadId: String,
        nombreGrupo: String,
        miembrosUids: List<String>
    ): Result<String> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuarioActual = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain()
            if (usuarioActual == null || !usuarioActual.activo) {
                return Result.failure(DeptBoardException.SinPermiso())
            }
            val comunidad = comunidadDao.obtenerPorId(comunidadId)
                ?: return Result.failure(IllegalArgumentException("Comunidad no encontrada."))
            val nombreLimpio = nombreGrupo.trim().take(80)
            if (nombreLimpio.length < 2) {
                return Result.failure(IllegalArgumentException("El nombre del grupo es muy corto."))
            }

            val miembrosFinales = (miembrosUids + uid).distinct().take(100)
            val nuevoGrupoId = "grp_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

            localDb.withTransaction {
                chatDao.upsert(
                    ChatEntity(
                        id = nuevoGrupoId,
                        nombre = nombreLimpio,
                        tipo = TipoChat.EQUIPO.name,
                        miembros = miembrosFinales,
                        comunidadId = comunidadId,
                        creadorId = uid,
                        syncStatus = estadoInicial.name,
                        eliminadoLocalmente = false,
                        updatedAtMillis = ahora
                    )
                )
                val gruposActualizados = (comunidad.gruposIds + nuevoGrupoId).distinct().take(50)
                val miembrosComunidadActualizados = (comunidad.miembros + miembrosFinales).distinct().take(100)
                comunidadDao.upsert(
                    comunidad.copy(
                        gruposIds = gruposActualizados,
                        miembros = miembrosComunidadActualizados,
                        syncStatus = estadoInicial.name,
                        updatedAtMillis = ahora
                    )
                )

                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.CHAT.name,
                        entityId = nuevoGrupoId,
                        parentId = null,
                        operationType = SyncOpType.CREATE.name,
                        payloadJson = SyncJson.encode(
                            ChatCreatePayload(
                                nombre = nombreLimpio,
                                tipo = TipoChat.EQUIPO.name,
                                miembros = miembrosFinales,
                                comunidadId = comunidadId,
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

                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.COMUNIDAD.name,
                        entityId = comunidadId,
                        parentId = null,
                        operationType = SyncOpType.UPDATE.name,
                        payloadJson = SyncJson.encode(
                            ComunidadAddGrupoPayload(
                                comunidadId = comunidadId,
                                grupoId = nuevoGrupoId,
                                miembros = miembrosFinales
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
            Result.success(nuevoGrupoId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.UPDATE, "${Constantes.TABLA_COMUNIDADES}/$comunidadId", supabase.currentUserId)
            Result.failure(e)
        }
    }
}
