package com.example.data.repository

import com.example.core.Constantes
import com.example.core.DeptBoardException
import com.example.core.NetworkMonitor
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.local.DeptBoardDatabaseSeeder
import com.example.data.local.InvitacionDao
import com.example.data.local.InvitacionEntity
import com.example.data.local.PerfilPublicoDao
import com.example.data.local.SesionLocalDao
import com.example.data.local.UsuarioDao
import com.example.data.local.toEntity
import com.example.data.remote.InvitacionDto
import com.example.data.remote.UsuarioDto
import com.example.domain.model.Invitacion
import com.example.domain.model.RolUsuario
import com.example.domain.model.Usuario
import com.example.domain.repository.AdminRepository
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AdminRepositoryImpl @Inject constructor(
    private val auth: FirebaseAuth,
    private val db: FirebaseFirestore,
    private val seeder: DeptBoardDatabaseSeeder,
    private val sesionLocalDao: SesionLocalDao,
    private val usuarioDao: UsuarioDao,
    private val perfilPublicoDao: PerfilPublicoDao,
    private val invitacionDao: InvitacionDao,
    private val networkMonitor: NetworkMonitor
) : AdminRepository {

    private val random = SecureRandom()

    override fun observarTodosLosUsuarios(): Flow<List<Usuario>> = channelFlow {
        seeder.asegurarDatosIniciales()

        val syncJob = if (auth.currentUser != null) {
            launch {
                db.collection(Constantes.COLECCION_USUARIOS)
                    .orderBy("username", Query.Direction.ASCENDING)
                    .snapshots()
                    .catch { error ->
                        if (error is CancellationException && error.cause == null) throw error
                        handleFirestoreError(error, OperationType.LIST, Constantes.COLECCION_USUARIOS, auth)
                    }
                    .collect { snapshot ->
                        val remotos = snapshot.toObjects(
                            UsuarioDto::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ).map { it.toDomain() }
                        if (remotos.isNotEmpty()) {
                            val entidades = remotos.map { remoto ->
                                val existente = usuarioDao.obtenerPorUid(remoto.uid)
                                remoto.toEntity(
                                    passwordSalt = existente?.passwordSalt,
                                    passwordHash = existente?.passwordHash,
                                    esCuentaFirebase = true
                                )
                            }
                            usuarioDao.upsertAll(entidades)
                            perfilPublicoDao.upsertAll(entidades.map { it.toPerfilPublicoEntity() })
                        }
                    }
            }
        } else null

        usuarioDao.observarTodos()
            .map { lista -> lista.map { it.toDomain() } }
            .collect { send(it) }

        syncJob?.cancel()
    }

    override fun observarInvitaciones(): Flow<List<Invitacion>> = channelFlow {
        val syncJob = if (auth.currentUser != null) {
            launch {
                db.collection(Constantes.COLECCION_INVITACIONES)
                    .orderBy("codigo", Query.Direction.ASCENDING)
                    .snapshots()
                    .catch { error ->
                        if (error is CancellationException && error.cause == null) throw error
                        handleFirestoreError(error, OperationType.LIST, Constantes.COLECCION_INVITACIONES, auth)
                    }
                    .collect { snapshot ->
                        val entidades = snapshot.toObjects(
                            InvitacionDto::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ).map { it.toDomain().toEntity() }
                        if (entidades.isNotEmpty()) {
                            invitacionDao.upsertAll(entidades)
                        }
                    }
            }
        } else null

        invitacionDao.observarTodas()
            .map { lista -> lista.map { it.toDomain() } }
            .collect { send(it) }

        syncJob?.cancel()
    }

    override suspend fun cambiarRolUsuario(uid: String, nuevoRol: RolUsuario): Result<Unit> {
        return try {
            val adminUid = obtenerAdminUid()
                ?: return Result.failure(DeptBoardException.SinPermiso())

            usuarioDao.actualizarRol(uid, nuevoRol.name)
            perfilPublicoDao.actualizarRol(uid, nuevoRol.name)

            if (auth.currentUser?.uid == adminUid && networkMonitor.estaConectadoAhora()) {
                runCatching {
                    val usuarioRef = db.collection(Constantes.COLECCION_USUARIOS).document(uid)
                    val perfilRef = db.collection(Constantes.COLECCION_PERFILES_PUBLICOS).document(uid)
                    db.runBatch { batch ->
                        batch.update(usuarioRef, "rol", nuevoRol.name)
                        batch.update(perfilRef, "rol", nuevoRol.name)
                    }.await()
                }
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "${Constantes.COLECCION_USUARIOS}/$uid", auth)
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

            usuarioDao.actualizarActivo(uid, activo)

            if (auth.currentUser?.uid == adminUid && networkMonitor.estaConectadoAhora()) {
                runCatching {
                    db.collection(Constantes.COLECCION_USUARIOS)
                        .document(uid)
                        .update("activo", activo)
                        .await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "${Constantes.COLECCION_USUARIOS}/$uid", auth)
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

            invitacionDao.upsert(
                InvitacionEntity(
                    codigo = codigo,
                    creadaPor = adminUid,
                    usada = false,
                    rolAsignado = rolAsignado.name
                )
            )

            if (auth.currentUser?.uid == adminUid && networkMonitor.estaConectadoAhora()) {
                runCatching {
                    val payload = mapOf(
                        "creadaPor" to adminUid,
                        "usada" to false,
                        "rolAsignado" to rolAsignado.name
                    )
                    db.collection(Constantes.COLECCION_INVITACIONES)
                        .document(codigo)
                        .set(payload)
                        .await()
                }
            }

            Result.success(
                Invitacion(
                    codigo = codigo,
                    creadaPor = adminUid,
                    usada = false,
                    rolAsignado = rolAsignado
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, Constantes.COLECCION_INVITACIONES, auth)
            Result.failure(e)
        }
    }

    override suspend fun revocarInvitacion(codigo: String): Result<Unit> {
        return try {
            val adminUid = obtenerAdminUid()
                ?: return Result.failure(DeptBoardException.SinPermiso())

            invitacionDao.eliminarPorCodigo(codigo)

            if (auth.currentUser?.uid == adminUid && networkMonitor.estaConectadoAhora()) {
                runCatching {
                    db.collection(Constantes.COLECCION_INVITACIONES)
                        .document(codigo)
                        .delete()
                        .await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "${Constantes.COLECCION_INVITACIONES}/$codigo", auth)
            Result.failure(e)
        }
    }

    private suspend fun obtenerAdminUid(): String? {
        val uid = sesionLocalDao.obtenerUid() ?: auth.currentUser?.uid ?: return null
        val usuario = usuarioDao.obtenerPorUid(uid)?.toDomain() ?: return null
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
