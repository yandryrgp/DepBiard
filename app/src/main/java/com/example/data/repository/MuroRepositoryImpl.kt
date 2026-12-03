package com.example.data.repository

import com.example.core.Constantes
import com.example.core.DeptBoardException
import com.example.core.NetworkMonitor
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.local.ComentarioDao
import com.example.data.local.ComentarioEntity
import com.example.data.local.PublicacionDao
import com.example.data.local.PublicacionEntity
import com.example.data.local.SesionLocalDao
import com.example.data.local.UsuarioDao
import com.example.data.local.toEntity
import com.example.data.remote.ComentarioDto
import com.example.data.remote.PublicacionDto
import com.example.domain.model.CategoriaPublicacion
import com.example.domain.model.Comentario
import com.example.domain.model.Publicacion
import com.example.domain.model.RolUsuario
import com.example.domain.model.TipoPublicacion
import com.example.domain.repository.MuroRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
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
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MuroRepositoryImpl @Inject constructor(
    private val auth: FirebaseAuth,
    private val db: FirebaseFirestore,
    private val sesionLocalDao: SesionLocalDao,
    private val usuarioDao: UsuarioDao,
    private val publicacionDao: PublicacionDao,
    private val comentarioDao: ComentarioDao,
    private val networkMonitor: NetworkMonitor
) : MuroRepository {

    override fun observarPublicaciones(categoria: CategoriaPublicacion?): Flow<List<Publicacion>> = channelFlow {
        val syncJob = if (auth.currentUser != null) {
            launch {
                val baseCollection = db.collection(Constantes.COLECCION_PUBLICACIONES)
                val query: Query = if (categoria != null) {
                    baseCollection
                        .whereEqualTo("categoria", categoria.name)
                        .orderBy("fecha", Query.Direction.DESCENDING)
                } else {
                    baseCollection
                        .orderBy("destacada", Query.Direction.DESCENDING)
                        .orderBy("fecha", Query.Direction.DESCENDING)
                }
                query.snapshots()
                    .catch { error ->
                        if (error is CancellationException && error.cause == null) throw error
                        handleFirestoreError(error, OperationType.LIST, Constantes.COLECCION_PUBLICACIONES, auth)
                    }
                    .collect { snapshot ->
                        val entidades = snapshot.toObjects(
                            PublicacionDto::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ).map { it.toDomain().toEntity() }
                        if (entidades.isNotEmpty()) {
                            publicacionDao.upsertAll(entidades)
                        }
                    }
            }
        } else {
            null
        }

        val localFlow = if (categoria != null) {
            publicacionDao.observarPorCategoria(categoria.name)
        } else {
            publicacionDao.observarTodas()
        }

        localFlow.map { lista -> lista.map { it.toDomain() } }
            .collect { send(it) }

        syncJob?.cancel()
    }

    override fun observarPublicacion(publicacionId: String): Flow<Publicacion?> = channelFlow {
        val syncJob = if (auth.currentUser != null && publicacionId.isNotBlank()) {
            launch {
                val path = "${Constantes.COLECCION_PUBLICACIONES}/$publicacionId"
                db.collection(Constantes.COLECCION_PUBLICACIONES)
                    .document(publicacionId)
                    .snapshots()
                    .catch { error ->
                        if (error is CancellationException && error.cause == null) throw error
                        handleFirestoreError(error, OperationType.GET, path, auth)
                    }
                    .collect { snapshot ->
                        val remoto = snapshot.toObject(
                            PublicacionDto::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.toDomain()
                        if (remoto != null) {
                            publicacionDao.upsert(remoto.toEntity())
                        }
                    }
            }
        } else {
            null
        }

        publicacionDao.observarPorId(publicacionId)
            .map { it?.toDomain() }
            .collect { send(it) }

        syncJob?.cancel()
    }

    override fun observarComentarios(publicacionId: String): Flow<List<Comentario>> = channelFlow {
        val syncJob = if (auth.currentUser != null && publicacionId.isNotBlank()) {
            launch {
                db.collection(Constantes.COLECCION_COMENTARIOS)
                    .whereEqualTo("publicacionId", publicacionId)
                    .orderBy("fecha", Query.Direction.ASCENDING)
                    .snapshots()
                    .catch { error ->
                        if (error is CancellationException && error.cause == null) throw error
                        handleFirestoreError(error, OperationType.LIST, Constantes.COLECCION_COMENTARIOS, auth)
                    }
                    .collect { snapshot ->
                        val entidades = snapshot.toObjects(
                            ComentarioDto::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ).map { it.toDomain().toEntity() }
                        if (entidades.isNotEmpty()) {
                            comentarioDao.upsertAll(entidades)
                        }
                    }
            }
        } else {
            null
        }

        comentarioDao.observarPorPublicacion(publicacionId)
            .map { lista -> lista.map { it.toDomain() } }
            .collect { send(it) }

        syncJob?.cancel()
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
                ?: auth.currentUser?.uid
                ?: return Result.failure(DeptBoardException.SinPermiso())

            val usuarioActual = usuarioDao.obtenerPorUid(uid)?.toDomain()
            if (usuarioActual == null || !usuarioActual.activo || !usuarioActual.rol.puedePublicarEnMuro) {
                return Result.failure(
                    DeptBoardException.SinPermiso("Solo administradores o editores activos pueden publicar en el muro.")
                )
            }

            val finalId = idDocumento.takeIf { it.isNotBlank() }
                ?: UUID.randomUUID().toString().replace("-", "").take(20)
            val urlLimpia = url?.takeIf { it.isNotBlank() }

            val entidad = PublicacionEntity(
                id = finalId,
                autorId = uid,
                titulo = titulo,
                texto = texto,
                tipo = tipo.name,
                url = urlLimpia,
                categoria = categoria.name,
                fechaMillis = System.currentTimeMillis(),
                destacada = false
            )
            publicacionDao.upsert(entidad)

            if (auth.currentUser?.uid == uid && networkMonitor.estaConectadoAhora()) {
                runCatching {
                    val payload = buildMap<String, Any> {
                        put("autorId", uid)
                        put("titulo", titulo)
                        put("texto", texto)
                        put("tipo", tipo.name)
                        urlLimpia?.let { put("url", it) }
                        put("categoria", categoria.name)
                        put("fecha", FieldValue.serverTimestamp())
                        put("destacada", false)
                    }
                    db.collection(Constantes.COLECCION_PUBLICACIONES)
                        .document(finalId)
                        .set(payload)
                        .await()
                }
            }

            Result.success(finalId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, Constantes.COLECCION_PUBLICACIONES, auth)
            Result.failure(e)
        }
    }

    override suspend fun eliminarPublicacion(publicacionId: String): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: auth.currentUser?.uid
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuario = usuarioDao.obtenerPorUid(uid)?.toDomain()
            val pub = publicacionDao.obtenerPorId(publicacionId)
            val puedeEliminar = usuario != null && usuario.activo &&
                (usuario.rol == RolUsuario.ADMIN || pub?.autorId == uid)
            if (!puedeEliminar) {
                return Result.failure(DeptBoardException.SinPermiso())
            }

            publicacionDao.eliminarPorId(publicacionId)
            comentarioDao.eliminarPorPublicacion(publicacionId)

            if (auth.currentUser?.uid == uid && networkMonitor.estaConectadoAhora()) {
                runCatching {
                    db.collection(Constantes.COLECCION_PUBLICACIONES)
                        .document(publicacionId)
                        .delete()
                        .await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                OperationType.DELETE,
                "${Constantes.COLECCION_PUBLICACIONES}/$publicacionId",
                auth
            )
            Result.failure(e)
        }
    }

    override suspend fun alternarDestacada(publicacionId: String, destacada: Boolean): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: auth.currentUser?.uid
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuario = usuarioDao.obtenerPorUid(uid)?.toDomain()
            if (usuario == null || !usuario.activo || usuario.rol != RolUsuario.ADMIN) {
                return Result.failure(DeptBoardException.SinPermiso())
            }

            publicacionDao.actualizarDestacada(publicacionId, destacada)

            if (auth.currentUser?.uid == uid && networkMonitor.estaConectadoAhora()) {
                runCatching {
                    db.collection(Constantes.COLECCION_PUBLICACIONES)
                        .document(publicacionId)
                        .update("destacada", destacada)
                        .await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                OperationType.UPDATE,
                "${Constantes.COLECCION_PUBLICACIONES}/$publicacionId",
                auth
            )
            Result.failure(e)
        }
    }

    override suspend fun agregarComentario(publicacionId: String, texto: String): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: auth.currentUser?.uid
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuario = usuarioDao.obtenerPorUid(uid)?.toDomain()
            if (usuario == null || !usuario.activo) {
                return Result.failure(DeptBoardException.SinPermiso())
            }

            val nuevoId = UUID.randomUUID().toString().replace("-", "").take(20)
            comentarioDao.upsert(
                ComentarioEntity(
                    id = nuevoId,
                    publicacionId = publicacionId,
                    autorId = uid,
                    texto = texto,
                    fechaMillis = System.currentTimeMillis()
                )
            )

            if (auth.currentUser?.uid == uid && networkMonitor.estaConectadoAhora()) {
                runCatching {
                    val payload = mapOf(
                        "publicacionId" to publicacionId,
                        "autorId" to uid,
                        "texto" to texto,
                        "fecha" to FieldValue.serverTimestamp()
                    )
                    db.collection(Constantes.COLECCION_COMENTARIOS)
                        .document(nuevoId)
                        .set(payload)
                        .await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, Constantes.COLECCION_COMENTARIOS, auth)
            Result.failure(e)
        }
    }

    override suspend fun eliminarComentario(comentarioId: String): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: auth.currentUser?.uid
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuario = usuarioDao.obtenerPorUid(uid)?.toDomain()
            val comentario = comentarioDao.obtenerPorId(comentarioId)
            val puedeEliminar = usuario != null && usuario.activo &&
                (usuario.rol == RolUsuario.ADMIN || comentario?.autorId == uid)
            if (!puedeEliminar) {
                return Result.failure(DeptBoardException.SinPermiso())
            }

            comentarioDao.eliminarPorId(comentarioId)

            if (auth.currentUser?.uid == uid && networkMonitor.estaConectadoAhora()) {
                runCatching {
                    db.collection(Constantes.COLECCION_COMENTARIOS)
                        .document(comentarioId)
                        .delete()
                        .await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                OperationType.DELETE,
                "${Constantes.COLECCION_COMENTARIOS}/$comentarioId",
                auth
            )
            Result.failure(e)
        }
    }
}
