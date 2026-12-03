package com.example.core

import android.util.Log
import com.example.BuildConfig
import com.example.data.remote.supabase.SupabaseConfigProvider
import com.example.data.remote.supabase.SupabaseRealtimeSync
import com.example.data.remote.supabase.SupabaseSessionStore
import com.example.domain.model.SupabaseConfigStatus
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Inspecciona y verifica en tiempo de ejecución la configuración real de Supabase Autohospedado
 * (URL del servidor, clave anónima vía Secrets, bucket Storage, sesión GoTrue y Realtime).
 */
@Singleton
class SupabaseDiagnostics @Inject constructor(
    private val configProvider: SupabaseConfigProvider,
    private val sessionStore: SupabaseSessionStore,
    private val realtimeSync: SupabaseRealtimeSync
) {
    fun obtenerEstadoConfiguracion(): SupabaseConfigStatus {
        val configurado = configProvider.estaConfigurado
        val serverUrl = configProvider.baseUrl
        val bucket = configProvider.bucket
        val session = sessionStore.currentSession
        val realtimeActivo = realtimeSync.realtimeConectado.value

        val notas = mutableListOf<String>()
        if (!configurado) {
            notas += "Falta configurar SUPABASE_URL y SUPABASE_ANON_KEY en el panel Secrets de AI Studio (o en .env)."
        } else {
            notas += "Servidor Supabase configurado: $serverUrl"
        }

        if (session == null) {
            notas += "Sin sesión activa en Supabase Auth (modo local o cuenta sin vincular)."
        } else {
            notas += "Sesión Supabase Auth activa (UID: ${session.userId})."
        }

        notas += if (realtimeActivo) {
            "Canal Supabase Realtime conectado."
        } else {
            "Sincronización periódica activa (Realtime en espera o reconectando)."
        }

        return SupabaseConfigStatus(
            servidorConfigurado = configurado,
            serverUrl = serverUrl,
            applicationId = BuildConfig.APPLICATION_ID,
            storageBucket = bucket,
            supabaseUserId = session?.userId,
            supabaseEmail = session?.email,
            realtimeActivo = realtimeActivo,
            notas = notas
        )
    }

    fun registrarDiagnosticoInicial() {
        val status = obtenerEstadoConfiguracion()
        Log.i(
            "SupabaseDiagnostics",
            "Configurado=${status.servidorConfigurado} url=${status.serverUrl} " +
                "appId=${status.applicationId} bucket=${status.storageBucket} uid=${status.supabaseUserId}"
        )
    }
}
