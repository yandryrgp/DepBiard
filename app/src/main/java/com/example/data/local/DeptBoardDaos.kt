package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SesionLocalDao {
    @Query("SELECT uid FROM sesion_local WHERE id = 1")
    fun observarUid(): Flow<String?>

    @Query("SELECT uid FROM sesion_local WHERE id = 1")
    suspend fun obtenerUid(): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun guardarSesion(sesion: SesionLocalEntity)

    @Query("DELETE FROM sesion_local")
    suspend fun limpiarSesion()
}

@Dao
interface UsuarioDao {
    @Query("SELECT * FROM usuarios WHERE uid = :uid LIMIT 1")
    fun observarPorUid(uid: String): Flow<UsuarioEntity?>

    @Query("SELECT * FROM usuarios ORDER BY username ASC")
    fun observarTodos(): Flow<List<UsuarioEntity>>

    @Query("SELECT * FROM usuarios")
    suspend fun obtenerTodosOnce(): List<UsuarioEntity>

    @Query("SELECT * FROM usuarios WHERE uid = :uid LIMIT 1")
    suspend fun obtenerPorUid(uid: String): UsuarioEntity?

    @Query("SELECT * FROM usuarios WHERE firebaseUid = :remoteUid LIMIT 1")
    suspend fun obtenerPorRemoteUid(remoteUid: String): UsuarioEntity?

    @Query("SELECT * FROM usuarios WHERE uid = :idOrRemoteUid OR firebaseUid = :idOrRemoteUid LIMIT 1")
    suspend fun obtenerPorUidORemoteUid(idOrRemoteUid: String): UsuarioEntity?

    @Query("SELECT * FROM usuarios WHERE uid = :idOrRemoteUid OR firebaseUid = :idOrRemoteUid LIMIT 1")
    fun observarPorUidORemoteUid(idOrRemoteUid: String): Flow<UsuarioEntity?>

    @Query("SELECT * FROM usuarios WHERE username = :username LIMIT 1")
    suspend fun obtenerPorUsername(username: String): UsuarioEntity?

    @Query("SELECT COUNT(*) FROM usuarios")
    suspend fun contarUsuarios(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(usuario: UsuarioEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(usuarios: List<UsuarioEntity>)

    @Query(
        "UPDATE usuarios SET nombreVisible = :nombreVisible, fotoUrl = COALESCE(:fotoUrl, fotoUrl), " +
            "syncStatus = :syncStatus, updatedAtMillis = :updatedAt WHERE uid = :uid"
    )
    suspend fun actualizarPerfil(
        uid: String,
        nombreVisible: String,
        fotoUrl: String?,
        syncStatus: String,
        updatedAt: Long
    )

    @Query("UPDATE usuarios SET fotoUrl = :fotoUrl, updatedAtMillis = :updatedAt WHERE uid = :uid")
    suspend fun actualizarFotoUrl(uid: String, fotoUrl: String, updatedAt: Long)

    @Query("UPDATE usuarios SET rol = :rol, syncStatus = :syncStatus, updatedAtMillis = :updatedAt WHERE uid = :uid")
    suspend fun actualizarRol(uid: String, rol: String, syncStatus: String, updatedAt: Long)

    @Query("UPDATE usuarios SET activo = :activo, syncStatus = :syncStatus, updatedAtMillis = :updatedAt WHERE uid = :uid")
    suspend fun actualizarActivo(uid: String, activo: Boolean, syncStatus: String, updatedAt: Long)

    @Query("UPDATE usuarios SET fcmToken = :token WHERE uid = :uid")
    suspend fun actualizarPushToken(uid: String, token: String)

    @Query("UPDATE usuarios SET passwordSalt = :salt, passwordHash = :hash WHERE uid = :uid")
    suspend fun actualizarPassword(uid: String, salt: String, hash: String)

    @Query("UPDATE usuarios SET syncStatus = :syncStatus WHERE uid = :uid")
    suspend fun actualizarSyncStatus(uid: String, syncStatus: String)
}

@Dao
interface PerfilPublicoDao {
    @Query("SELECT * FROM perfiles_publicos")
    fun observarTodos(): Flow<List<PerfilPublicoEntity>>

    @Query("SELECT * FROM perfiles_publicos WHERE uid = :uid LIMIT 1")
    suspend fun obtenerPorUid(uid: String): PerfilPublicoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(perfil: PerfilPublicoEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(perfiles: List<PerfilPublicoEntity>)

    @Query(
        "UPDATE perfiles_publicos SET nombreVisible = :nombreVisible, fotoUrl = COALESCE(:fotoUrl, fotoUrl), " +
            "syncStatus = :syncStatus, updatedAtMillis = :updatedAt WHERE uid = :uid"
    )
    suspend fun actualizarPerfil(
        uid: String,
        nombreVisible: String,
        fotoUrl: String?,
        syncStatus: String,
        updatedAt: Long
    )

    @Query("UPDATE perfiles_publicos SET fotoUrl = :fotoUrl, updatedAtMillis = :updatedAt WHERE uid = :uid")
    suspend fun actualizarFotoUrl(uid: String, fotoUrl: String, updatedAt: Long)

    @Query("UPDATE perfiles_publicos SET rol = :rol, syncStatus = :syncStatus, updatedAtMillis = :updatedAt WHERE uid = :uid")
    suspend fun actualizarRol(uid: String, rol: String, syncStatus: String, updatedAt: Long)

    @Query("UPDATE perfiles_publicos SET syncStatus = :syncStatus WHERE uid = :uid")
    suspend fun actualizarSyncStatus(uid: String, syncStatus: String)
}

@Dao
interface PublicacionDao {
    @Query("SELECT * FROM publicaciones WHERE eliminadoLocalmente = 0 ORDER BY destacada DESC, fechaMillis DESC")
    fun observarTodas(): Flow<List<PublicacionEntity>>

    @Query("SELECT * FROM publicaciones WHERE eliminadoLocalmente = 0 AND categoria = :categoria ORDER BY destacada DESC, fechaMillis DESC")
    fun observarPorCategoria(categoria: String): Flow<List<PublicacionEntity>>

    @Query("SELECT * FROM publicaciones WHERE id = :id AND eliminadoLocalmente = 0 LIMIT 1")
    fun observarPorId(id: String): Flow<PublicacionEntity?>

    @Query("SELECT * FROM publicaciones WHERE id = :id LIMIT 1")
    suspend fun obtenerPorId(id: String): PublicacionEntity?

    @Query("SELECT * FROM publicaciones")
    suspend fun obtenerTodasOnce(): List<PublicacionEntity>

    @Query("SELECT * FROM publicaciones WHERE categoria = :categoria")
    suspend fun obtenerPorCategoriaOnce(categoria: String): List<PublicacionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(publicacion: PublicacionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(publicaciones: List<PublicacionEntity>)

    @Query("UPDATE publicaciones SET destacada = :destacada, syncStatus = :syncStatus, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun actualizarDestacada(id: String, destacada: Boolean, syncStatus: String, updatedAt: Long)

    @Query("UPDATE publicaciones SET url = :url, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun actualizarUrl(id: String, url: String, updatedAt: Long)

    @Query("UPDATE publicaciones SET syncStatus = :syncStatus WHERE id = :id")
    suspend fun actualizarSyncStatus(id: String, syncStatus: String)

    @Query("UPDATE publicaciones SET eliminadoLocalmente = 1, syncStatus = :syncStatus, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun marcarEliminadaLocalmente(id: String, syncStatus: String, updatedAt: Long)

    @Query("DELETE FROM publicaciones WHERE id = :id")
    suspend fun eliminarPorId(id: String)
}

@Dao
interface ComentarioDao {
    @Query("SELECT * FROM comentarios WHERE publicacionId = :publicacionId AND eliminadoLocalmente = 0 ORDER BY fechaMillis ASC")
    fun observarPorPublicacion(publicacionId: String): Flow<List<ComentarioEntity>>

    @Query("SELECT * FROM comentarios WHERE publicacionId = :publicacionId")
    suspend fun obtenerPorPublicacionOnce(publicacionId: String): List<ComentarioEntity>

    @Query("SELECT * FROM comentarios WHERE id = :id LIMIT 1")
    suspend fun obtenerPorId(id: String): ComentarioEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(comentario: ComentarioEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(comentarios: List<ComentarioEntity>)

    @Query("UPDATE comentarios SET syncStatus = :syncStatus WHERE id = :id")
    suspend fun actualizarSyncStatus(id: String, syncStatus: String)

    @Query("UPDATE comentarios SET eliminadoLocalmente = 1, syncStatus = :syncStatus, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun marcarEliminadoLocalmente(id: String, syncStatus: String, updatedAt: Long)

    @Query("DELETE FROM comentarios WHERE publicacionId = :publicacionId")
    suspend fun eliminarPorPublicacion(publicacionId: String)

    @Query("DELETE FROM comentarios WHERE id = :id")
    suspend fun eliminarPorId(id: String)
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chats WHERE eliminadoLocalmente = 0")
    fun observarTodos(): Flow<List<ChatEntity>>

    @Query("SELECT * FROM chats WHERE comunidadId = :comunidadId AND eliminadoLocalmente = 0")
    fun observarPorComunidad(comunidadId: String): Flow<List<ChatEntity>>

    @Query("SELECT * FROM chats")
    suspend fun obtenerTodosOnce(): List<ChatEntity>

    @Query("SELECT * FROM chats WHERE id = :id LIMIT 1")
    suspend fun obtenerPorId(id: String): ChatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(chat: ChatEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(chats: List<ChatEntity>)

    @Query(
        "UPDATE chats SET ultimoMensajeTexto = :texto, ultimoMensajeMillis = :fechaMillis, " +
            "ultimoMensajeAutorId = :autorId, updatedAtMillis = :updatedAt WHERE id = :chatId"
    )
    suspend fun actualizarUltimoMensaje(
        chatId: String,
        texto: String?,
        fechaMillis: Long,
        autorId: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE chats SET syncStatus = :syncStatus WHERE id = :id")
    suspend fun actualizarSyncStatus(id: String, syncStatus: String)

    @Query("UPDATE chats SET eliminadoLocalmente = 1, syncStatus = :syncStatus, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun marcarEliminadoLocalmente(id: String, syncStatus: String, updatedAt: Long)

    @Query("DELETE FROM chats WHERE id = :id")
    suspend fun eliminarPorId(id: String)

    @Query("DELETE FROM mensajes_chat WHERE chatId = :chatId")
    suspend fun eliminarMensajesPorChat(chatId: String)
}

@Dao
interface HistoriaDao {
    @Query(
        "SELECT * FROM historias WHERE eliminadoLocalmente = 0 AND expiraMillis > :ahoraMillis " +
            "ORDER BY fechaMillis DESC"
    )
    fun observarVigentes(ahoraMillis: Long): Flow<List<HistoriaEntity>>

    @Query("SELECT * FROM historias")
    suspend fun obtenerTodasOnce(): List<HistoriaEntity>

    @Query("SELECT * FROM historias WHERE id = :id LIMIT 1")
    suspend fun obtenerPorId(id: String): HistoriaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(historia: HistoriaEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(historias: List<HistoriaEntity>)

    @Query("UPDATE historias SET imagenUrl = :imagenUrl, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun actualizarImagenUrl(id: String, imagenUrl: String, updatedAt: Long)

    @Query("UPDATE historias SET vistaPorUids = :vistaPorUids, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun actualizarVistas(id: String, vistaPorUids: List<String>, updatedAt: Long)

    @Query("UPDATE historias SET syncStatus = :syncStatus WHERE id = :id")
    suspend fun actualizarSyncStatus(id: String, syncStatus: String)

    @Query(
        "UPDATE historias SET eliminadoLocalmente = 1, syncStatus = :syncStatus, updatedAtMillis = :updatedAt " +
            "WHERE id = :id"
    )
    suspend fun marcarEliminadaLocalmente(id: String, syncStatus: String, updatedAt: Long)

    @Query("DELETE FROM historias WHERE id = :id")
    suspend fun eliminarPorId(id: String)
}

@Dao
interface ComunidadDao {
    @Query("SELECT * FROM comunidades WHERE eliminadoLocalmente = 0 ORDER BY fechaMillis ASC")
    fun observarTodas(): Flow<List<ComunidadEntity>>

    @Query("SELECT * FROM comunidades")
    suspend fun obtenerTodasOnce(): List<ComunidadEntity>

    @Query("SELECT * FROM comunidades WHERE id = :id LIMIT 1")
    suspend fun obtenerPorId(id: String): ComunidadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(comunidad: ComunidadEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(comunidades: List<ComunidadEntity>)

    @Query("UPDATE comunidades SET gruposIds = :gruposIds, syncStatus = :syncStatus, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun actualizarGrupos(id: String, gruposIds: List<String>, syncStatus: String, updatedAt: Long)

    @Query("UPDATE comunidades SET syncStatus = :syncStatus WHERE id = :id")
    suspend fun actualizarSyncStatus(id: String, syncStatus: String)

    @Query(
        "UPDATE comunidades SET eliminadoLocalmente = 1, syncStatus = :syncStatus, updatedAtMillis = :updatedAt " +
            "WHERE id = :id"
    )
    suspend fun marcarEliminadaLocalmente(id: String, syncStatus: String, updatedAt: Long)

    @Query("DELETE FROM comunidades WHERE id = :id")
    suspend fun eliminarPorId(id: String)
}

@Dao
interface MensajeChatDao {
    @Query("SELECT * FROM mensajes_chat WHERE chatId = :chatId AND eliminadoLocalmente = 0 ORDER BY fechaMillis ASC, id ASC")
    fun observarPorChat(chatId: String): Flow<List<MensajeChatEntity>>

    @Query("SELECT * FROM mensajes_chat WHERE chatId = :chatId")
    suspend fun obtenerPorChatOnce(chatId: String): List<MensajeChatEntity>

    @Query("SELECT * FROM mensajes_chat WHERE id = :id LIMIT 1")
    suspend fun obtenerPorId(id: String): MensajeChatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(mensaje: MensajeChatEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(mensajes: List<MensajeChatEntity>)

    @Query("UPDATE mensajes_chat SET url = :url, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun actualizarUrl(id: String, url: String, updatedAt: Long)

    @Query("UPDATE mensajes_chat SET syncStatus = :syncStatus WHERE id = :id")
    suspend fun actualizarSyncStatus(id: String, syncStatus: String)

    @Query("UPDATE mensajes_chat SET eliminadoLocalmente = 1, syncStatus = :syncStatus, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun marcarEliminadoLocalmente(id: String, syncStatus: String, updatedAt: Long)

    @Query("DELETE FROM mensajes_chat WHERE id = :id")
    suspend fun eliminarPorId(id: String)
}

@Dao
interface InvitacionDao {
    @Query("SELECT * FROM invitaciones WHERE eliminadoLocalmente = 0 ORDER BY codigo DESC")
    fun observarTodas(): Flow<List<InvitacionEntity>>

    @Query("SELECT * FROM invitaciones")
    suspend fun obtenerTodasOnce(): List<InvitacionEntity>

    @Query("SELECT * FROM invitaciones WHERE codigo = :codigo AND eliminadoLocalmente = 0 LIMIT 1")
    suspend fun obtenerPorCodigo(codigo: String): InvitacionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(invitacion: InvitacionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(invitaciones: List<InvitacionEntity>)

    @Query("UPDATE invitaciones SET usada = 1, updatedAtMillis = :updatedAt WHERE codigo = :codigo")
    suspend fun marcarUsada(codigo: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE invitaciones SET syncStatus = :syncStatus WHERE codigo = :codigo")
    suspend fun actualizarSyncStatus(codigo: String, syncStatus: String)

    @Query("UPDATE invitaciones SET eliminadoLocalmente = 1, syncStatus = :syncStatus, updatedAtMillis = :updatedAt WHERE codigo = :codigo")
    suspend fun marcarEliminadaLocalmente(codigo: String, syncStatus: String, updatedAt: Long)

    @Query("DELETE FROM invitaciones WHERE codigo = :codigo")
    suspend fun eliminarPorCodigo(codigo: String)
}

@Dao
interface SyncOperationDao {
    @Query("SELECT * FROM sync_operations ORDER BY createdAtMillis ASC")
    fun observarTodas(): Flow<List<SyncOperationEntity>>

    @Query("SELECT * FROM sync_operations ORDER BY createdAtMillis ASC")
    suspend fun obtenerTodasOnce(): List<SyncOperationEntity>

    @Query("SELECT * FROM sync_operations WHERE entityType = :entityType AND entityId = :entityId")
    suspend fun obtenerPorEntidad(entityType: String, entityId: String): List<SyncOperationEntity>

    @Query("SELECT COUNT(*) FROM sync_operations WHERE entityType = :entityType AND entityId = :entityId")
    suspend fun contarPorEntidad(entityType: String, entityId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(op: SyncOperationEntity)

    @Query("UPDATE sync_operations SET status = :status, lastError = :lastError, retryCount = :retryCount, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun actualizarEstado(id: String, status: String, lastError: String?, retryCount: Int, updatedAt: Long)

    @Query("UPDATE sync_operations SET payloadJson = :payloadJson, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun actualizarPayload(id: String, payloadJson: String, updatedAt: Long)

    @Query("UPDATE sync_operations SET status = :nuevoEstado, lastError = NULL, updatedAtMillis = :updatedAt WHERE status IN ('ERROR', 'ESPERANDO_AUTH')")
    suspend fun reencolarFallidas(nuevoEstado: String, updatedAt: Long)

    @Query("UPDATE sync_operations SET status = :nuevoEstado, lastError = NULL, updatedAtMillis = :updatedAt WHERE ownerLocalUid = :ownerLocalUid AND status = 'ESPERANDO_AUTH'")
    suspend fun reactivarEsperandoAuthPorOwner(ownerLocalUid: String, nuevoEstado: String, updatedAt: Long)

    @Query("DELETE FROM sync_operations WHERE id = :id")
    suspend fun eliminarPorId(id: String)

    @Query("DELETE FROM sync_operations WHERE entityType = :entityType AND entityId = :entityId")
    suspend fun eliminarPorEntidad(entityType: String, entityId: String)

    @Query("DELETE FROM sync_operations WHERE parentId = :parentId")
    suspend fun eliminarPorParentId(parentId: String)

    @Query("DELETE FROM sync_operations WHERE entityType = :entityType AND entityId = :entityId AND operationType = :operationType")
    suspend fun eliminarPorEntidadYTipo(entityType: String, entityId: String, operationType: String)
}

@Dao
interface PendingUploadDao {
    @Query("SELECT * FROM pending_uploads WHERE status != 'COMPLETADO' ORDER BY createdAtMillis ASC")
    fun observarActivas(): Flow<List<PendingUploadEntity>>

    @Query("SELECT * FROM pending_uploads ORDER BY createdAtMillis ASC")
    suspend fun obtenerTodasOnce(): List<PendingUploadEntity>

    @Query("SELECT * FROM pending_uploads WHERE entityType = :entityType AND entityId = :entityId LIMIT 1")
    suspend fun obtenerPorEntidad(entityType: String, entityId: String): PendingUploadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(upload: PendingUploadEntity)

    @Query(
        "UPDATE pending_uploads SET status = :status, remoteDownloadUrl = COALESCE(:remoteUrl, remoteDownloadUrl), " +
            "lastError = :lastError, retryCount = :retryCount, updatedAtMillis = :updatedAt WHERE id = :id"
    )
    suspend fun actualizarEstado(
        id: String,
        status: String,
        remoteUrl: String?,
        lastError: String?,
        retryCount: Int,
        updatedAt: Long
    )

    @Query("UPDATE pending_uploads SET status = :nuevoEstado, lastError = NULL, updatedAtMillis = :updatedAt WHERE status IN ('ERROR', 'ESPERANDO_AUTH')")
    suspend fun reencolarFallidas(nuevoEstado: String, updatedAt: Long)

    @Query("UPDATE pending_uploads SET status = :nuevoEstado, lastError = NULL, updatedAtMillis = :updatedAt WHERE ownerLocalUid = :ownerLocalUid AND status = 'ESPERANDO_AUTH'")
    suspend fun reactivarEsperandoAuthPorOwner(ownerLocalUid: String, nuevoEstado: String, updatedAt: Long)

    @Query("DELETE FROM pending_uploads WHERE id = :id")
    suspend fun eliminarPorId(id: String)

    @Query("SELECT * FROM pending_uploads WHERE parentId = :parentId")
    suspend fun obtenerPorParentId(parentId: String): List<PendingUploadEntity>

    @Query("DELETE FROM pending_uploads WHERE entityType = :entityType AND entityId = :entityId")
    suspend fun eliminarPorEntidad(entityType: String, entityId: String)

    @Query("DELETE FROM pending_uploads WHERE parentId = :parentId")
    suspend fun eliminarPorParentId(parentId: String)
}
