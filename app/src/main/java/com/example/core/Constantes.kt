package com.example.core

/**
 * Constantes centralizadas de DeptBoard.
 * Aquí reside el único punto de construcción del correo sintético para Firebase Auth.
 */
object Constantes {
    // Dominio interno para mapear username -> email sintético en Firebase Auth
    private const val DOMINIO_EMAIL_SINTETICO = "deptboard.local"

    /**
     * Construye de forma única y determinista el correo sintético requerido por Firebase Auth.
     * Nunca se muestra al usuario ni se almacena como dato personal en Firestore.
     */
    fun construirEmailSintetico(username: String): String {
        val limpio = username.trim().lowercase()
        return "$limpio@$DOMINIO_EMAIL_SINTETICO"
    }

    // Colecciones de Firestore
    const val COLECCION_USUARIOS = "usuarios"
    const val COLECCION_PERFILES_PUBLICOS = "perfiles_publicos"
    const val COLECCION_PUBLICACIONES = "publicaciones"
    const val COLECCION_COMENTARIOS = "comentarios"
    const val COLECCION_CHATS = "chats"
    const val SUBCOLECCION_MENSAJES = "mensajes"
    const val COLECCION_INVITACIONES = "invitaciones"
    const val COLECCION_REGISTROS = "registros"

    // ID fijo del canal de chat general del departamento
    const val CHAT_GENERAL_ID = "general"
    const val CHAT_GENERAL_NOMBRE = "General del Departamento"

    // Rutas de Firebase Storage
    const val STORAGE_PUBLICACIONES = "publicaciones"
    const val STORAGE_CHATS = "chats"
    const val STORAGE_PERFILES = "perfiles"

    // Tópicos de Firebase Cloud Messaging (FCM)
    const val TOPICO_PUBLICACIONES_OFICIALES = "publicaciones_oficiales"
    const val TOPICO_CHAT_GENERAL = "chat_general"

    // Canal de notificaciones locales Android 8+
    const val NOTIFICATION_CHANNEL_ID = "deptboard_notifications"

    // Validación y límites de negocio
    val USERNAME_REGEX = Regex("^[a-z0-9_]{3,20}$")
    val CODIGO_INVITACION_REGEX = Regex("^[A-Za-z0-9_\\-]{4,64}$")
    const val PASSWORD_MIN_LENGTH = 6
    const val MAX_TITULO_LENGTH = 120
    const val MAX_TEXTO_PUBLICACION = 4000
    const val MAX_COMENTARIO_LENGTH = 1000
    const val MAX_MENSAJE_LENGTH = 2000
    const val MAX_NOMBRE_VISIBLE = 40
    const val MAX_IMAGE_SIZE_BYTES = 10L * 1024L * 1024L // 10 MB
    const val MAX_DOC_SIZE_BYTES = 20L * 1024L * 1024L // 20 MB
}
