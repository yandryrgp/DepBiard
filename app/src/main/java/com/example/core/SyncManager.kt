package com.example.core

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.local.ChatDao
import com.example.data.local.ComentarioDao
import com.example.data.local.ComunidadDao
import com.example.data.local.DeptBoardDatabase
import com.example.data.local.HistoriaDao
import com.example.data.local.InvitacionDao
import com.example.data.local.MensajeChatDao
import com.example.data.local.PendingUploadDao
import com.example.data.local.PendingUploadEntity
import com.example.data.local.PerfilPublicoDao
import com.example.data.local.PublicacionDao
import com.example.data.local.SesionLocalDao
import com.example.data.local.SyncOperationDao
import com.example.data.local.SyncOperationEntity
import com.example.data.local.UsuarioDao
import com.example.data.local.toEntity
import com.example.data.remote.supabase.AgregarGrupoComunidadParams
import com.example.data.remote.supabase.BootstrapAdminParams
import com.example.data.remote.supabase.RegistrarVistaHistoriaParams
import com.example.data.remote.supabase.SupabaseChatDto
import com.example.data.remote.supabase.SupabaseClient
import com.example.data.remote.supabase.SupabaseComentarioDto
import com.example.data.remote.supabase.SupabaseComunidadDto
import com.example.data.remote.supabase.SupabaseHistoriaDto
import com.example.data.remote.supabase.SupabaseInvitacionDto
import com.example.data.remote.supabase.SupabaseMensajeChatDto
import com.example.data.remote.supabase.SupabasePublicacionDto
import com.example.data.remote.supabase.SupabaseRealtimeSync
import com.example.data.remote.supabase.SupabaseUsuarioDto
import com.example.data.sync.ChatCreatePayload
import com.example.data.sync.ComentarioCreatePayload
import com.example.data.sync.ComunidadAddGrupoPayload
import com.example.data.sync.ComunidadCreatePayload
import com.example.data.sync.HistoriaCreatePayload
import com.example.data.sync.InvitacionCreatePayload
import com.example.data.sync.MensajeCreatePayload
import com.example.data.sync.PublicacionCreatePayload
import com.example.data.sync.PublicacionUpdateDestacadaPayload
import com.example.data.sync.SyncJson
import com.example.data.sync.SyncWorker
import com.example.data.sync.UsuarioUpdateActivoPayload
import com.example.data.sync.UsuarioUpdatePerfilPayload
import com.example.data.sync.UsuarioUpdateRolPayload
import com.example.domain.model.SyncDiagnosticEntry
import com.example.domain.model.SyncEntityType
import com.example.domain.model.SyncOpType
import com.example.domain.model.SyncStateSummary
import com.example.domain.model.SyncStatus
import com.example.domain.model.TipoChat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

enum class SyncBatchOutcome {
    SUCCESS,
    RETRY
}

private enum class FailureKind {
    TRANSIENT,
    AUTH_REQUIRED,
    PERMANENT_ERROR,
    ALREADY_DELETED
}

@Singleton
class SyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val supabase: SupabaseClient,
    private val realtimeSync: SupabaseRealtimeSync,
    private val localDb: DeptBoardDatabase,
    private val sesionLocalDao: SesionLocalDao,
    private val usuarioDao: UsuarioDao,
    private val perfilPublicoDao: PerfilPublicoDao,
    private val publicacionDao: PublicacionDao,
    private val comentarioDao: ComentarioDao,
    private val chatDao: ChatDao,
    private val mensajeChatDao: MensajeChatDao,
    private val historiaDao: HistoriaDao,
    private val comunidadDao: ComunidadDao,
    private val invitacionDao: InvitacionDao,
    private val syncOperationDao: SyncOperationDao,
    private val pendingUploadDao: PendingUploadDao,
    private val networkMonitor: NetworkMonitor,
    private val diagnostics: SupabaseDiagnostics
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()

    private val _sincronizando = MutableStateFlow(false)
    private val _ultimoError = MutableStateFlow<String?>(null)
    private val _ultimaSyncMillis = MutableStateFlow<Long?>(null)
    private val _logs = MutableStateFlow<List<SyncDiagnosticEntry>>(emptyList())

    val logsDiagnostico: StateFlow<List<SyncDiagnosticEntry>> = _logs.asStateFlow()

    fun observarRemoteUid(): Flow<String?> =
        supabase.sessionStore.sessionFlow
            .map { it?.userId?.takeIf { uid -> uid.isNotBlank() } }
            .distinctUntilChanged()

    private val baseSyncFlow = combine(
        networkMonitor.isConnected,
        observarRemoteUid(),
        sesionLocalDao.observarUid(),
        syncOperationDao.observarTodas(),
        pendingUploadDao.observarActivas()
    ) { conectado, remoteUid, localUid, ops, uploads ->
        SyncQueueSnapshot(
            conectado = conectado,
            remoteUid = remoteUid,
            localUid = localUid,
            ops = ops,
            uploads = uploads
        )
    }

    private val runtimeFlagsFlow = combine(
        _sincronizando,
        realtimeSync.realtimeConectado,
        _ultimoError,
        _ultimaSyncMillis
    ) { sincronizando, rtConectado, ultimoError, ultimaSync ->
        RuntimeSyncFlags(
            sincronizando = sincronizando,
            realtimeConectado = rtConectado,
            ultimoError = ultimoError,
            ultimaSyncMillis = ultimaSync
        )
    }

    val syncSummary: StateFlow<SyncStateSummary> = combine(
        baseSyncFlow,
        runtimeFlagsFlow
    ) { snap, flags ->
        val pendientesOps = snap.ops.count {
            it.status == SyncStatus.PENDIENTE.name || it.status == SyncStatus.SINCRONIZANDO.name
        }
        val esperandoOps = snap.ops.count { it.status == SyncStatus.ESPERANDO_AUTH.name }
        val erroresOps = snap.ops.count { it.status == SyncStatus.ERROR.name }
        val errorMasReciente = flags.ultimoError
            ?: snap.ops.firstOrNull { !it.lastError.isNullOrBlank() }?.lastError
            ?: snap.uploads.firstOrNull { !it.lastError.isNullOrBlank() }?.lastError

        SyncStateSummary(
            estaConectado = snap.conectado,
            servidorConfigurado = supabase.config.estaConfigurado,
            realtimeConectado = flags.realtimeConectado,
            localUid = snap.localUid,
            remoteUid = snap.remoteUid,
            cuentaVinculada = snap.remoteUid != null,
            sincronizando = flags.sincronizando,
            pendientesCount = pendientesOps,
            subidasPendientesCount = snap.uploads.size,
            erroresCount = erroresOps + snap.uploads.count { it.status == SyncStatus.ERROR.name },
            esperandoAuthCount = esperandoOps + snap.uploads.count { it.status == SyncStatus.ESPERANDO_AUTH.name },
            ultimoError = errorMasReciente,
            ultimaSincronizacionMillis = flags.ultimaSyncMillis
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = SyncStateSummary(
            estaConectado = networkMonitor.estaConectadoAhora(),
            servidorConfigurado = supabase.config.estaConfigurado,
            remoteUid = supabase.currentUserId,
            cuentaVinculada = supabase.currentUserId != null
        )
    )

    @Volatile
    private var observacionIniciada = false

    fun iniciarObservacionAutoSync() {
        if (observacionIniciada) return
        observacionIniciada = true
        diagnostics.registrarDiagnosticoInicial()
        realtimeSync.iniciar()
        programarTrabajoPeriodico()

        scope.launch {
            combine(networkMonitor.isConnected, observarRemoteUid()) { online, remoteUid ->
                online to remoteUid
            }.distinctUntilChanged().collect { (online, remoteUid) ->
                if (online && remoteUid != null && supabase.config.estaConfigurado) {
                    registrarLog("INFO", "SupabaseAuth", "Sesión remota activa ($remoteUid)")
                    programarSincronizacion()
                }
            }
        }
    }

    fun programarSincronizacion() {
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_UNIQUE_SYNC,
                ExistingWorkPolicy.KEEP,
                request
            )
        }

        // La ejecución inmediata queda a cargo de WorkManager. No lanzar además
        // procesarCola() aquí: duplicaba el mismo lote fuera del ciclo del Worker.
    }

    private fun programarTrabajoPeriodico() {
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val periodic = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_PERIODIC_SYNC,
                ExistingPeriodicWorkPolicy.KEEP,
                periodic
            )
        }
    }

    suspend fun sincronizarAhora(): Result<Unit> {
        if (!networkMonitor.estaConectadoAhora()) {
            val msg = "No hay conexión a internet para sincronizar."
            _ultimoError.value = msg
            return Result.failure(IllegalStateException(msg))
        }
        if (!supabase.config.estaConfigurado) {
            val msg = "Configura SUPABASE_URL y SUPABASE_ANON_KEY en Secrets para sincronizar."
            _ultimoError.value = msg
            return Result.failure(DeptBoardException.ServidorNoConfigurado(msg))
        }
        val session = supabase.sessionStore.awaitLoaded()
        if (session == null) {
            val msg = "Tu cuenta local aún no está vinculada con Supabase."
            _ultimoError.value = msg
            return Result.failure(DeptBoardException.AutenticacionRequerida(msg))
        }
        val outcome = procesarCola()
        return if (outcome == SyncBatchOutcome.SUCCESS && _ultimoError.value == null) {
            Result.success(Unit)
        } else {
            val err = _ultimoError.value ?: "Algunas operaciones quedaron pendientes."
            Result.failure(IllegalStateException(err))
        }
    }

    suspend fun reintentarFallidos(): Result<Unit> {
        val ahora = System.currentTimeMillis()
        syncOperationDao.reencolarFallidas(SyncStatus.PENDIENTE.name, ahora)
        pendingUploadDao.reencolarFallidas(SyncStatus.PENDIENTE.name, ahora)
        _ultimoError.value = null
        registrarLog("INFO", "Outbox", "Reintentando operaciones fallidas o en espera.")
        return sincronizarAhora()
    }

    suspend fun reactivarPendientesTrasVinculacion(localUid: String) {
        val ahora = System.currentTimeMillis()
        syncOperationDao.reactivarEsperandoAuthPorOwner(localUid, SyncStatus.PENDIENTE.name, ahora)
        pendingUploadDao.reactivarEsperandoAuthPorOwner(localUid, SyncStatus.PENDIENTE.name, ahora)
        _ultimoError.value = null
        registrarLog("INFO", "AuthLink", "Operaciones locales reactivadas para $localUid tras vincular Supabase.")
    }

    suspend fun procesarCola(): SyncBatchOutcome = syncMutex.withLock {
        val opsIniciales = syncOperationDao.obtenerTodasOnce()
        val uploadsIniciales = pendingUploadDao.obtenerTodasOnce().filter { it.status != ESTADO_COMPLETADO }
        if (opsIniciales.isEmpty() && uploadsIniciales.isEmpty()) {
            _ultimoError.value = null
            return@withLock SyncBatchOutcome.SUCCESS
        }

        if (!networkMonitor.estaConectadoAhora()) {
            registrarLog("WARN", "SyncManager", "Sin conexión; ${opsIniciales.size} ops en espera.")
            return@withLock SyncBatchOutcome.RETRY
        }

        if (!supabase.config.estaConfigurado) {
            val msg = "Falta configurar SUPABASE_URL y SUPABASE_ANON_KEY en Secrets."
            _ultimoError.value = msg
            registrarLog("WARN", "SyncManager", msg)
            return@withLock SyncBatchOutcome.SUCCESS
        }

        val session = supabase.sessionStore.awaitLoaded()
        if (session == null || session.userId.isBlank()) {
            val ahora = System.currentTimeMillis()
            val msg = "Cuenta local no vinculada con Supabase."
            opsIniciales.filter { it.status == SyncStatus.PENDIENTE.name }.forEach { op ->
                syncOperationDao.actualizarEstado(op.id, SyncStatus.ESPERANDO_AUTH.name, msg, op.retryCount, ahora)
                actualizarSyncStatusEntidad(op.entityType, op.entityId, SyncStatus.ESPERANDO_AUTH)
            }
            uploadsIniciales.filter { it.status == SyncStatus.PENDIENTE.name }.forEach { up ->
                pendingUploadDao.actualizarEstado(up.id, SyncStatus.ESPERANDO_AUTH.name, null, msg, up.retryCount, ahora)
            }
            _ultimoError.value = msg
            registrarLog("WARN", "SyncManager", msg)
            return@withLock SyncBatchOutcome.SUCCESS
        }

        val remoteUid = session.userId
        _sincronizando.value = true
        var necesitaRetry = false
        var primerErrorDetectado: String? = null

        try {
            val usuarioVinculado = usuarioDao.obtenerPorRemoteUid(remoteUid)
                ?: usuarioDao.obtenerPorUid(remoteUid)
            val localUidActivo = usuarioVinculado?.uid ?: sesionLocalDao.obtenerUid() ?: remoteUid

            val esEmailAdmin = session.email.equals(Constantes.construirEmailSintetico(PasswordHasher.INITIAL_ADMIN_USERNAME), ignoreCase = true) ||
                session.email?.contains(PasswordHasher.INITIAL_ADMIN_USERNAME, ignoreCase = true) == true ||
                usuarioVinculado?.username == PasswordHasher.INITIAL_ADMIN_USERNAME ||
                localUidActivo == PasswordHasher.INITIAL_ADMIN_UID

            if (esEmailAdmin) {
                val adminLocal = usuarioDao.obtenerPorUid(PasswordHasher.INITIAL_ADMIN_UID)
                if (adminLocal != null && (!adminLocal.esCuentaRemota || adminLocal.remoteUid != remoteUid)) {
                    val linked = adminLocal.copy(
                        esCuentaRemota = true,
                        remoteUid = remoteUid,
                        updatedAtMillis = System.currentTimeMillis()
                    )
                    usuarioDao.upsert(linked)
                    perfilPublicoDao.upsert(linked.toPerfilPublicoEntity())
                    runCatching {
                        val remoto = supabase.rpc<BootstrapAdminParams, SupabaseUsuarioDto>(
                            functionName = Constantes.RPC_BOOTSTRAP_ADMIN,
                            params = BootstrapAdminParams(
                                username = PasswordHasher.INITIAL_ADMIN_USERNAME,
                                nombreVisible = adminLocal.nombreVisible ?: PasswordHasher.INITIAL_ADMIN_NOMBRE_VISIBLE
                            )
                        ).toDomain()
                        val entity = linked.copy(
                            rol = remoto.rol.name,
                            activo = remoto.activo,
                            syncStatus = SyncStatus.SINCRONIZADO.name,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                        usuarioDao.upsert(entity)
                        perfilPublicoDao.upsert(entity.toPerfilPublicoEntity())
                    }
                }
            }

            // Fase 1: Subidas multimedia pendientes en Supabase Storage
            for (upload in uploadsIniciales) {
                if (upload.status == SyncStatus.ERROR.name) continue
                if (!perteneceASesionActual(upload.ownerLocalUid, localUidActivo, remoteUid)) {
                    pendingUploadDao.actualizarEstado(
                        upload.id,
                        SyncStatus.ESPERANDO_AUTH.name,
                        null,
                        "Archivo pendiente de la cuenta local '${upload.ownerLocalUid}'.",
                        upload.retryCount,
                        System.currentTimeMillis()
                    )
                    continue
                }
                val exito = procesarSubida(upload, remoteUid)
                if (!exito) necesitaRetry = true
            }

            // Fase 2: Operaciones PostgREST/RPC ordenadas por dependencia y antigüedad
            val opsOrdenadas = syncOperationDao.obtenerTodasOnce()
                .filter { it.status == SyncStatus.PENDIENTE.name || it.status == SyncStatus.SINCRONIZANDO.name }
                .sortedWith(
                    compareBy<SyncOperationEntity> { SyncEntityType.fromString(it.entityType).prioridadOrden }
                        .thenBy { it.createdAtMillis }
                )

            for (op in opsOrdenadas) {
                if (!perteneceASesionActual(op.ownerLocalUid, localUidActivo, remoteUid)) {
                    val msg = "Operación creada por otro usuario local (${op.ownerLocalUid})."
                    syncOperationDao.actualizarEstado(
                        op.id,
                        SyncStatus.ESPERANDO_AUTH.name,
                        msg,
                        op.retryCount,
                        System.currentTimeMillis()
                    )
                    actualizarSyncStatusEntidad(op.entityType, op.entityId, SyncStatus.ESPERANDO_AUTH)
                    continue
                }

                val ahora = System.currentTimeMillis()
                syncOperationDao.actualizarEstado(op.id, SyncStatus.SINCRONIZANDO.name, null, op.retryCount, ahora)
                actualizarSyncStatusEntidad(op.entityType, op.entityId, SyncStatus.SINCRONIZANDO)

                val resultado = ejecutarOperacionRemota(op, remoteUid)
                resultado.onSuccess {
                    finalizarOperacionExitosa(op)
                }.onFailure { error ->
                    val kind = clasificarError(error, op.operationType)
                    val msg = SupabaseErrorMapper.mapearError(error)
                    when (kind) {
                        FailureKind.ALREADY_DELETED -> {
                            finalizarOperacionExitosa(op)
                        }
                        FailureKind.TRANSIENT -> {
                            necesitaRetry = true
                            primerErrorDetectado = primerErrorDetectado ?: msg
                            syncOperationDao.actualizarEstado(
                                op.id,
                                SyncStatus.PENDIENTE.name,
                                msg,
                                op.retryCount + 1,
                                System.currentTimeMillis()
                            )
                            actualizarSyncStatusEntidad(op.entityType, op.entityId, SyncStatus.PENDIENTE)
                            registrarLog("WARN", op.entityType, "Reintento programado (${op.entityId}): $msg")
                        }
                        FailureKind.AUTH_REQUIRED -> {
                            primerErrorDetectado = primerErrorDetectado ?: msg
                            syncOperationDao.actualizarEstado(
                                op.id,
                                SyncStatus.ESPERANDO_AUTH.name,
                                msg,
                                op.retryCount + 1,
                                System.currentTimeMillis()
                            )
                            actualizarSyncStatusEntidad(op.entityType, op.entityId, SyncStatus.ESPERANDO_AUTH)
                            registrarLog("WARN", op.entityType, "En espera de auth (${op.entityId}): $msg")
                        }
                        FailureKind.PERMANENT_ERROR -> {
                            primerErrorDetectado = primerErrorDetectado ?: msg
                            syncOperationDao.actualizarEstado(
                                op.id,
                                SyncStatus.ERROR.name,
                                msg,
                                op.retryCount + 1,
                                System.currentTimeMillis()
                            )
                            actualizarSyncStatusEntidad(op.entityType, op.entityId, SyncStatus.ERROR)
                            registrarLog("ERROR", op.entityType, "Fallo al sincronizar (${op.entityId}): $msg")
                        }
                    }
                }
            }

            if (primerErrorDetectado == null) {
                _ultimaSyncMillis.value = System.currentTimeMillis()
            }
            _ultimoError.value = primerErrorDetectado
        } finally {
            _sincronizando.value = false
        }

        if (necesitaRetry) SyncBatchOutcome.RETRY else SyncBatchOutcome.SUCCESS
    }

    private suspend fun procesarSubida(upload: PendingUploadEntity, remoteUid: String): Boolean {
        val archivo = File(upload.localFilePath)
        if (!archivo.exists() || archivo.length() <= 0L) {
            val msg = "Archivo temporal local no disponible para subir."
            pendingUploadDao.actualizarEstado(
                upload.id,
                SyncStatus.ERROR.name,
                null,
                msg,
                upload.retryCount + 1,
                System.currentTimeMillis()
            )
            _ultimoError.value = msg
            registrarLog("ERROR", "Storage", "$msg (${upload.entityId})")
            return true
        }

        return try {
            pendingUploadDao.actualizarEstado(
                upload.id,
                SyncStatus.SINCRONIZANDO.name,
                null,
                null,
                upload.retryCount,
                System.currentTimeMillis()
            )
            val targetPath = if (upload.entityType == SyncEntityType.PERFIL_PUBLICO.name) {
                "${Constantes.STORAGE_PERFILES}/$remoteUid"
            } else {
                upload.storagePath
            }
            val contentType = deducirMimeType(archivo, upload.entityType)
            val remoteUrl = supabase.uploadFile(
                storagePath = targetPath,
                file = archivo,
                contentType = contentType
            )
            val ahora = System.currentTimeMillis()

            localDb.withTransaction {
                pendingUploadDao.actualizarEstado(
                    upload.id,
                    ESTADO_COMPLETADO,
                    remoteUrl,
                    null,
                    upload.retryCount,
                    ahora
                )
                actualizarUrlTrasSubida(upload, remoteUrl, ahora)
            }
            registrarLog("INFO", "Storage", "Archivo subido a Supabase Storage (${upload.entityId})")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = SupabaseErrorMapper.mapearError(e)
            val transient = e is IOException ||
                (e is DeptBoardException.ErrorRemoto && (e.statusCode >= 500 || e.statusCode == 408 || e.statusCode == 429))
            val nuevoEstado = if (transient) SyncStatus.PENDIENTE.name else SyncStatus.ERROR.name
            pendingUploadDao.actualizarEstado(
                upload.id,
                nuevoEstado,
                null,
                msg,
                upload.retryCount + 1,
                System.currentTimeMillis()
            )
            _ultimoError.value = msg
            registrarLog("ERROR", "Storage", "Error al subir ${upload.entityId}: $msg")
            !transient
        }
    }

    private suspend fun actualizarUrlTrasSubida(
        upload: PendingUploadEntity,
        remoteUrl: String,
        ahora: Long
    ) {
        when (SyncEntityType.fromString(upload.entityType)) {
            SyncEntityType.PUBLICACION -> {
                publicacionDao.actualizarUrl(upload.entityId, remoteUrl, ahora)
                val ops = syncOperationDao.obtenerPorEntidad(SyncEntityType.PUBLICACION.name, upload.entityId)
                ops.filter { it.operationType == SyncOpType.CREATE.name }.forEach { op ->
                    val payload = SyncJson.decode<PublicacionCreatePayload>(op.payloadJson)
                    val actualizado = SyncJson.encode(payload.copy(url = remoteUrl))
                    syncOperationDao.actualizarPayload(op.id, actualizado, ahora)
                }
            }
            SyncEntityType.MENSAJE -> {
                mensajeChatDao.actualizarUrl(upload.entityId, remoteUrl, ahora)
                val ops = syncOperationDao.obtenerPorEntidad(SyncEntityType.MENSAJE.name, upload.entityId)
                ops.filter { it.operationType == SyncOpType.CREATE.name }.forEach { op ->
                    val payload = SyncJson.decode<MensajeCreatePayload>(op.payloadJson)
                    val actualizado = SyncJson.encode(payload.copy(url = remoteUrl))
                    syncOperationDao.actualizarPayload(op.id, actualizado, ahora)
                }
            }
            SyncEntityType.HISTORIA -> {
                historiaDao.actualizarImagenUrl(upload.entityId, remoteUrl, ahora)
                val ops = syncOperationDao.obtenerPorEntidad(SyncEntityType.HISTORIA.name, upload.entityId)
                ops.filter { it.operationType == SyncOpType.CREATE.name }.forEach { op ->
                    val payload = SyncJson.decode<HistoriaCreatePayload>(op.payloadJson)
                    val actualizado = SyncJson.encode(payload.copy(imagenUrl = remoteUrl))
                    syncOperationDao.actualizarPayload(op.id, actualizado, ahora)
                }
            }
            SyncEntityType.PERFIL_PUBLICO -> {
                usuarioDao.actualizarFotoUrl(upload.ownerLocalUid, remoteUrl, ahora)
                perfilPublicoDao.actualizarFotoUrl(upload.ownerLocalUid, remoteUrl, ahora)
                val ops = syncOperationDao.obtenerPorEntidad(SyncEntityType.USUARIO.name, upload.ownerLocalUid)
                ops.filter { it.operationType == SyncOpType.UPDATE.name }.forEach { op ->
                    val payload = runCatching { SyncJson.decode<UsuarioUpdatePerfilPayload>(op.payloadJson) }.getOrNull()
                    if (payload != null) {
                        val actualizado = SyncJson.encode(payload.copy(fotoUrl = remoteUrl))
                        syncOperationDao.actualizarPayload(op.id, actualizado, ahora)
                    }
                }
            }
            else -> Unit
        }
    }

    private suspend fun ejecutarOperacionRemota(
        op: SyncOperationEntity,
        remoteUid: String
    ): Result<Unit> {
        return try {
            val tipo = SyncEntityType.fromString(op.entityType)
            val accion = SyncOpType.fromString(op.operationType)

            when (tipo) {
                SyncEntityType.PUBLICACION -> ejecutarPublicacion(op, accion, remoteUid)
                SyncEntityType.COMENTARIO -> ejecutarComentario(op, accion, remoteUid)
                SyncEntityType.CHAT -> ejecutarChat(op, accion, remoteUid)
                SyncEntityType.MENSAJE -> ejecutarMensaje(op, accion, remoteUid)
                SyncEntityType.HISTORIA -> ejecutarHistoria(op, accion, remoteUid)
                SyncEntityType.COMUNIDAD -> ejecutarComunidad(op, accion, remoteUid)
                SyncEntityType.INVITACION -> ejecutarInvitacion(op, accion, remoteUid)
                SyncEntityType.USUARIO,
                SyncEntityType.PERFIL_PUBLICO -> ejecutarUsuario(op, remoteUid)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.WRITE, "${op.entityType}/${op.entityId}", remoteUid)
            Result.failure(e)
        }
    }

    private suspend fun ejecutarPublicacion(
        op: SyncOperationEntity,
        accion: SyncOpType,
        remoteUid: String
    ) {
        when (accion) {
            SyncOpType.CREATE -> {
                val payload = SyncJson.decode<PublicacionCreatePayload>(op.payloadJson)
                val urlResuelta = resolverUrlRemota(
                    entityType = SyncEntityType.PUBLICACION.name,
                    entityId = op.entityId,
                    urlActual = payload.url
                )
                val local = publicacionDao.obtenerPorId(op.entityId)
                val autorRemoto = resolverUuidUsuario(payload.autorId, op.ownerLocalUid, remoteUid)
                supabase.upsertUnit(
                    table = Constantes.TABLA_PUBLICACIONES,
                    body = SupabasePublicacionDto(
                        id = op.entityId,
                        autorId = autorRemoto,
                        titulo = payload.titulo,
                        texto = payload.texto,
                        tipo = payload.tipo,
                        url = urlResuelta,
                        categoria = payload.categoria,
                        fechaMillis = local?.fechaMillis ?: op.createdAtMillis,
                        destacada = payload.destacada
                    ),
                    onConflict = "id"
                )
            }
            SyncOpType.UPDATE -> {
                val payload = SyncJson.decode<PublicacionUpdateDestacadaPayload>(op.payloadJson)
                supabase.patch(
                    table = Constantes.TABLA_PUBLICACIONES,
                    filterQuery = "id=eq.${supabase.encodeQuery(op.entityId)}",
                    body = buildJsonObject { put("destacada", payload.destacada) }
                )
            }
            SyncOpType.DELETE -> {
                supabase.delete(
                    table = Constantes.TABLA_PUBLICACIONES,
                    filterQuery = "id=eq.${supabase.encodeQuery(op.entityId)}"
                )
            }
        }
    }

    private suspend fun ejecutarComentario(
        op: SyncOperationEntity,
        accion: SyncOpType,
        remoteUid: String
    ) {
        when (accion) {
            SyncOpType.CREATE -> {
                val payload = SyncJson.decode<ComentarioCreatePayload>(op.payloadJson)
                val local = comentarioDao.obtenerPorId(op.entityId)
                val autorRemoto = resolverUuidUsuario(payload.autorId, op.ownerLocalUid, remoteUid)
                supabase.upsertUnit(
                    table = Constantes.TABLA_COMENTARIOS,
                    body = SupabaseComentarioDto(
                        id = op.entityId,
                        publicacionId = payload.publicacionId,
                        autorId = autorRemoto,
                        texto = payload.texto,
                        fechaMillis = local?.fechaMillis ?: op.createdAtMillis
                    ),
                    onConflict = "id"
                )
            }
            SyncOpType.DELETE -> {
                supabase.delete(
                    table = Constantes.TABLA_COMENTARIOS,
                    filterQuery = "id=eq.${supabase.encodeQuery(op.entityId)}"
                )
            }
            SyncOpType.UPDATE -> Unit
        }
    }

    private suspend fun ejecutarChat(
        op: SyncOperationEntity,
        accion: SyncOpType,
        remoteUid: String
    ) {
        when (accion) {
            SyncOpType.CREATE -> {
                val payload = SyncJson.decode<ChatCreatePayload>(op.payloadJson)
                val existente = supabase.selectSingleOrNull<SupabaseChatDto>(
                    table = Constantes.TABLA_CHATS,
                    query = "select=id&id=eq.${supabase.encodeQuery(op.entityId)}"
                )
                if (existente != null) return
                val miembrosMapeados = mapearListaUuids(payload.miembros, op.ownerLocalUid, remoteUid)
                val creadorRemoto = resolverUuidUsuario(
                    payload.creadorId ?: op.ownerLocalUid,
                    op.ownerLocalUid,
                    remoteUid
                )
                val miembrosEnviados = miembrosMapeados.take(100)
                val remoteUidSesion = supabase.currentUserId ?: remoteUid
                registrarLog(
                    "DEBUG",
                    "CHAT_RLS",
                    "Preparando CREATE: chatId=${op.entityId}, " +
                        "ownerLocalUid=${op.ownerLocalUid}, " +
                        "remoteUidSesion=${remoteUidSesion}, " +
                        "remoteUidProceso=${remoteUid}, " +
                        "payloadCreadorId=${payload.creadorId}, " +
                        "creadorRemoto=${creadorRemoto}, " +
                        "tipo=${payload.tipo}, " +
                        "miembrosEnviados=${miembrosEnviados}, " +
                        "miembroIncluyeSesion=${remoteUidSesion in miembrosEnviados}, " +
                        "creadorCoincideSesion=${creadorRemoto == remoteUidSesion}"
                )
                supabase.upsertUnit(
                    table = Constantes.TABLA_CHATS,
                    body = SupabaseChatDto(
                        id = op.entityId,
                        nombre = payload.nombre,
                        tipo = payload.tipo,
                        miembros = miembrosEnviados,
                        comunidadId = payload.comunidadId?.takeIf { it.isNotBlank() },
                        creadorId = creadorRemoto
                    ),
                    onConflict = "id"
                )
            }
            SyncOpType.DELETE -> {
                supabase.delete(
                    table = Constantes.TABLA_CHATS,
                    filterQuery = "id=eq.${supabase.encodeQuery(op.entityId)}"
                )
            }
            SyncOpType.UPDATE -> Unit
        }
    }

    private suspend fun ejecutarHistoria(
        op: SyncOperationEntity,
        accion: SyncOpType,
        remoteUid: String
    ) {
        when (accion) {
            SyncOpType.CREATE -> {
                val payload = SyncJson.decode<HistoriaCreatePayload>(op.payloadJson)
                val urlResuelta = resolverUrlRemota(
                    entityType = SyncEntityType.HISTORIA.name,
                    entityId = op.entityId,
                    urlActual = payload.imagenUrl
                )
                val local = historiaDao.obtenerPorId(op.entityId)
                val autorRemoto = resolverUuidUsuario(payload.autorId, op.ownerLocalUid, remoteUid)
                val vistasMapeadas = mapearListaUuids(payload.vistaPorUids, op.ownerLocalUid, remoteUid)
                supabase.upsertUnit(
                    table = Constantes.TABLA_HISTORIAS,
                    body = SupabaseHistoriaDto(
                        id = op.entityId,
                        autorId = autorRemoto,
                        tipo = payload.tipo,
                        texto = payload.texto,
                        imagenUrl = urlResuelta,
                        colorFondoArgb = payload.colorFondoArgb,
                        fechaMillis = local?.fechaMillis ?: op.createdAtMillis,
                        expiraMillis = payload.expiraMillis,
                        vistaPorUids = vistasMapeadas.take(200)
                    ),
                    onConflict = "id"
                )
            }
            SyncOpType.UPDATE -> {
                supabase.rpcUnit(
                    functionName = Constantes.RPC_REGISTRAR_VISTA_HISTORIA,
                    params = RegistrarVistaHistoriaParams(historiaId = op.entityId)
                )
            }
            SyncOpType.DELETE -> {
                supabase.delete(
                    table = Constantes.TABLA_HISTORIAS,
                    filterQuery = "id=eq.${supabase.encodeQuery(op.entityId)}"
                )
            }
        }
    }

    private suspend fun ejecutarComunidad(
        op: SyncOperationEntity,
        accion: SyncOpType,
        remoteUid: String
    ) {
        when (accion) {
            SyncOpType.CREATE -> {
                val payload = SyncJson.decode<ComunidadCreatePayload>(op.payloadJson)
                if (op.entityId == Constantes.COMUNIDAD_GENERAL_ID) {
                    val existente = supabase.selectSingleOrNull<SupabaseComunidadDto>(
                        table = Constantes.TABLA_COMUNIDADES,
                        query = "select=id&id=eq.${supabase.encodeQuery(op.entityId)}"
                    )
                    if (existente != null) return
                }
                val local = comunidadDao.obtenerPorId(op.entityId)
                val creadorRemoto = resolverUuidUsuario(payload.creadorId, op.ownerLocalUid, remoteUid)
                val miembrosMapeados = mapearListaUuids(payload.miembros, op.ownerLocalUid, remoteUid)
                supabase.upsertUnit(
                    table = Constantes.TABLA_COMUNIDADES,
                    body = SupabaseComunidadDto(
                        id = op.entityId,
                        nombre = payload.nombre,
                        descripcion = payload.descripcion,
                        creadorId = creadorRemoto,
                        canalAvisosId = payload.canalAvisosId,
                        gruposIds = payload.gruposIds.take(50),
                        miembros = miembrosMapeados.take(100),
                        fechaMillis = local?.fechaMillis ?: op.createdAtMillis
                    ),
                    onConflict = "id"
                )
            }
            SyncOpType.UPDATE -> {
                val payload = SyncJson.decode<ComunidadAddGrupoPayload>(op.payloadJson)
                val miembrosMapeados = mapearListaUuids(payload.miembros, op.ownerLocalUid, remoteUid)
                supabase.rpcUnit(
                    functionName = Constantes.RPC_AGREGAR_GRUPO_COMUNIDAD,
                    params = AgregarGrupoComunidadParams(
                        comunidadId = payload.comunidadId,
                        grupoId = payload.grupoId,
                        miembros = miembrosMapeados
                    )
                )
            }
            SyncOpType.DELETE -> {
                supabase.delete(
                    table = Constantes.TABLA_COMUNIDADES,
                    filterQuery = "id=eq.${supabase.encodeQuery(op.entityId)}"
                )
            }
        }
    }

    private suspend fun ejecutarMensaje(
        op: SyncOperationEntity,
        accion: SyncOpType,
        remoteUid: String
    ) {
        when (accion) {
            SyncOpType.CREATE -> {
                val payload = SyncJson.decode<MensajeCreatePayload>(op.payloadJson)
                val urlResuelta = resolverUrlRemota(
                    entityType = SyncEntityType.MENSAJE.name,
                    entityId = op.entityId,
                    urlActual = payload.url
                )
                val local = mensajeChatDao.obtenerPorId(op.entityId)
                val autorRemoto = resolverUuidUsuario(payload.autorId, op.ownerLocalUid, remoteUid)
                supabase.upsertUnit(
                    table = Constantes.TABLA_MENSAJES_CHAT,
                    body = SupabaseMensajeChatDto(
                        id = op.entityId,
                        chatId = op.parentId ?: payload.chatId,
                        autorId = autorRemoto,
                        texto = payload.texto,
                        tipo = payload.tipo,
                        url = urlResuelta,
                        fechaMillis = local?.fechaMillis ?: op.createdAtMillis
                    ),
                    onConflict = "id"
                )
            }
            SyncOpType.DELETE -> {
                supabase.delete(
                    table = Constantes.TABLA_MENSAJES_CHAT,
                    filterQuery = "id=eq.${supabase.encodeQuery(op.entityId)}"
                )
            }
            SyncOpType.UPDATE -> Unit
        }
    }

    private suspend fun ejecutarInvitacion(
        op: SyncOperationEntity,
        accion: SyncOpType,
        remoteUid: String
    ) {
        when (accion) {
            SyncOpType.CREATE -> {
                val payload = SyncJson.decode<InvitacionCreatePayload>(op.payloadJson)
                val creadaPorRemoto = resolverUuidUsuario(payload.creadaPor, op.ownerLocalUid, remoteUid)
                supabase.upsertUnit(
                    table = Constantes.TABLA_INVITACIONES,
                    body = SupabaseInvitacionDto(
                        codigo = op.entityId,
                        creadaPor = creadaPorRemoto,
                        usada = payload.usada,
                        rolAsignado = payload.rolAsignado
                    ),
                    onConflict = "codigo"
                )
            }
            SyncOpType.DELETE -> {
                supabase.delete(
                    table = Constantes.TABLA_INVITACIONES,
                    filterQuery = "codigo=eq.${supabase.encodeQuery(op.entityId)}"
                )
            }
            SyncOpType.UPDATE -> Unit
        }
    }

    private suspend fun ejecutarUsuario(op: SyncOperationEntity, remoteUid: String) {
        val targetUsuario = usuarioDao.obtenerPorUid(op.entityId)
            ?: usuarioDao.obtenerPorRemoteUid(op.entityId)
        val targetRemoteUid = when {
            !targetUsuario?.remoteUid.isNullOrBlank() -> targetUsuario!!.remoteUid!!
            op.entityId == op.ownerLocalUid -> remoteUid
            targetUsuario?.esCuentaRemota == true && esUuidValido(targetUsuario.uid) -> targetUsuario.uid
            esUuidValido(op.entityId) -> op.entityId
            else -> throw IllegalStateException(
                "El usuario '${targetUsuario?.username ?: op.entityId}' aún no ha vinculado su cuenta con Supabase."
            )
        }

        val patchBody = when {
            op.payloadJson.contains("\"nombreVisible\"") -> {
                val payload = SyncJson.decode<UsuarioUpdatePerfilPayload>(op.payloadJson)
                val fotoResuelta = resolverUrlRemota(
                    entityType = SyncEntityType.PERFIL_PUBLICO.name,
                    entityId = op.entityId,
                    urlActual = payload.fotoUrl
                )
                buildJsonObject {
                    put("nombre_visible", payload.nombreVisible)
                    put("foto_url", fotoResuelta)
                }
            }
            op.payloadJson.contains("\"rol\"") -> {
                val payload = SyncJson.decode<UsuarioUpdateRolPayload>(op.payloadJson)
                buildJsonObject { put("rol", payload.rol) }
            }
            op.payloadJson.contains("\"activo\"") -> {
                val payload = SyncJson.decode<UsuarioUpdateActivoPayload>(op.payloadJson)
                buildJsonObject { put("activo", payload.activo) }
            }
            else -> return
        }

        supabase.patch(
            table = Constantes.TABLA_USUARIOS,
            filterQuery = "uid=eq.${supabase.encodeQuery(targetRemoteUid)}",
            body = patchBody
        )
    }

    private suspend fun resolverUuidUsuario(
        candidatoUid: String,
        ownerLocalUid: String,
        remoteUidActual: String
    ): String {
        if (candidatoUid == ownerLocalUid) return remoteUidActual
        val buscado = usuarioDao.obtenerPorUid(candidatoUid)?.remoteUid ?: candidatoUid
        return if (esUuidValido(buscado)) buscado else remoteUidActual
    }

    private suspend fun mapearListaUuids(
        origen: List<String>,
        ownerLocalUid: String,
        remoteUidActual: String
    ): List<String> {
        val resultado = mutableListOf<String>()
        for (item in origen) {
            val mapped = when {
                item == ownerLocalUid -> remoteUidActual
                esUuidValido(item) -> item
                else -> usuarioDao.obtenerPorUid(item)?.remoteUid
            }
            if (!mapped.isNullOrBlank() && esUuidValido(mapped) && mapped !in resultado) {
                resultado += mapped
            }
        }
        if (remoteUidActual !in resultado && esUuidValido(remoteUidActual)) {
            resultado.add(0, remoteUidActual)
        }
        return resultado
    }

    private suspend fun resolverUrlRemota(
        entityType: String,
        entityId: String,
        urlActual: String?
    ): String? {
        if (urlActual.isNullOrBlank()) return null
        if (!urlActual.startsWith("file://")) return urlActual
        val upload = pendingUploadDao.obtenerPorEntidad(entityType, entityId)
        if (upload != null && upload.status == ESTADO_COMPLETADO && !upload.remoteDownloadUrl.isNullOrBlank()) {
            return upload.remoteDownloadUrl
        }
        throw IllegalStateException("Archivo multimedia aún pendiente de subir a Supabase Storage.")
    }

    private suspend fun finalizarOperacionExitosa(op: SyncOperationEntity) {
        val tipo = SyncEntityType.fromString(op.entityType)
        val accion = SyncOpType.fromString(op.operationType)

        localDb.withTransaction {
            syncOperationDao.eliminarPorId(op.id)
            if (accion == SyncOpType.DELETE) {
                when (tipo) {
                    SyncEntityType.PUBLICACION -> {
                        publicacionDao.eliminarPorId(op.entityId)
                        comentarioDao.eliminarPorPublicacion(op.entityId)
                    }
                    SyncEntityType.COMENTARIO -> comentarioDao.eliminarPorId(op.entityId)
                    SyncEntityType.CHAT -> chatDao.eliminarPorId(op.entityId)
                    SyncEntityType.MENSAJE -> mensajeChatDao.eliminarPorId(op.entityId)
                    SyncEntityType.HISTORIA -> historiaDao.eliminarPorId(op.entityId)
                    SyncEntityType.COMUNIDAD -> comunidadDao.eliminarPorId(op.entityId)
                    SyncEntityType.INVITACION -> invitacionDao.eliminarPorCodigo(op.entityId)
                    else -> Unit
                }
            } else {
                actualizarSyncStatusEntidad(op.entityType, op.entityId, SyncStatus.SINCRONIZADO)
            }
        }

        // Limpiar archivo temporal local solo cuando la fila ya se confirmó en Supabase
        val uploadEntityType = if (tipo == SyncEntityType.USUARIO) {
            SyncEntityType.PERFIL_PUBLICO.name
        } else {
            op.entityType
        }
        val pendientesRestantes = syncOperationDao.contarPorEntidad(op.entityType, op.entityId)
        if (pendientesRestantes == 0) {
            val upload = pendingUploadDao.obtenerPorEntidad(uploadEntityType, op.entityId)
            if (upload != null && upload.status == ESTADO_COMPLETADO) {
                runCatching { File(upload.localFilePath).delete() }
                pendingUploadDao.eliminarPorId(upload.id)
            }
        }
        realtimeSync.notificarCambioLocal(tablaParaEntidad(tipo))
        registrarLog("INFO", op.entityType, "Sincronizado ${op.operationType} (${op.entityId})")
    }

    private fun tablaParaEntidad(tipo: SyncEntityType): String = when (tipo) {
        SyncEntityType.PUBLICACION -> Constantes.TABLA_PUBLICACIONES
        SyncEntityType.COMENTARIO -> Constantes.TABLA_COMENTARIOS
        SyncEntityType.CHAT -> Constantes.TABLA_CHATS
        SyncEntityType.MENSAJE -> Constantes.TABLA_MENSAJES_CHAT
        SyncEntityType.HISTORIA -> Constantes.TABLA_HISTORIAS
        SyncEntityType.COMUNIDAD -> Constantes.TABLA_COMUNIDADES
        SyncEntityType.INVITACION -> Constantes.TABLA_INVITACIONES
        SyncEntityType.USUARIO,
        SyncEntityType.PERFIL_PUBLICO -> Constantes.TABLA_USUARIOS
    }

    private suspend fun actualizarSyncStatusEntidad(
        entityType: String,
        entityId: String,
        status: SyncStatus
    ) {
        when (SyncEntityType.fromString(entityType)) {
            SyncEntityType.PUBLICACION -> publicacionDao.actualizarSyncStatus(entityId, status.name)
            SyncEntityType.COMENTARIO -> comentarioDao.actualizarSyncStatus(entityId, status.name)
            SyncEntityType.CHAT -> chatDao.actualizarSyncStatus(entityId, status.name)
            SyncEntityType.MENSAJE -> mensajeChatDao.actualizarSyncStatus(entityId, status.name)
            SyncEntityType.HISTORIA -> historiaDao.actualizarSyncStatus(entityId, status.name)
            SyncEntityType.COMUNIDAD -> comunidadDao.actualizarSyncStatus(entityId, status.name)
            SyncEntityType.INVITACION -> invitacionDao.actualizarSyncStatus(entityId, status.name)
            SyncEntityType.USUARIO,
            SyncEntityType.PERFIL_PUBLICO -> {
                usuarioDao.actualizarSyncStatus(entityId, status.name)
                perfilPublicoDao.actualizarSyncStatus(entityId, status.name)
            }
        }
    }

    private fun clasificarError(error: Throwable, operationType: String): FailureKind {
        val root = generateSequence(error) { it.cause }.firstOrNull {
            it is DeptBoardException || it is IOException
        } ?: error

        return when (root) {
            is IOException -> FailureKind.TRANSIENT
            is DeptBoardException.AutenticacionRequerida,
            is DeptBoardException.ServidorNoConfigurado -> FailureKind.AUTH_REQUIRED
            is DeptBoardException.ErrorRemoto -> when {
                root.statusCode == 401 -> FailureKind.AUTH_REQUIRED
                root.statusCode == 404 && operationType == SyncOpType.DELETE.name -> FailureKind.ALREADY_DELETED
                root.statusCode == 408 || root.statusCode == 429 || root.statusCode >= 500 -> FailureKind.TRANSIENT
                else -> FailureKind.PERMANENT_ERROR
            }
            is IllegalStateException -> {
                if (root.message?.contains("Storage", ignoreCase = true) == true) {
                    FailureKind.TRANSIENT
                } else {
                    FailureKind.AUTH_REQUIRED
                }
            }
            else -> FailureKind.PERMANENT_ERROR
        }
    }

    private fun deducirMimeType(archivo: File, entityType: String): String {
        return when (archivo.extension.lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "pdf" -> "application/pdf"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            else -> if (entityType == SyncEntityType.PUBLICACION.name) {
                "application/octet-stream"
            } else {
                "image/jpeg"
            }
        }
    }

    private fun esUuidValido(valor: String?): Boolean =
        !valor.isNullOrBlank() && UUID_REGEX.matches(valor)

    private fun perteneceASesionActual(
        ownerLocalUid: String,
        localUidActivo: String,
        remoteUid: String
    ): Boolean {
        return ownerLocalUid == localUidActivo || ownerLocalUid == remoteUid
    }

    private fun registrarLog(nivel: String, origen: String, mensaje: String) {
        Log.d("DeptBoardSync", "[$nivel][$origen] $mensaje")
        _logs.update { lista ->
            (listOf(SyncDiagnosticEntry(System.currentTimeMillis(), nivel, origen, mensaje)) + lista)
                .take(50)
        }
    }

    private data class SyncQueueSnapshot(
        val conectado: Boolean,
        val remoteUid: String?,
        val localUid: String?,
        val ops: List<SyncOperationEntity>,
        val uploads: List<PendingUploadEntity>
    )

    private data class RuntimeSyncFlags(
        val sincronizando: Boolean,
        val realtimeConectado: Boolean,
        val ultimoError: String?,
        val ultimaSyncMillis: Long?
    )

    companion object {
        const val WORK_UNIQUE_SYNC = "deptboard_sync_unique"
        const val WORK_PERIODIC_SYNC = "deptboard_sync_periodic"
        const val ESTADO_COMPLETADO = "COMPLETADO"
        private val UUID_REGEX = Regex(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
        )
    }
}
