package com.example.domain.model

/**
 * Roles disponibles dentro del departamento.
 */
enum class RolUsuario(val etiqueta: String) {
    ADMIN("Administrador"),
    EDITOR("Editor"),
    MIEMBRO("Miembro");

    val puedePublicarEnMuro: Boolean
        get() = this == ADMIN || this == EDITOR

    val esAdmin: Boolean
        get() = this == ADMIN

    companion object {
        fun fromString(raw: String?): RolUsuario =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MIEMBRO
    }
}

/**
 * Modelo de dominio mínimo del usuario autenticado.
 * No almacena PII sensible (sin email real, teléfono ni dirección).
 */
data class Usuario(
    val uid: String = "",
    val username: String = "",
    val rol: RolUsuario = RolUsuario.MIEMBRO,
    val fechaAltaMillis: Long = 0L,
    val activo: Boolean = true,
    val nombreVisible: String? = null,
    val fotoUrl: String? = null,
    val fcmToken: String? = null
) {
    val nombreParaMostrar: String
        get() = nombreVisible?.trim()?.takeIf { it.isNotEmpty() } ?: "@$username"
}

/**
 * Proyección pública no sensible para mostrar autores en muro, comentarios y chat.
 */
data class PerfilPublico(
    val uid: String = "",
    val username: String = "",
    val nombreVisible: String? = null,
    val fotoUrl: String? = null,
    val rol: RolUsuario = RolUsuario.MIEMBRO
) {
    val nombreParaMostrar: String
        get() = nombreVisible?.trim()?.takeIf { it.isNotEmpty() } ?: "@$username"
}

enum class TipoPublicacion(val etiqueta: String) {
    TEXTO("Aviso / Texto"),
    FOTO("Fotografía"),
    DOCUMENTO("Documento PDF / Word"),
    ENLACE("Enlace externo");

    companion object {
        fun fromString(raw: String?): TipoPublicacion =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: TEXTO
    }
}

enum class CategoriaPublicacion(val etiqueta: String) {
    OFICIAL("Oficial"),
    AVISO("Aviso"),
    ENLACE("Enlace"),
    DOCUMENTACION("Documentación");

    companion object {
        fun fromString(raw: String?): CategoriaPublicacion =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: AVISO
    }
}

data class Publicacion(
    val id: String = "",
    val autorId: String = "",
    val titulo: String = "",
    val texto: String = "",
    val tipo: TipoPublicacion = TipoPublicacion.TEXTO,
    val url: String? = null,
    val categoria: CategoriaPublicacion = CategoriaPublicacion.AVISO,
    val fechaMillis: Long = 0L,
    val destacada: Boolean = false
)

data class Comentario(
    val id: String = "",
    val publicacionId: String = "",
    val autorId: String = "",
    val texto: String = "",
    val fechaMillis: Long = 0L
)

enum class TipoChat(val etiqueta: String) {
    GENERAL("General"),
    EQUIPO("Equipo");

    companion object {
        fun fromString(raw: String?): TipoChat =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: GENERAL
    }
}

data class Chat(
    val id: String = "",
    val nombre: String = "",
    val tipo: TipoChat = TipoChat.GENERAL,
    val miembros: List<String> = emptyList()
)

enum class TipoMensaje {
    TEXTO,
    IMAGEN;

    companion object {
        fun fromString(raw: String?): TipoMensaje =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: TEXTO
    }
}

data class MensajeChat(
    val id: String = "",
    val autorId: String = "",
    val texto: String = "",
    val tipo: TipoMensaje = TipoMensaje.TEXTO,
    val url: String? = null,
    val fechaMillis: Long = 0L
)

data class Invitacion(
    val codigo: String = "",
    val creadaPor: String = "",
    val usada: Boolean = false,
    val rolAsignado: RolUsuario = RolUsuario.MIEMBRO
)

/**
 * Estado de progreso al subir archivos a Firebase Storage.
 */
sealed class EstadoSubida {
    data class EnProgreso(val porcentaje: Int) : EstadoSubida()
    data class Completada(val urlDescarga: String) : EstadoSubida()
    data class Error(val mensaje: String) : EstadoSubida()
}
