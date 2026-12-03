package com.example.data.repository

import com.example.core.Constantes
import com.example.core.DeptBoardException
import com.example.core.NetworkMonitor
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.local.DeptBoardDatabaseSeeder
import com.example.data.local.PerfilPublicoDao
import com.example.data.local.SesionLocalDao
import com.example.data.local.UsuarioDao
import com.example.data.local.toEntity
import com.example.data.remote.PerfilPublicoDto
import com.example.data.remote.UsuarioDto
import com.example.domain.model.PerfilPublico
import com.example.domain.model.Usuario
import com.example.domain.repository.UsuarioRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UsuarioRepositoryImpl @Inject constructor(
    private val auth: FirebaseAuth,
    private val db: FirebaseFirestore,
    private val messaging: FirebaseMessaging,
    private val seeder: DeptBoardDatabaseSeeder,
    private val sesionLocalDao: SesionLocalDao,
    private val usuarioDao: UsuarioDao,
    private val perfilPublicoDao: PerfilPublicoDao,
    private val networkMonitor: NetworkMonitor
) : UsuarioRepository {

    override fun observarUsuarioActual(uid: String): Flow<Usuario?> = channelFlow {
        seeder.asegurarDatosIniciales()

        val syncJob = if (auth.currentUser?.uid == uid) {
            launch {
                val docRef = db.collection(Constantes.COLECCION_USUARIOS).document(uid)
                docRef.snapshots()
                    .catch { error ->
                        if (error is CancellationException && error.cause == null) throw error
                        handleFirestoreError(error, OperationType.GET, docRef.path, auth)
                    }
                    .collect { snapshot ->
                        val remoto = snapshot.toObject(
                            UsuarioDto::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.toDomain()
                        if (remoto != null) {
                            val existente = usuarioDao.obtenerPorUid(uid)
                            val entity = remoto.toEntity(
                                passwordSalt = existente?.passwordSalt,
                                passwordHash = existente?.passwordHash,
                                esCuentaFirebase = true
                            )
                            usuarioDao.upsert(entity)
                            perfilPublicoDao.upsert(entity.toPerfilPublicoEntity())
                        }
                    }
            }
        } else {
            null
        }

        usuarioDao.observarPorUid(uid)
            .map { it?.toDomain() }
            .collect { send(it) }

        syncJob?.cancel()
    }

    override fun observarPerfilesPublicos(): Flow<Map<String, PerfilPublico>> = channelFlow {
        seeder.asegurarDatosIniciales()

        val syncJob = if (auth.currentUser != null) {
            launch {
                val colRef = db.collection(Constantes.COLECCION_PERFILES_PUBLICOS)
                colRef.snapshots()
                    .catch { error ->
                        if (error is CancellationException && error.cause == null) throw error
                        handleFirestoreError(error, OperationType.LIST, colRef.path, auth)
                    }
                    .collect { snapshot ->
                        val entidades = snapshot.toObjects(PerfilPublicoDto::class.java)
                            .map { it.toDomain().toEntity() }
                        if (entidades.isNotEmpty()) {
                            perfilPublicoDao.upsertAll(entidades)
                        }
                    }
            }
        } else {
            null
        }

        perfilPublicoDao.observarTodos()
            .map { lista -> lista.map { it.toDomain() }.associateBy { it.uid } }
            .collect { send(it) }

        syncJob?.cancel()
    }

    override suspend fun actualizarPerfil(nombreVisible: String?, fotoUrl: String?): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: auth.currentUser?.uid
                ?: return Result.failure(DeptBoardException.SinPermiso())

            val nombreLimpio = nombreVisible?.trim().orEmpty()
            val fotoLimpia = fotoUrl?.trim()?.takeIf { it.isNotEmpty() }

            usuarioDao.actualizarPerfil(uid, nombreLimpio, fotoLimpia)
            perfilPublicoDao.actualizarPerfil(uid, nombreLimpio, fotoLimpia)

            if (auth.currentUser?.uid == uid && networkMonitor.estaConectadoAhora()) {
                runCatching {
                    val usuarioRef = db.collection(Constantes.COLECCION_USUARIOS).document(uid)
                    val perfilRef = db.collection(Constantes.COLECCION_PERFILES_PUBLICOS).document(uid)

                    val updatesUsuario = mutableMapOf<String, Any>("nombreVisible" to nombreLimpio)
                    val updatesPerfil = mutableMapOf<String, Any>("nombreVisible" to nombreLimpio)
                    if (fotoLimpia != null) {
                        updatesUsuario["fotoUrl"] = fotoLimpia
                        updatesPerfil["fotoUrl"] = fotoLimpia
                    }

                    db.runBatch { batch ->
                        batch.update(usuarioRef, updatesUsuario)
                        batch.update(perfilRef, updatesPerfil)
                    }.await()
                }
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, Constantes.COLECCION_USUARIOS, auth)
            Result.failure(e)
        }
    }

    override suspend fun sincronizarTokenFcm(uid: String?) {
        val targetUid = uid ?: sesionLocalDao.obtenerUid() ?: auth.currentUser?.uid ?: return
        if (!networkMonitor.estaConectadoAhora()) return
        runCatching {
            messaging.subscribeToTopic(Constantes.TOPICO_PUBLICACIONES_OFICIALES).await()
            messaging.subscribeToTopic(Constantes.TOPICO_CHAT_GENERAL).await()
            val token = messaging.token.await()
            if (token.isNotBlank()) {
                usuarioDao.actualizarFcmToken(targetUid, token)
                if (auth.currentUser?.uid == targetUid) {
                    db.collection(Constantes.COLECCION_USUARIOS)
                        .document(targetUid)
                        .update("fcmToken", token)
                        .await()
                }
            }
        }
    }

    override suspend fun guardarTokenFcm(token: String) {
        val uid = sesionLocalDao.obtenerUid() ?: auth.currentUser?.uid ?: return
        if (token.isBlank()) return
        runCatching { usuarioDao.actualizarFcmToken(uid, token) }
        if (auth.currentUser?.uid == uid && networkMonitor.estaConectadoAhora()) {
            runCatching {
                db.collection(Constantes.COLECCION_USUARIOS)
                    .document(uid)
                    .update(mapOf("fcmToken" to token))
                    .await()
            }.onFailure {
                handleFirestoreError(it, OperationType.UPDATE, "${Constantes.COLECCION_USUARIOS}/$uid", auth)
            }
        }
    }
}
