package com.example.data.repository

import androidx.room.withTransaction
import com.example.core.Constantes
import com.example.core.DeptBoardException
import com.example.core.NetworkMonitor
import com.example.core.OperationType
import com.example.core.SyncManager
import com.example.core.SyncReconciler
import com.example.core.logSupabaseError
import com.example.data.local.DeptBoardDatabase
import com.example.data.local.DeptBoardDatabaseSeeder
import com.example.data.local.PerfilPublicoDao
import com.example.data.local.SesionLocalDao
import com.example.data.local.SyncOperationDao
import com.example.data.local.SyncOperationEntity
import com.example.data.local.UsuarioDao
import com.example.data.remote.supabase.SupabaseClient
import com.example.data.remote.supabase.SupabasePerfilPublicoDto
import com.example.data.remote.supabase.SupabaseRealtimeSync
import com.example.data.remote.supabase.SupabaseUsuarioDto
import com.example.data.sync.SyncJson
import com.example.data.sync.UsuarioUpdatePerfilPayload
import com.example.domain.model.PerfilPublico
import com.example.domain.model.SyncEntityType
import com.example.domain.model.SyncOpType
import com.example.domain.model.SyncStatus
import com.example.domain.model.Usuario
import com.example.domain.repository.UsuarioRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UsuarioRepositoryImpl @Inject constructor(
    private val supabase: SupabaseClient,
    private val realtimeSync: SupabaseRealtimeSync,
    private val localDb: DeptBoardDatabase,
    private val seeder: DeptBoardDatabaseSeeder,
    private val sesionLocalDao: SesionLocalDao,
    private val usuarioDao: UsuarioDao,
    private val perfilPublicoDao: PerfilPublicoDao,
    private val syncOperationDao: SyncOperationDao,
    private val networkMonitor: NetworkMonitor,
    private val syncManager: SyncManager,
    private val syncReconciler: SyncReconciler
) : UsuarioRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observarUsuarioActual(uid: String): Flow<Usuario?> = channelFlow {
        seeder.asegurarDatosIniciales()

        val syncJob = launch {
            combine(
                syncManager.observarRemoteUid(),
                networkMonitor.isConnected
            ) { remoteUid, conectado -> remoteUid to conectado }
                .flatMapLatest { (remoteUid, conectado) ->
                    val localUser = usuarioDao.obtenerPorUidORemoteUid(uid)
                    val targetRemoteUid = localUser?.remoteUid
                        ?: if (remoteUid != null && (uid == remoteUid || localUser?.esCuentaRemota == true)) remoteUid else null

                    if (conectado &&
                        supabase.config.estaConfigurado &&
                        remoteUid != null &&
                        targetRemoteUid == remoteUid
                    ) {
                        realtimeSync.observarRefrescosTabla(Constantes.TABLA_USUARIOS)
                            .let { flow ->
                                kotlinx.coroutines.flow.flow {
                                    flow.collect { emit(remoteUid) }
                                }
                            }
                    } else {
                        emptyFlow()
                    }
                }
                .collect { remoteUid ->
                    runCatching {
                        val remoto = supabase.selectSingleOrNull<SupabaseUsuarioDto>(
                            table = Constantes.TABLA_USUARIOS,
                            query = "select=*&uid=eq.${supabase.encodeQuery(remoteUid)}"
                        )?.toDomain()
                        if (remoto != null) {
                            syncReconciler.reconciliarUsuarios(listOf(remoto))
                        }
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        logSupabaseError(err, OperationType.GET, "${Constantes.TABLA_USUARIOS}/$remoteUid", remoteUid)
                    }
                }
        }

        usuarioDao.observarPorUidORemoteUid(uid)
            .collect { entity -> send(entity?.toDomain()) }

        syncJob.cancel()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observarPerfilesPublicos(): Flow<Map<String, PerfilPublico>> = channelFlow {
        seeder.asegurarDatosIniciales()

        val syncJob = launch {
            combine(
                syncManager.observarRemoteUid(),
                networkMonitor.isConnected
            ) { remoteUid, conectado -> remoteUid to conectado }
                .flatMapLatest { (remoteUid, conectado) ->
                    if (conectado && supabase.config.estaConfigurado && remoteUid != null) {
                        realtimeSync.observarRefrescosTabla(Constantes.TABLA_PERFILES_PUBLICOS)
                    } else {
                        emptyFlow()
                    }
                }
                .collect {
                    runCatching {
                        val remotos = supabase.selectList<SupabasePerfilPublicoDto>(
                            table = Constantes.TABLA_PERFILES_PUBLICOS,
                            query = "select=*"
                        ).map { it.toDomain() }
                        syncReconciler.reconciliarPerfilesPublicos(remotos)
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        logSupabaseError(err, OperationType.LIST, Constantes.TABLA_PERFILES_PUBLICOS, supabase.currentUserId)
                    }
                }
        }

        combine(
            perfilPublicoDao.observarTodos(),
            usuarioDao.observarTodos()
        ) { perfilesEntities, usuariosEntities ->
            val mapa = mutableMapOf<String, PerfilPublico>()
            perfilesEntities.forEach { entity ->
                val domain = entity.toDomain()
                mapa[domain.uid] = domain
            }
            // Asegura resolución cruzada entre UID local (p.ej. admin_yandry) y remoteUid
            usuariosEntities.forEach { u ->
                val rUid = u.remoteUid
                if (!rUid.isNullOrBlank()) {
                    val perfil = mapa[rUid] ?: mapa[u.uid] ?: u.toPerfilPublicoEntity().toDomain()
                    mapa.putIfAbsent(u.uid, perfil.copy(uid = u.uid))
                    mapa.putIfAbsent(rUid, perfil.copy(uid = rUid))
                }
            }
            mapa
        }.collect { send(it) }

        syncJob.cancel()
    }

    override suspend fun actualizarPerfil(nombreVisible: String?, fotoUrl: String?): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: supabase.currentUserId
                ?: return Result.failure(DeptBoardException.SinPermiso())

            val usuarioLocal = usuarioDao.obtenerPorUidORemoteUid(uid)
            val targetUid = usuarioLocal?.uid ?: uid
            val nombreLimpio = nombreVisible?.trim().orEmpty()
            val fotoLimpia = fotoUrl?.trim()?.takeIf { it.isNotEmpty() }
            val ahora = System.currentTimeMillis()
            val payloadJson = SyncJson.encode(
                UsuarioUpdatePerfilPayload(
                    nombreVisible = nombreLimpio,
                    fotoUrl = fotoLimpia
                )
            )
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

            localDb.withTransaction {
                usuarioDao.actualizarPerfil(targetUid, nombreLimpio, fotoLimpia, estadoInicial.name, ahora)
                perfilPublicoDao.actualizarPerfil(targetUid, nombreLimpio, fotoLimpia, estadoInicial.name, ahora)

                syncOperationDao.eliminarPorEntidadYTipo(
                    SyncEntityType.USUARIO.name,
                    targetUid,
                    SyncOpType.UPDATE.name
                )
                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.USUARIO.name,
                        entityId = targetUid,
                        parentId = null,
                        operationType = SyncOpType.UPDATE.name,
                        payloadJson = payloadJson,
                        ownerLocalUid = targetUid,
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
            logSupabaseError(e, OperationType.UPDATE, Constantes.TABLA_USUARIOS, supabase.currentUserId)
            Result.failure(e)
        }
    }

    override suspend fun sincronizarPushToken(uid: String?) {
        val targetLocalUid = uid ?: sesionLocalDao.obtenerUid() ?: supabase.currentUserId ?: return
        val existente = runCatching { usuarioDao.obtenerPorUidORemoteUid(targetLocalUid) }.getOrNull()
        val token = existente?.pushToken?.takeIf { it.isNotBlank() } ?: return
        val targetRemoteUid = existente.remoteUid ?: targetLocalUid
        if (supabase.currentUserId == targetRemoteUid &&
            networkMonitor.estaConectadoAhora() &&
            supabase.config.estaConfigurado
        ) {
            runCatching {
                supabase.patch(
                    table = Constantes.TABLA_USUARIOS,
                    filterQuery = "uid=eq.${supabase.encodeQuery(targetRemoteUid)}",
                    body = buildJsonObject { put("push_token", token) }
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
                logSupabaseError(err, OperationType.UPDATE, "${Constantes.TABLA_USUARIOS}/$targetRemoteUid", targetRemoteUid)
            }
        }
    }

    override suspend fun guardarPushToken(token: String) {
        val localUid = sesionLocalDao.obtenerUid() ?: supabase.currentUserId ?: return
        if (token.isBlank()) return
        val usuario = runCatching { usuarioDao.obtenerPorUidORemoteUid(localUid) }.getOrNull()
        val targetLocalUid = usuario?.uid ?: localUid
        runCatching { usuarioDao.actualizarPushToken(targetLocalUid, token) }
        val targetRemoteUid = usuario?.remoteUid ?: localUid
        if (supabase.currentUserId == targetRemoteUid &&
            networkMonitor.estaConectadoAhora() &&
            supabase.config.estaConfigurado
        ) {
            runCatching {
                supabase.patch(
                    table = Constantes.TABLA_USUARIOS,
                    filterQuery = "uid=eq.${supabase.encodeQuery(targetRemoteUid)}",
                    body = buildJsonObject { put("push_token", token) }
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
                logSupabaseError(err, OperationType.UPDATE, "${Constantes.TABLA_USUARIOS}/$targetRemoteUid", targetRemoteUid)
            }
        }
    }
}
