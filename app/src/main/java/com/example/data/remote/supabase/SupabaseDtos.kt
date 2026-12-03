package com.example.data.remote.supabase

import com.example.domain.model.CategoriaPublicacion
import com.example.domain.model.Chat
import com.example.domain.model.Comentario
import com.example.domain.model.Comunidad
import com.example.domain.model.Historia
import com.example.domain.model.Invitacion
import com.example.domain.model.MensajeChat
import com.example.domain.model.PerfilPublico
import com.example.domain.model.Publicacion
import com.example.domain.model.RolUsuario
import com.example.domain.model.TipoChat
import com.example.domain.model.TipoHistoria
import com.example.domain.model.TipoMensaje
import com.example.domain.model.TipoPublicacion
import com.example.domain.model.Usuario
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GoTrueCredentialsRequest(
    val email: String,
    val password: String
)

@Serializable
data class GoTrueRefreshRequest(
    @SerialName("refresh_token") val refreshToken: String
)

@Serializable
data class GoTrueUpdateUserRequest(
    val password: String
)

@Serializable
data class GoTrueUserDto(
    val id: String = "",
    val email: String? = null
)

@Serializable
data class GoTrueSessionResponse(
    @SerialName("access_token") val accessToken: String = "",
    @SerialName("refresh_token") val refreshToken: String = "",
    @SerialName("expires_in") val expiresIn: Long = 3600L,
    @SerialName("expires_at") val expiresAt: Long? = null,
    val user: GoTrueUserDto? = null
)

@Serializable
data class SupabaseUsuarioDto(
    val uid: String = "",
    val username: String = "",
    val rol: String = RolUsuario.MIEMBRO.name,
    @SerialName("fecha_alta") val fechaAlta: Long = 0L,
    val activo: Boolean = true,
    @SerialName("nombre_visible") val nombreVisible: String? = null,
    @SerialName("foto_url") val fotoUrl: String? = null,
    @SerialName("push_token") val pushToken: String? = null
) {
    fun toDomain(): Usuario = Usuario(
        uid = uid,
        username = username,
        rol = RolUsuario.fromString(rol),
        fechaAltaMillis = fechaAlta,
        activo = activo,
        nombreVisible = nombreVisible?.takeIf { it.isNotBlank() },
        fotoUrl = fotoUrl?.takeIf { it.isNotBlank() },
        pushToken = pushToken?.takeIf { it.isNotBlank() },
        remoteUid = uid.takeIf { it.isNotBlank() },
        esCuentaRemota = true
    )
}

@Serializable
data class SupabasePerfilPublicoDto(
    val uid: String = "",
    val username: String = "",
    @SerialName("nombre_visible") val nombreVisible: String? = null,
    @SerialName("foto_url") val fotoUrl: String? = null,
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

@Serializable
data class SupabaseInvitacionDto(
    val codigo: String = "",
    @SerialName("creada_por") val creadaPor: String = "",
    val usada: Boolean = false,
    @SerialName("rol_asignado") val rolAsignado: String = RolUsuario.MIEMBRO.name
) {
    fun toDomain(): Invitacion = Invitacion(
        codigo = codigo,
        creadaPor = creadaPor,
        usada = usada,
        rolAsignado = RolUsuario.fromString(rolAsignado)
    )
}

@Serializable
data class SupabasePublicacionDto(
    val id: String = "",
    @SerialName("autor_id") val autorId: String = "",
    val titulo: String = "",
    val texto: String = "",
    val tipo: String = TipoPublicacion.TEXTO.name,
    val url: String? = null,
    val categoria: String = CategoriaPublicacion.AVISO.name,
    @SerialName("fecha_millis") val fechaMillis: Long = 0L,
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
        fechaMillis = fechaMillis,
        destacada = destacada
    )
}

@Serializable
data class SupabaseComentarioDto(
    val id: String = "",
    @SerialName("publicacion_id") val publicacionId: String = "",
    @SerialName("autor_id") val autorId: String = "",
    val texto: String = "",
    @SerialName("fecha_millis") val fechaMillis: Long = 0L
) {
    fun toDomain(): Comentario = Comentario(
        id = id,
        publicacionId = publicacionId,
        autorId = autorId,
        texto = texto,
        fechaMillis = fechaMillis
    )
}

@Serializable
data class SupabaseChatDto(
    val id: String = "",
    val nombre: String = "",
    val tipo: String = TipoChat.GENERAL.name,
    val miembros: List<String> = emptyList(),
    @SerialName("comunidad_id") val comunidadId: String? = null,
    @SerialName("creador_id") val creadorId: String? = null,
    @SerialName("ultimo_mensaje_texto") val ultimoMensajeTexto: String? = null,
    @SerialName("ultimo_mensaje_millis") val ultimoMensajeMillis: Long = 0L,
    @SerialName("ultimo_mensaje_autor_id") val ultimoMensajeAutorId: String? = null
) {
    fun toDomain(): Chat = Chat(
        id = id,
        nombre = nombre,
        tipo = TipoChat.fromString(tipo),
        miembros = miembros,
        comunidadId = comunidadId?.takeIf { it.isNotBlank() },
        creadorId = creadorId?.takeIf { it.isNotBlank() },
        ultimoMensajeTexto = ultimoMensajeTexto?.takeIf { it.isNotBlank() },
        ultimoMensajeMillis = ultimoMensajeMillis,
        ultimoMensajeAutorId = ultimoMensajeAutorId?.takeIf { it.isNotBlank() }
    )
}

@Serializable
data class SupabaseMensajeChatDto(
    val id: String = "",
    @SerialName("chat_id") val chatId: String = "",
    @SerialName("autor_id") val autorId: String = "",
    val texto: String = "",
    val tipo: String = TipoMensaje.TEXTO.name,
    val url: String? = null,
    @SerialName("fecha_millis") val fechaMillis: Long = 0L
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

@Serializable
data class SupabaseHistoriaDto(
    val id: String = "",
    @SerialName("autor_id") val autorId: String = "",
    val tipo: String = TipoHistoria.TEXTO.name,
    val texto: String = "",
    @SerialName("imagen_url") val imagenUrl: String? = null,
    @SerialName("color_fondo_argb") val colorFondoArgb: Long = 0xFF008069,
    @SerialName("fecha_millis") val fechaMillis: Long = 0L,
    @SerialName("expira_millis") val expiraMillis: Long = 0L,
    @SerialName("vista_por_uids") val vistaPorUids: List<String> = emptyList()
) {
    fun toDomain(): Historia = Historia(
        id = id,
        autorId = autorId,
        tipo = TipoHistoria.fromString(tipo),
        texto = texto,
        imagenUrl = imagenUrl?.takeIf { it.isNotBlank() },
        colorFondoArgb = colorFondoArgb,
        fechaMillis = fechaMillis,
        expiraMillis = expiraMillis,
        vistaPorUids = vistaPorUids
    )
}

@Serializable
data class SupabaseComunidadDto(
    val id: String = "",
    val nombre: String = "",
    val descripcion: String = "",
    @SerialName("creador_id") val creadorId: String = "",
    @SerialName("canal_avisos_id") val canalAvisosId: String = "",
    @SerialName("grupos_ids") val gruposIds: List<String> = emptyList(),
    val miembros: List<String> = emptyList(),
    @SerialName("fecha_millis") val fechaMillis: Long = 0L
) {
    fun toDomain(): Comunidad = Comunidad(
        id = id,
        nombre = nombre,
        descripcion = descripcion,
        creadorId = creadorId,
        canalAvisosId = canalAvisosId,
        gruposIds = gruposIds,
        miembros = miembros,
        fechaMillis = fechaMillis
    )
}

@Serializable
data class ReclamarInvitacionParams(
    @SerialName("p_codigo") val codigo: String,
    @SerialName("p_username") val username: String
)

@Serializable
data class BootstrapAdminParams(
    @SerialName("p_username") val username: String,
    @SerialName("p_nombre_visible") val nombreVisible: String
)

@Serializable
data class RegistrarVistaHistoriaParams(
    @SerialName("p_historia_id") val historiaId: String
)

@Serializable
data class AgregarGrupoComunidadParams(
    @SerialName("p_comunidad_id") val comunidadId: String,
    @SerialName("p_grupo_id") val grupoId: String,
    @SerialName("p_miembros") val miembros: List<String>
)
