package com.example.data.remote

import androidx.annotation.Keep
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
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UsuarioDto(
    @DocumentId val uid: String = "",
    val username: String = "",
    val rol: String = RolUsuario.MIEMBRO.name,
    @ServerTimestamp val fechaAlta: Timestamp? = null,
    val activo: Boolean = true,
    val nombreVisible: String? = null,
    val fotoUrl: String? = null,
    val fcmToken: String? = null
) {
    fun toDomain(): Usuario = Usuario(
        uid = uid,
        username = username,
        rol = RolUsuario.fromString(rol),
        fechaAltaMillis = fechaAlta?.toDate()?.time ?: 0L,
        activo = activo,
        nombreVisible = nombreVisible?.takeIf { it.isNotBlank() },
        fotoUrl = fotoUrl?.takeIf { it.isNotBlank() },
        fcmToken = fcmToken?.takeIf { it.isNotBlank() }
    )
}

@Keep
@IgnoreExtraProperties
data class PerfilPublicoDto(
    @DocumentId val uid: String = "",
    val username: String = "",
    val nombreVisible: String? = null,
    val fotoUrl: String? = null,
    val rol: String = RolUsuario.MIEMBRO.name
) {
    fun toDomain(): PerfilPublico = PerfilPublico(
        uid = uid,
        username = username,
        nombreVisible = nombreVisible?.takeIf { it.isNotBlank() },
        fotoUrl = fotoUrl?.takeIf { it.isNotBlank() },
        rol = RolUsuario.fromString(rol)
    )
}

@Keep
@IgnoreExtraProperties
data class PublicacionDto(
    @DocumentId val id: String = "",
    val autorId: String = "",
    val titulo: String = "",
    val texto: String = "",
    val tipo: String = TipoPublicacion.TEXTO.name,
    val url: String? = null,
    val categoria: String = CategoriaPublicacion.AVISO.name,
    @ServerTimestamp val fecha: Timestamp? = null,
    val destacada: Boolean = false
) {
    fun toDomain(): Publicacion = Publicacion(
        id = id,
        autorId = autorId,
        titulo = titulo,
        texto = texto,
        tipo = TipoPublicacion.fromString(tipo),
        url = url?.takeIf { it.isNotBlank() },
        categoria = CategoriaPublicacion.fromString(categoria),
        fechaMillis = fecha?.toDate()?.time ?: 0L,
        destacada = destacada
    )
}

@Keep
@IgnoreExtraProperties
data class ComentarioDto(
    @DocumentId val id: String = "",
    val publicacionId: String = "",
    val autorId: String = "",
    val texto: String = "",
    @ServerTimestamp val fecha: Timestamp? = null
) {
    fun toDomain(): Comentario = Comentario(
        id = id,
        publicacionId = publicacionId,
        autorId = autorId,
        texto = texto,
        fechaMillis = fecha?.toDate()?.time ?: 0L
    )
}

@Keep
@IgnoreExtraProperties
data class ChatDto(
    @DocumentId val id: String = "",
    val nombre: String = "",
    val tipo: String = TipoChat.GENERAL.name,
    val miembros: List<String> = emptyList()
) {
    fun toDomain(): Chat = Chat(
        id = id,
        nombre = nombre,
        tipo = TipoChat.fromString(tipo),
        miembros = miembros
    )
}

@Keep
@IgnoreExtraProperties
data class MensajeChatDto(
    @DocumentId val id: String = "",
    val autorId: String = "",
    val texto: String = "",
    val tipo: String = TipoMensaje.TEXTO.name,
    val url: String? = null,
    @ServerTimestamp val fecha: Timestamp? = null
) {
    fun toDomain(): MensajeChat = MensajeChat(
        id = id,
        autorId = autorId,
        texto = texto,
        tipo = TipoMensaje.fromString(tipo),
        url = url?.takeIf { it.isNotBlank() },
        fechaMillis = fecha?.toDate()?.time ?: 0L
    )
}

@Keep
@IgnoreExtraProperties
data class InvitacionDto(
    @DocumentId val codigo: String = "",
    val creadaPor: String = "",
    val usada: Boolean = false,
    val rolAsignado: String = RolUsuario.MIEMBRO.name
) {
    fun toDomain(): Invitacion = Invitacion(
        codigo = codigo,
        creadaPor = creadaPor,
        usada = usada,
        rolAsignado = RolUsuario.fromString(rolAsignado)
    )
}
