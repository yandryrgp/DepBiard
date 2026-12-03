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

    @Query("SELECT * FROM usuarios WHERE uid = :uid LIMIT 1")
    suspend fun obtenerPorUid(uid: String): UsuarioEntity?

    @Query("SELECT * FROM usuarios WHERE username = :username LIMIT 1")
    suspend fun obtenerPorUsername(username: String): UsuarioEntity?

    @Query("SELECT COUNT(*) FROM usuarios")
    suspend fun contarUsuarios(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(usuario: UsuarioEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(usuarios: List<UsuarioEntity>)

    @Query("UPDATE usuarios SET nombreVisible = :nombreVisible, fotoUrl = COALESCE(:fotoUrl, fotoUrl) WHERE uid = :uid")
    suspend fun actualizarPerfil(uid: String, nombreVisible: String, fotoUrl: String?)

    @Query("UPDATE usuarios SET rol = :rol WHERE uid = :uid")
    suspend fun actualizarRol(uid: String, rol: String)

    @Query("UPDATE usuarios SET activo = :activo WHERE uid = :uid")
    suspend fun actualizarActivo(uid: String, activo: Boolean)

    @Query("UPDATE usuarios SET fcmToken = :token WHERE uid = :uid")
    suspend fun actualizarFcmToken(uid: String, token: String)

    @Query("UPDATE usuarios SET passwordSalt = :salt, passwordHash = :hash WHERE uid = :uid")
    suspend fun actualizarPassword(uid: String, salt: String, hash: String)
}

@Dao
interface PerfilPublicoDao {
    @Query("SELECT * FROM perfiles_publicos")
    fun observarTodos(): Flow<List<PerfilPublicoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(perfil: PerfilPublicoEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(perfiles: List<PerfilPublicoEntity>)

    @Query("UPDATE perfiles_publicos SET nombreVisible = :nombreVisible, fotoUrl = COALESCE(:fotoUrl, fotoUrl) WHERE uid = :uid")
    suspend fun actualizarPerfil(uid: String, nombreVisible: String, fotoUrl: String?)

    @Query("UPDATE perfiles_publicos SET rol = :rol WHERE uid = :uid")
    suspend fun actualizarRol(uid: String, rol: String)
}

@Dao
interface PublicacionDao {
    @Query("SELECT * FROM publicaciones ORDER BY destacada DESC, fechaMillis DESC")
    fun observarTodas(): Flow<List<PublicacionEntity>>

    @Query("SELECT * FROM publicaciones WHERE categoria = :categoria ORDER BY destacada DESC, fechaMillis DESC")
    fun observarPorCategoria(categoria: String): Flow<List<PublicacionEntity>>

    @Query("SELECT * FROM publicaciones WHERE id = :id LIMIT 1")
    fun observarPorId(id: String): Flow<PublicacionEntity?>

    @Query("SELECT * FROM publicaciones WHERE id = :id LIMIT 1")
    suspend fun obtenerPorId(id: String): PublicacionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(publicacion: PublicacionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(publicaciones: List<PublicacionEntity>)

    @Query("DELETE FROM publicaciones")
    suspend fun limpiarTodas()

    @Query("UPDATE publicaciones SET destacada = :destacada WHERE id = :id")
    suspend fun actualizarDestacada(id: String, destacada: Boolean)

    @Query("DELETE FROM publicaciones WHERE id = :id")
    suspend fun eliminarPorId(id: String)
}

@Dao
interface ComentarioDao {
    @Query("SELECT * FROM comentarios WHERE publicacionId = :publicacionId ORDER BY fechaMillis ASC")
    fun observarPorPublicacion(publicacionId: String): Flow<List<ComentarioEntity>>

    @Query("SELECT * FROM comentarios WHERE id = :id LIMIT 1")
    suspend fun obtenerPorId(id: String): ComentarioEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(comentario: ComentarioEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(comentarios: List<ComentarioEntity>)

    @Query("DELETE FROM comentarios WHERE publicacionId = :publicacionId")
    suspend fun eliminarPorPublicacion(publicacionId: String)

    @Query("DELETE FROM comentarios WHERE id = :id")
    suspend fun eliminarPorId(id: String)
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chats")
    fun observarTodos(): Flow<List<ChatEntity>>

    @Query("SELECT * FROM chats WHERE id = :id LIMIT 1")
    suspend fun obtenerPorId(id: String): ChatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(chat: ChatEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(chats: List<ChatEntity>)
}

@Dao
interface MensajeChatDao {
    @Query("SELECT * FROM mensajes_chat WHERE chatId = :chatId ORDER BY fechaMillis ASC")
    fun observarPorChat(chatId: String): Flow<List<MensajeChatEntity>>

    @Query("SELECT * FROM mensajes_chat WHERE id = :id LIMIT 1")
    suspend fun obtenerPorId(id: String): MensajeChatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(mensaje: MensajeChatEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(mensajes: List<MensajeChatEntity>)

    @Query("DELETE FROM mensajes_chat WHERE id = :id")
    suspend fun eliminarPorId(id: String)
}

@Dao
interface InvitacionDao {
    @Query("SELECT * FROM invitaciones ORDER BY codigo DESC")
    fun observarTodas(): Flow<List<InvitacionEntity>>

    @Query("SELECT * FROM invitaciones WHERE codigo = :codigo LIMIT 1")
    suspend fun obtenerPorCodigo(codigo: String): InvitacionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(invitacion: InvitacionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(invitaciones: List<InvitacionEntity>)

    @Query("UPDATE invitaciones SET usada = 1 WHERE codigo = :codigo")
    suspend fun marcarUsada(codigo: String)

    @Query("DELETE FROM invitaciones WHERE codigo = :codigo")
    suspend fun eliminarPorCodigo(codigo: String)
}
