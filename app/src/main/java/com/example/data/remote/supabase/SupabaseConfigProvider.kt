package com.example.data.remote.supabase

import com.example.BuildConfig
import com.example.core.Constantes
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provee y valida la configuración del servidor Supabase Autohospedado
 * inyectada vía Secrets Gradle Plugin -> BuildConfig.
 */
@Singleton
class SupabaseConfigProvider(
    private val baseUrlOverride: String? = null,
    private val anonKeyOverride: String? = null
) {
    @Inject
    constructor() : this(null, null)

    val baseUrl: String
        get() = (baseUrlOverride ?: BuildConfig.SUPABASE_URL).trim().trimEnd('/')

    val anonKey: String
        get() = (anonKeyOverride ?: BuildConfig.SUPABASE_ANON_KEY).trim()

    val bucket: String
        get() = Constantes.SUPABASE_BUCKET

    val estaConfigurado: Boolean
        get() {
            val url = baseUrl
            val key = anonKey
            val urlValida = (url.startsWith("https://") || url.startsWith("http://")) &&
                !url.contains("tu-servidor-supabase.ejemplo.cu", ignoreCase = true)
            val keyValida = key.isNotBlank() &&
                !key.contains("MY_SUPABASE_ANON_KEY", ignoreCase = true)
            return urlValida && keyValida
        }

    fun realtimeWebSocketUrl(): String? {
        if (!estaConfigurado) return null
        val wsBase = when {
            baseUrl.startsWith("https://") -> "wss://" + baseUrl.removePrefix("https://")
            baseUrl.startsWith("http://") -> "ws://" + baseUrl.removePrefix("http://")
            else -> return null
        }
        return "$wsBase/realtime/v1/websocket?apikey=$anonKey&vsn=1.0.0"
    }

    fun publicStorageUrl(storagePath: String): String {
        val cleanPath = storagePath.trimStart('/')
        return "$baseUrl/storage/v1/object/public/$bucket/$cleanPath"
    }
}
