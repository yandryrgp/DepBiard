package com.example.data.repository

import com.example.core.Constantes
import com.example.core.DeptBoardException
import com.example.core.NetworkMonitor
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.local.ChatDao
import com.example.data.local.ChatEntity
import com.example.data.local.DeptBoardDatabaseSeeder
import com.example.data.local.MensajeChatDao
import com.example.data.local.MensajeChatEntity
import com.example.data.local.SesionLocalDao
import com.example.data.local.UsuarioDao
import com.example.data.local.toEntity
import com.example.data.remote.ChatDto
import com.example.data.remote.MensajeChatDto
import com.example.domain.model.Chat
import com.example.domain.model.MensajeChat
import com.example.domain.model.RolUsuario
import com.example.domain.model.TipoChat
import com.example.domain.model.TipoMensaje
import com.example.domain.repository.ChatRepository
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
class ChatRepositoryImpl @Inject constructor(
    private val auth: FirebaseAuth,
    private val db: FirebaseFirestore,
    private val seeder: DeptBoardDatabaseSeeder,
    private val sesionLocalDao: SesionLocalDao,
    private val usuarioDao: UsuarioDao,
    private val chatDao: ChatDao,
    private val mensajeChatDao: MensajeChatDao,
    private val networkMonitor: NetworkMonitor
) : ChatRepository {

    override fun observarChats(uid: String): Flow<List<Chat>> = channelFlow {
        seeder.asegurarDatosIniciales()

        val syncGeneralJob = if (auth.currentUser != null) {
            launch {
                db.collection(Constantes.COLECCION_CHATS)
                    .whereEqualTo("tipo", TipoChat.GENERAL.name)
                    .snapshots()
                    .catch { error ->
                        if (error is CancellationException && error.cause == null) throw error
                        handleFirestoreError(error, OperationType.LIST, Constantes.COLECCION_CHATS, auth)
                    }
                    .collect { snap ->
                        val chats = snap.toObjects(ChatDto::class.java).map { it.toDomain().toEntity() }
                        if (chats.isNotEmpty()) chatDao.upsertAll(chats)
                    }
            }
        } else null

        val syncEquipoJob = if (auth.currentUser != null) {
            launch {
                db.collection(Constantes.COLECCION_CHATS)
                    .whereArrayContains("miembros", uid)
                    .snapshots()
                    .catch { error ->
                        if (error is CancellationException && error.cause == null) throw error
                        handleFirestoreError(error, OperationType.LIST, Constantes.COLECCION_CHATS, auth)
                    }
                    .collect { snap ->
                        val chats = snap.toObjects(ChatDto::class.java).map { it.toDomain().toEntity() }
                        if (chats.isNotEmpty()) chatDao.upsertAll(chats)
                    }
            }
        } else null

        val usuario = usuarioDao.obtenerPorUid(uid)?.toDomain()
        val esAdmin = usuario?.rol == RolUsuario.ADMIN

        chatDao.observarTodos()
            .map { entidades ->
                entidades.map { it.toDomain() }
                    .filter { chat ->
                        chat.tipo == TipoChat.GENERAL || esAdmin || uid in chat.miembros
                    }
                    .sortedWith(
                        compareBy<Chat> { it.tipo != TipoChat.GENERAL }
                            .thenBy { it.nombre.lowercase() }
                    )
            }
            .collect { send(it) }

        syncGeneralJob?.cancel()
        syncEquipoJob?.cancel()
    }

    override fun observarMensajes(chatId: String): Flow<List<MensajeChat>> = channelFlow {
        val syncJob = if (auth.currentUser != null && chatId.isNotBlank()) {
            launch {
                db.collection(Constantes.COLECCION_CHATS)
                    .document(chatId)
                    .collection(Constantes.SUBCOLECCION_MENSAJES)
                    .orderBy("fecha", Query.Direction.ASCENDING)
                    .snapshots()
                    .catch { error ->
                        if (error is CancellationException && error.cause == null) throw error
                        handleFirestoreError(
                            error,
                            OperationType.LIST,
                            "${Constantes.COLECCION_CHATS}/$chatId/${Constantes.SUBCOLECCION_MENSAJES}",
                            auth
                        )
                    }
                    .collect { snapshot ->
                        val entidades = snapshot.toObjects(
                            MensajeChatDto::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ).map { it.toDomain().toEntity(chatId) }
                        if (entidades.isNotEmpty()) {
                            mensajeChatDao.upsertAll(entidades)
                        }
                    }
            }
        } else null

        mensajeChatDao.observarPorChat(chatId)
            .map { lista -> lista.map { it.toDomain() } }
            .collect { send(it) }

        syncJob?.cancel()
    }

    override suspend fun asegurarChatGeneral() {
        seeder.asegurarDatosIniciales()
        val uid = sesionLocalDao.obtenerUid() ?: auth.currentUser?.uid ?: return
        if (chatDao.obtenerPorId(Constantes.CHAT_GENERAL_ID) == null) {
            chatDao.upsert(
                ChatEntity(
                    id = Constantes.CHAT_GENERAL_ID,
                    nombre = Constantes.CHAT_GENERAL_NOMBRE,
                    tipo = TipoChat.GENERAL.name,
                    miembros = listOf(uid)
                )
            )
        }

        if (auth.currentUser != null && networkMonitor.estaConectadoAhora()) {
            runCatching {
                val generalRef = db.collection(Constantes.COLECCION_CHATS)
                    .document(Constantes.CHAT_GENERAL_ID)
                val snapshot = generalRef.get().await()
                if (!snapshot.exists()) {
                    generalRef.set(
                        mapOf(
                            "nombre" to Constantes.CHAT_GENERAL_NOMBRE,
                            "tipo" to TipoChat.GENERAL.name,
                            "miembros" to listOf(uid)
                        )
                    ).await()
                }
            }
        }
    }

    override suspend fun crearChatEquipo(nombre: String, miembrosUids: List<String>): Result<String> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: auth.currentUser?.uid
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val miembrosFinales = (miembrosUids + uid).distinct().take(100)
            val nuevoId = UUID.randomUUID().toString().replace("-", "").take(20)

            chatDao.upsert(
                ChatEntity(
                    id = nuevoId,
                    nombre = nombre.trim(),
                    tipo = TipoChat.EQUIPO.name,
                    miembros = miembrosFinales
                )
            )

            if (auth.currentUser?.uid == uid && networkMonitor.estaConectadoAhora()) {
                runCatching {
                    db.collection(Constantes.COLECCION_CHATS)
                        .document(nuevoId)
                        .set(
                            mapOf(
                                "nombre" to nombre.trim(),
                                "tipo" to TipoChat.EQUIPO.name,
                                "miembros" to miembrosFinales
                            )
                        )
                        .await()
                }
            }
            Result.success(nuevoId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, Constantes.COLECCION_CHATS, auth)
            Result.failure(e)
        }
    }

    override suspend fun enviarMensajeTexto(chatId: String, texto: String): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: auth.currentUser?.uid
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val nuevoId = UUID.randomUUID().toString().replace("-", "").take(20)

            mensajeChatDao.upsert(
                MensajeChatEntity(
                    id = nuevoId,
                    chatId = chatId,
                    autorId = uid,
                    texto = texto,
                    tipo = TipoMensaje.TEXTO.name,
                    url = null,
                    fechaMillis = System.currentTimeMillis()
                )
            )

            if (auth.currentUser?.uid == uid && networkMonitor.estaConectadoAhora()) {
                runCatching {
                    val payload = mapOf(
                        "autorId" to uid,
                        "texto" to texto,
                        "tipo" to TipoMensaje.TEXTO.name,
                        "fecha" to FieldValue.serverTimestamp()
                    )
                    db.collection(Constantes.COLECCION_CHATS)
                        .document(chatId)
                        .collection(Constantes.SUBCOLECCION_MENSAJES)
                        .document(nuevoId)
                        .set(payload)
                        .await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                OperationType.CREATE,
                "${Constantes.COLECCION_CHATS}/$chatId/${Constantes.SUBCOLECCION_MENSAJES}",
                auth
            )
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
                ?: auth.currentUser?.uid
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val pieLimpio = pieFoto.trim()

            mensajeChatDao.upsert(
                MensajeChatEntity(
                    id = mensajeId,
                    chatId = chatId,
                    autorId = uid,
                    texto = pieLimpio,
                    tipo = TipoMensaje.IMAGEN.name,
                    url = urlImagen,
                    fechaMillis = System.currentTimeMillis()
                )
            )

            if (auth.currentUser?.uid == uid && networkMonitor.estaConectadoAhora()) {
                runCatching {
                    val payload = mapOf(
                        "autorId" to uid,
                        "texto" to pieLimpio,
                        "tipo" to TipoMensaje.IMAGEN.name,
                        "url" to urlImagen,
                        "fecha" to FieldValue.serverTimestamp()
                    )
                    db.collection(Constantes.COLECCION_CHATS)
                        .document(chatId)
                        .collection(Constantes.SUBCOLECCION_MENSAJES)
                        .document(mensajeId)
                        .set(payload)
                        .await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                OperationType.CREATE,
                "${Constantes.COLECCION_CHATS}/$chatId/${Constantes.SUBCOLECCION_MENSAJES}/$mensajeId",
                auth
            )
            Result.failure(e)
        }
    }

    override suspend fun eliminarMensaje(chatId: String, mensajeId: String): Result<Unit> {
        return try {
            val uid = sesionLocalDao.obtenerUid()
                ?: auth.currentUser?.uid
                ?: return Result.failure(DeptBoardException.SinPermiso())
            val usuario = usuarioDao.obtenerPorUid(uid)?.toDomain()
            val mensaje = mensajeChatDao.obtenerPorId(mensajeId)
            val puedeEliminar = usuario != null && usuario.activo &&
                (usuario.rol == RolUsuario.ADMIN || mensaje?.autorId == uid)
            if (!puedeEliminar) {
                return Result.failure(DeptBoardException.SinPermiso())
            }

            mensajeChatDao.eliminarPorId(mensajeId)

            if (auth.currentUser?.uid == uid && networkMonitor.estaConectadoAhora()) {
                runCatching {
                    db.collection(Constantes.COLECCION_CHATS)
                        .document(chatId)
                        .collection(Constantes.SUBCOLECCION_MENSAJES)
                        .document(mensajeId)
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
                "${Constantes.COLECCION_CHATS}/$chatId/${Constantes.SUBCOLECCION_MENSAJES}/$mensajeId",
                auth
            )
            Result.failure(e)
        }
    }
}
