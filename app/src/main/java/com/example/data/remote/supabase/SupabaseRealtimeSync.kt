package com.example.data.remote.supabase

import android.util.Log
import com.example.core.NetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gestiona la suscripción en tiempo real a Supabase Realtime (WebSocket Phoenix)
 * con latidos periódicos y respaldo de sondeo ligero cuando el WebSocket no está disponible.
 */
@Singleton
class SupabaseRealtimeSync @Inject constructor(
    private val config: SupabaseConfigProvider,
    private val sessionStore: SupabaseSessionStore,
    private val networkMonitor: NetworkMonitor,
    private val httpClient: OkHttpClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refCounter = AtomicInteger(1)

    private val _realtimeConectado = MutableStateFlow(false)
    val realtimeConectado: StateFlow<Boolean> = _realtimeConectado.asStateFlow()

    private val _eventosTabla = MutableSharedFlow<String>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val eventosTabla = _eventosTabla.asSharedFlow()

    @Volatile
    private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var fallbackPollingJob: Job? = null
    private var iniciado = false

    fun iniciar() {
        if (iniciado) return
        iniciado = true

        scope.launch {
            combine(
                sessionStore.sessionFlow,
                networkMonitor.isConnected
            ) { session, conectado ->
                session to conectado
            }.collect { (session, conectado) ->
                if (session != null && conectado && config.estaConfigurado) {
                    conectarWebSocket(session)
                    iniciarPollingRespaldo()
                } else {
                    desconectarWebSocket()
                    detenerPollingRespaldo()
                }
            }
        }
    }

    fun observarRefrescosTabla(
        vararg tablas: String,
        intervaloFallbackMs: Long = 30_000L
    ): Flow<Unit> {
        val setTablas = tablas.toSet()

        return channelFlow {
            // Emisión inicial para cargar los datos al comenzar la observación.
            send(Unit)

            // Compartido entre el colector de eventos y el sondeo de respaldo.
            // AtomicLong evita condiciones de carrera entre ambas corrutinas.
            val ultimaEmision = AtomicLong(System.currentTimeMillis())

            // Los eventos de Realtime se reciben en una corrutina independiente.
            launch {
                _eventosTabla
                    .filter { tabla -> tabla == "*" || tabla in setTablas }
                    .collect {
                        ultimaEmision.set(System.currentTimeMillis())
                        trySend(Unit)
                    }
            }

            // Sondeo de respaldo: solo refresca si Realtime no está conectado
            // y no se ha recibido otro evento durante el intervalo configurado.
            while (isActive) {
                delay(intervaloFallbackMs)

                val ahora = System.currentTimeMillis()
                if (
                    !_realtimeConectado.value &&
                    ahora - ultimaEmision.get() >= intervaloFallbackMs
                ) {
                    ultimaEmision.set(ahora)
                    trySend(Unit)
                }
            }
        }.onStart {
            if (!iniciado) iniciar()
        }
    }

    fun notificarCambioLocal(tabla: String = "*") {
        _eventosTabla.tryEmit(tabla)
    }

    private fun conectarWebSocket(session: SupabaseAuthSession) {
        val wsUrl = config.realtimeWebSocketUrl() ?: return
        desconectarWebSocket()

        val request = Request.Builder().url(wsUrl).build()
        webSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _realtimeConectado.value = true
                enviarJoin(webSocket, session.accessToken)
                iniciarHeartbeat(webSocket)
                _eventosTabla.tryEmit("*")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                procesarMensajeRealtime(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _realtimeConectado.value = false
                Log.w("SupabaseRealtime", "WebSocket cerrado/fallido: ${t.message}")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _realtimeConectado.value = false
            }
        })
    }

    private fun enviarJoin(ws: WebSocket, accessToken: String) {
        val pgChanges = JSONArray().put(
            JSONObject().apply {
                put("event", "*")
                put("schema", "public")
            }
        )
        val configObj = JSONObject().apply {
            put("broadcast", JSONObject().put("self", false))
            put("presence", JSONObject().put("key", ""))
            put("postgres_changes", pgChanges)
        }
        val joinMsg = JSONObject().apply {
            put("topic", "realtime:public")
            put("event", "phx_join")
            put("payload", JSONObject().apply {
                put("config", configObj)
                put("access_token", accessToken)
            })
            put("ref", refCounter.getAndIncrement().toString())
        }
        ws.send(joinMsg.toString())
    }

    private fun iniciarHeartbeat(ws: WebSocket) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(25_000L)
                val hb = JSONObject().apply {
                    put("topic", "phoenix")
                    put("event", "heartbeat")
                    put("payload", JSONObject())
                    put("ref", refCounter.getAndIncrement().toString())
                }
                if (!ws.send(hb.toString())) break
            }
        }
    }

    private fun iniciarPollingRespaldo() {
        fallbackPollingJob?.cancel()
        fallbackPollingJob = scope.launch {
            while (isActive) {
                delay(15_000L)
                if (!_realtimeConectado.value) {
                    _eventosTabla.tryEmit("*")
                }
            }
        }
    }

    private fun detenerPollingRespaldo() {
        fallbackPollingJob?.cancel()
        fallbackPollingJob = null
    }

    private fun desconectarWebSocket() {
        heartbeatJob?.cancel()
        heartbeatJob = null
        webSocket?.close(1000, "Desconectado")
        webSocket = null
        _realtimeConectado.value = false
    }

    private fun procesarMensajeRealtime(raw: String) {
        runCatching {
            val obj = JSONObject(raw)
            val event = obj.optString("event")
            if (event == "postgres_changes") {
                val data = obj.optJSONObject("payload")?.optJSONObject("data")
                val tabla = data?.optString("table")?.takeIf { it.isNotBlank() } ?: "*"
                _eventosTabla.tryEmit(tabla)
            }
        }
    }
}
