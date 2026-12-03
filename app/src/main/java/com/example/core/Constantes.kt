package com.example.core

/**
 * Constantes centralizadas de DeptBoard.
 * Aquí reside el único punto de construcción del correo sintético para Supabase Auth (GoTrue).
 */
object Constantes {
    // Dominio interno para mapear username -> email sintético en Supabase Auth
    private const val DOMINIO_EMAIL_SINTETICO = "deptboard.local"

    /**
     * Construye de forma única y determinista el correo sintético requerido por Supabase Auth.
     * Nunca se muestra al usuario ni se almacena como dato personal visible.
     */
    fun construirEmailSintetico(username: String): String {
        val limpio = username.trim().lowercase()
        return "$limpio@$DOMINIO_EMAIL_SINTETICO"
    }

    // Tablas de PostgreSQL / PostgREST en Supabase
    const val TABLA_USUARIOS = "usuarios"
    const val TABLA_PERFILES_PUBLICOS = "perfiles_publicos"
    const val TABLA_PUBLICACIONES = "publicaciones"
    const val TABLA_COMENTARIOS = "comentarios"
    const val TABLA_CHATS = "chats"
    const val TABLA_MENSAJES_CHAT = "mensajes_chat"
    const val TABLA_HISTORIAS = "historias"
    const val TABLA_COMUNIDADES = "comunidades"
    const val TABLA_INVITACIONES = "invitaciones"

    // Funciones RPC atómicas en Supabase
    const val RPC_RECLAMAR_INVITACION = "reclamar_invitacion"
    const val RPC_BOOTSTRAP_ADMIN = "bootstrap_admin_inicial"
    const val RPC_REGISTRAR_VISTA_HISTORIA = "registrar_vista_historia"
    const val RPC_AGREGAR_GRUPO_COMUNIDAD = "agregar_grupo_comunidad"

    // ID fijo del canal de chat general y comunidad principal del departamento
    const val CHAT_GENERAL_ID = "general"
    const val CHAT_GENERAL_NOMBRE = "General del Departamento"
    const val COMUNIDAD_GENERAL_ID = "deptboard_general"
    const val COMUNIDAD_GENERAL_NOMBRE = "Departamento DeptBoard"
    const val COMUNIDAD_GENERAL_DESCRIPCION = "Espacio central con avisos generales y grupos del equipo."
    const val CANAL_AVISOS_COMUNIDAD_PREFIX = "avisos_"

    // Bucket y rutas de Supabase Storage
    const val SUPABASE_BUCKET = "deptboard"
    const val STORAGE_PUBLICACIONES = "publicaciones"
    const val STORAGE_CHATS = "chats"
    const val STORAGE_HISTORIAS = "historias"
    const val STORAGE_PERFILES = "perfiles"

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
    const val MAX_TEXTO_HISTORIA = 280
    const val MAX_NOMBRE_COMUNIDAD = 60
    const val MAX_DESC_COMUNIDAD = 240
    const val MAX_NOMBRE_VISIBLE = 40
    const val DURACION_HISTORIA_MILLIS = 24L * 60L * 60L * 1000L
    const val MAX_IMAGE_SIZE_BYTES = 10L * 1024L * 1024L // 10 MB
    const val MAX_DOC_SIZE_BYTES = 20L * 1024L * 1024L // 20 MB
}
