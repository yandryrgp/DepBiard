package com.example.domain.model

/**
 * Estado de sincronización de una entidad o tarea en la cola offline-first.
 */
enum class SyncStatus(val etiqueta: String) {
    PENDIENTE("Pendiente de sincronizar"),
    SINCRONIZANDO("Sincronizando"),
    SINCRONIZADO("Sincronizado"),
    ESPERANDO_AUTH("Esperando vinculación remota"),
    ERROR("Error de sincronización");

    companion object {
        fun fromString(raw: String?): SyncStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDIENTE
    }
}

enum class SyncEntityType(val prioridadOrden: Int) {
    USUARIO(1),
    PERFIL_PUBLICO(1),
    INVITACION(2),
    COMUNIDAD(2),
    CHAT(3),
    PUBLICACION(4),
    COMENTARIO(5),
    MENSAJE(6),
    HISTORIA(7);

    companion object {
        fun fromString(raw: String?): SyncEntityType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PUBLICACION
    }
}

enum class SyncOpType {
    CREATE,
    UPDATE,
    DELETE;

    companion object {
        fun fromString(raw: String?): SyncOpType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: UPDATE
    }
}

/**
 * Resumen en tiempo real del estado de la cola de sincronización y vinculación con Supabase.
 */
data class SyncStateSummary(
    val estaConectado: Boolean = true,
    val servidorConfigurado: Boolean = false,
    val realtimeConectado: Boolean = false,
    val localUid: String? = null,
    val remoteUid: String? = null,
    val cuentaVinculada: Boolean = false,
    val sincronizando: Boolean = false,
    val pendientesCount: Int = 0,
    val subidasPendientesCount: Int = 0,
    val erroresCount: Int = 0,
    val esperandoAuthCount: Int = 0,
    val ultimoError: String? = null,
    val ultimaSincronizacionMillis: Long? = null
) {
    val totalPorSincronizar: Int
        get() = pendientesCount + subidasPendientesCount + esperandoAuthCount + erroresCount
}

/**
 * Diagnóstico verificable de la configuración de Supabase Autohospedado en tiempo de ejecución.
 */
data class SupabaseConfigStatus(
    val servidorConfigurado: Boolean = false,
    val serverUrl: String = "",
    val applicationId: String = "",
    val storageBucket: String = "",
    val supabaseUserId: String? = null,
    val supabaseEmail: String? = null,
    val realtimeActivo: Boolean = false,
    val notas: List<String> = emptyList()
)

data class SyncDiagnosticEntry(
    val timestampMillis: Long,
    val nivel: String,
    val origen: String,
    val mensaje: String
)
