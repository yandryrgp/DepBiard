package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.example.domain.model.CategoriaPublicacion
import com.example.domain.model.Chat
import com.example.domain.model.Comentario
import com.example.domain.model.Invitacion
import com.example.domain.model.MensajeChat
import com.example.domain.model.PerfilPublico
import com.example.domain.model.Publicacion
import com.example.domain.model.RolUsuario
import com.example.domain.model.TipoChat
import com.example.domain.model.TipoMensaje
import com.example.domain.model.TipoPublicacion
import com.example.domain.model.Usuario
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class RoomConverters {
    @TypeConverter
    fun fromStringList(value: List<String>): String = Json.encodeToString(value)

    @TypeConverter
    fun toStringList(raw: String): List<String> = runCatching {
        Json.decodeFromString<List<String>>(raw)
    }.getOrDefault(emptyList())
}

@Entity(tableName = "sesion_local")
data class SesionLocalEntity(
    @PrimaryKey val id: Int = 1,
    val uid: String? = null
)

@Entity(
    tableName = "usuarios",
    indices = [Index(value = ["username"], unique = true)]
)
data class UsuarioEntity(
    @PrimaryKey val uid: String,
    val username: String,
    val rol: String,
    val fechaAltaMillis: Long,
    val activo: Boolean,
    val nombreVisible: String? = null,
    val fotoUrl: String? = null,
    val fcmToken: String? = null,
    val passwordSalt: String? = null,
    val passwordHash: String? = null,
    val esCuentaFirebase: Boolean = false
) {
    fun toDomain(): Usuario = Usuario(
        uid = uid,
        username = username,
        rol = RolUsuario.fromString(rol),
        fechaAltaMillis = fechaAltaMillis,
        activo = activo,
        nombreVisible = nombreVisible?.takeIf { it.isNotBlank() },
        fotoUrl = fotoUrl?.takeIf { it.isNotBlank() },
        fcmToken = fcmToken?.takeIf { it.isNotBlank() }
    )

    fun toPerfilPublicoEntity(): PerfilPublicoEntity = PerfilPublicoEntity(
        uid = uid,
        username = username,
        nombreVisible = nombreVisible?.takeIf { it.isNotBlank() },
        fotoUrl = fotoUrl?.takeIf { it.isNotBlank() },
        rol = rol
    )
}

fun Usuario.toEntity(
    passwordSalt: String? = null,
    passwordHash: String? = null,
    esCuentaFirebase: Boolean = false
): UsuarioEntity = UsuarioEntity(
    uid = uid,
    username = username,
    rol = rol.name,
    fechaAltaMillis = fechaAltaMillis,
    activo = activo,
    nombreVisible = nombreVisible?.takeIf { it.isNotBlank() },
    fotoUrl = fotoUrl?.takeIf { it.isNotBlank() },
    fcmToken = fcmToken?.takeIf { it.isNotBlank() },
    passwordSalt = passwordSalt,
    passwordHash = passwordHash,
    esCuentaFirebase = esCuentaFirebase
)

@Entity(tableName = "perfiles_publicos")
data class PerfilPublicoEntity(
    @PrimaryKey val uid: String,
    val username: String,
    val nombreVisible: String? = null,
    val fotoUrl: String? = null,
    val rol: String
) {
    fun toDomain(): PerfilPublico = PerfilPublico(
        uid = uid,
        username = username,
        nombreVisible = nombreVisible?.takeIf { it.isNotBlank() },
        fotoUrl = fotoUrl?.takeIf { it.isNotBlank() },
        rol = RolUsuario.fromString(rol)
    )
}

fun PerfilPublico.toEntity(): PerfilPublicoEntity = PerfilPublicoEntity(
    uid = uid,
    username = username,
    nombreVisible = nombreVisible?.takeIf { it.isNotBlank() },
    fotoUrl = fotoUrl?.takeIf { it.isNotBlank() },
    rol = rol.name
)

@Entity(tableName = "publicaciones")
data class PublicacionEntity(
    @PrimaryKey val id: String,
    val autorId: String,
    val titulo: String,
    val texto: String,
    val tipo: String,
    val url: String? = null,
    val categoria: String,
    val fechaMillis: Long,
    val destacada: Boolean
) {
    fun toDomain(): Publicacion = Publicacion(
        id = id,
        autorId = autorId,
        titulo = titulo,
        texto = texto,
        tipo = TipoPublicacion.fromString(tipo),
        url = url?.takeIf { it.isNotBlank() },
        categoria = CategoriaPublicacion.fromString(categoria),
        fechaMillis = fechaMillis,
        destacada = destacada
    )
}

fun Publicacion.toEntity(): PublicacionEntity = PublicacionEntity(
    id = id,
    autorId = autorId,
    titulo = titulo,
    texto = texto,
    tipo = tipo.name,
    url = url?.takeIf { it.isNotBlank() },
    categoria = categoria.name,
    fechaMillis = fechaMillis,
    destacada = destacada
)

@Entity(
    tableName = "comentarios",
    indices = [Index(value = ["publicacionId"])]
)
data class ComentarioEntity(
    @PrimaryKey val id: String,
    val publicacionId: String,
    val autorId: String,
    val texto: String,
    val fechaMillis: Long
) {
    fun toDomain(): Comentario = Comentario(
        id = id,
        publicacionId = publicacionId,
        autorId = autorId,
        texto = texto,
        fechaMillis = fechaMillis
    )
}

fun Comentario.toEntity(): ComentarioEntity = ComentarioEntity(
    id = id,
    publicacionId = publicacionId,
    autorId = autorId,
    texto = texto,
    fechaMillis = fechaMillis
)

@Entity(tableName = "chats")
data class ChatEntity(
    @PrimaryKey val id: String,
    val nombre: String,
    val tipo: String,
    val miembros: List<String>
) {
    fun toDomain(): Chat = Chat(
        id = id,
        nombre = nombre,
        tipo = TipoChat.fromString(tipo),
        miembros = miembros
    )
}

fun Chat.toEntity(): ChatEntity = ChatEntity(
    id = id,
    nombre = nombre,
    tipo = tipo.name,
    miembros = miembros
)

@Entity(
    tableName = "mensajes_chat",
    indices = [Index(value = ["chatId"])]
)
data class MensajeChatEntity(
    @PrimaryKey val id: String,
    val chatId: String,
    val autorId: String,
    val texto: String,
    val tipo: String,
    val url: String? = null,
    val fechaMillis: Long
) {
    fun toDomain(): MensajeChat = MensajeChat(
        id = id,
        autorId = autorId,
        texto = texto,
        tipo = TipoMensaje.fromString(tipo),
        url = url?.takeIf { it.isNotBlank() },
        fechaMillis = fechaMillis
    )
}

fun MensajeChat.toEntity(chatId: String): MensajeChatEntity = MensajeChatEntity(
    id = id,
    chatId = chatId,
    autorId = autorId,
    texto = texto,
    tipo = tipo.name,
    url = url?.takeIf { it.isNotBlank() },
    fechaMillis = fechaMillis
)

@Entity(tableName = "invitaciones")
data class InvitacionEntity(
    @PrimaryKey val codigo: String,
    val creadaPor: String,
    val usada: Boolean,
    val rolAsignado: String
) {
    fun toDomain(): Invitacion = Invitacion(
        codigo = codigo,
        creadaPor = creadaPor,
        usada = usada,
        rolAsignado = RolUsuario.fromString(rolAsignado)
    )
}

fun Invitacion.toEntity(): InvitacionEntity = InvitacionEntity(
    codigo = codigo,
    creadaPor = creadaPor,
    usada = usada,
    rolAsignado = rolAsignado.name
)
