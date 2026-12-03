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
import com.example.data.local.InvitacionDao
import com.example.data.local.InvitacionEntity
import com.example.data.local.PerfilPublicoDao
import com.example.data.local.SesionLocalDao
import com.example.data.local.SyncOperationDao
import com.example.data.local.SyncOperationEntity
import com.example.data.local.UsuarioDao
import com.example.data.remote.supabase.SupabaseClient
import com.example.data.remote.supabase.SupabaseInvitacionDto
import com.example.data.remote.supabase.SupabaseRealtimeSync
import com.example.data.remote.supabase.SupabaseUsuarioDto
import com.example.data.sync.DeleteEntityPayload
import com.example.data.sync.InvitacionCreatePayload
import com.example.data.sync.SyncJson
import com.example.data.sync.UsuarioUpdateActivoPayload
import com.example.data.sync.UsuarioUpdateRolPayload
import com.example.domain.model.Invitacion
import com.example.domain.model.RolUsuario
import com.example.domain.model.SyncEntityType
import com.example.domain.model.SyncOpType
import com.example.domain.model.SyncStatus
import com.example.domain.model.Usuario
import com.example.domain.repository.AdminRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.security.SecureRandom
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AdminRepositoryImpl @Inject constructor(
    private val supabase: SupabaseClient,
    private val realtimeSync: SupabaseRealtimeSync,
    private val networkMonitor: NetworkMonitor,
    private val localDb: DeptBoardDatabase,
    private val seeder: DeptBoardDatabaseSeeder,
    private val sesionLocalDao: SesionLocalDao,
    private val usuarioDao: UsuarioDao,
    private val perfilPublicoDao: PerfilPublicoDao,
    private val invitacionDao: InvitacionDao,
    private val syncOperationDao: SyncOperationDao,
    private val syncManager: SyncManager,
    private val syncReconciler: SyncReconciler
) : AdminRepository {

    private val random = SecureRandom()

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observarTodosLosUsuarios(): Flow<List<Usuario>> = channelFlow {
        seeder.asegurarDatosIniciales()

        val syncJob = launch {
            combine(
                syncManager.observarRemoteUid(),
                networkMonitor.isConnected
            ) { remoteUid, conectado -> remoteUid to conectado }
                .flatMapLatest { (remoteUid, conectado) ->
                    if (conectado && supabase.config.estaConfigurado && remoteUid != null) {
                        realtimeSync.observarRefrescosTabla(Constantes.TABLA_USUARIOS)
                    } else {
                        emptyFlow()
                    }
                }
                .collect {
                    runCatching {
                        val remotos = supabase.selectList<SupabaseUsuarioDto>(
                            table = Constantes.TABLA_USUARIOS,
                            query = "select=*&order=username.asc"
                        ).map { it.toDomain() }
                        syncReconciler.reconciliarUsuarios(remotos)
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        logSupabaseError(err, OperationType.LIST, Constantes.TABLA_USUARIOS, supabase.currentUserId)
                    }
                }
        }

        usuarioDao.observarTodos()
            .map { lista -> lista.map { it.toDomain() } }
            .collect { send(it) }

        syncJob.cancel()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observarInvitaciones(): Flow<List<Invitacion>> = channelFlow {
        val syncJob = launch {
            combine(
                syncManager.observarRemoteUid(),
                networkMonitor.isConnected
            ) { remoteUid, conectado -> remoteUid to conectado }
                .flatMapLatest { (remoteUid, conectado) ->
                    if (conectado && supabase.config.estaConfigurado && remoteUid != null) {
                        realtimeSync.observarRefrescosTabla(Constantes.TABLA_INVITACIONES)
                    } else {
                        emptyFlow()
                    }
                }
                .collect {
                    runCatching {
                        val remotas = supabase.selectList<SupabaseInvitacionDto>(
                            table = Constantes.TABLA_INVITACIONES,
                            query = "select=*&order=codigo.desc"
                        ).map { it.toDomain() }
                        syncReconciler.reconciliarInvitaciones(
                            remotos = remotas,
                            isFromCache = false
                        )
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        logSupabaseError(err, OperationType.LIST, Constantes.TABLA_INVITACIONES, supabase.currentUserId)
                    }
                }
        }

        invitacionDao.observarTodas()
            .map { lista -> lista.map { it.toDomain() } }
            .collect { send(it) }

        syncJob.cancel()
    }

    override suspend fun cambiarRolUsuario(uid: String, nuevoRol: RolUsuario): Result<Unit> {
        return try {
            val adminUid = obtenerAdminUid()
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

            localDb.withTransaction {
                usuarioDao.actualizarRol(uid, nuevoRol.name, estadoInicial.name, ahora)
                perfilPublicoDao.actualizarRol(uid, nuevoRol.name, estadoInicial.name, ahora)
                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.USUARIO.name,
                        entityId = uid,
                        parentId = null,
                        operationType = SyncOpType.UPDATE.name,
                        payloadJson = SyncJson.encode(UsuarioUpdateRolPayload(nuevoRol.name)),
                        ownerLocalUid = adminUid,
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
            logSupabaseError(e, OperationType.UPDATE, "${Constantes.TABLA_USUARIOS}/$uid", supabase.currentUserId)
            Result.failure(e)
        }
    }

    override suspend fun cambiarEstadoActivo(uid: String, activo: Boolean): Result<Unit> {
        return try {
            val adminUid = obtenerAdminUid()
                ?: return Result.failure(DeptBoardException.SinPermiso())
            if (adminUid == uid && !activo) {
                return Result.failure(
                    DeptBoardException.SinPermiso("No puedes desactivar tu propia cuenta de administrador.")
                )
            }

            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

            localDb.withTransaction {
                usuarioDao.actualizarActivo(uid, activo, estadoInicial.name, ahora)
                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.USUARIO.name,
                        entityId = uid,
                        parentId = null,
                        operationType = SyncOpType.UPDATE.name,
                        payloadJson = SyncJson.encode(UsuarioUpdateActivoPayload(activo)),
                        ownerLocalUid = adminUid,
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
            logSupabaseError(e, OperationType.UPDATE, "${Constantes.TABLA_USUARIOS}/$uid", supabase.currentUserId)
            Result.failure(e)
        }
    }

    override suspend fun generarInvitacion(
        rolAsignado: RolUsuario
    ): Result<Invitacion> {
        return try {
            val adminUid = obtenerAdminUid()
                ?: return Result.failure(DeptBoardException.SinPermiso())

            val codigo = generarCodigoAleatorio()
            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

            localDb.withTransaction {
                invitacionDao.upsert(
                    InvitacionEntity(
                        codigo = codigo,
                        creadaPor = adminUid,
                        usada = false,
                        rolAsignado = rolAsignado.name,
                        syncStatus = estadoInicial.name,
                        eliminadoLocalmente = false,
                        updatedAtMillis = ahora
                    )
                )
                syncOperationDao.upsert(
                    SyncOperationEntity(
                        id = UUID.randomUUID().toString().replace("-", "").take(20),
                        entityType = SyncEntityType.INVITACION.name,
                        entityId = codigo,
                        parentId = null,
                        operationType = SyncOpType.CREATE.name,
                        payloadJson = SyncJson.encode(
                            InvitacionCreatePayload(
                                creadaPor = adminUid,
                                usada = false,
                                rolAsignado = rolAsignado.name
                            )
                        ),
                        ownerLocalUid = adminUid,
                        status = estadoInicial.name,
                        retryCount = 0,
                        lastError = null,
                        createdAtMillis = ahora,
                        updatedAtMillis = ahora
                    )
                )
            }

            syncManager.programarSincronizacion()
            Result.success(
                Invitacion(
                    codigo = codigo,
                    creadaPor = adminUid,
                    usada = false,
                    rolAsignado = rolAsignado,
                    syncStatus = estadoInicial
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.CREATE, Constantes.TABLA_INVITACIONES, supabase.currentUserId)
            Result.failure(e)
        }
    }

    override suspend fun revocarInvitacion(codigo: String): Result<Unit> {
        return try {
            val adminUid = obtenerAdminUid()
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val ahora = System.currentTimeMillis()
            val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE else SyncStatus.ESPERANDO_AUTH

            localDb.withTransaction {
                val ops = syncOperationDao.obtenerPorEntidad(SyncEntityType.INVITACION.name, codigo)
                val eraCreateSinSubir = ops.any { it.operationType == SyncOpType.CREATE.name }
                syncOperationDao.eliminarPorEntidad(SyncEntityType.INVITACION.name, codigo)

                if (eraCreateSinSubir) {
                    invitacionDao.eliminarPorCodigo(codigo)
                } else {
                    invitacionDao.marcarEliminadaLocalmente(codigo, estadoInicial.name, ahora)
                    syncOperationDao.upsert(
                        SyncOperationEntity(
                            id = UUID.randomUUID().toString().replace("-", "").take(20),
                            entityType = SyncEntityType.INVITACION.name,
                            entityId = codigo,
                            parentId = null,
                            operationType = SyncOpType.DELETE.name,
                            payloadJson = SyncJson.encode(DeleteEntityPayload(codigo)),
                            ownerLocalUid = adminUid,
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
            logSupabaseError(e, OperationType.DELETE, "${Constantes.TABLA_INVITACIONES}/$codigo", supabase.currentUserId)
            Result.failure(e)
        }
    }

    private suspend fun obtenerAdminUid(): String? {
        val uid = sesionLocalDao.obtenerUid() ?: supabase.currentUserId ?: return null
        val usuario = usuarioDao.obtenerPorUidORemoteUid(uid)?.toDomain() ?: return null
        return if (usuario.activo && usuario.rol == RolUsuario.ADMIN) uid else null
    }

    private fun generarCodigoAleatorio(): String {
        val alfabeto = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val sb = StringBuilder("DEPT-")
        repeat(6) {
            sb.append(alfabeto[random.nextInt(alfabeto.length)])
        }
        return sb.toString()
    }
}
