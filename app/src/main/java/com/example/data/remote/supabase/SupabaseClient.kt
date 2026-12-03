package com.example.data.remote.supabase

import com.example.core.DeptBoardException
import com.example.core.OperationType
import com.example.core.SupabaseErrorMapper
import com.example.core.logSupabaseError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
class SupabaseClient @Inject constructor(
    val config: SupabaseConfigProvider,
    val sessionStore: SupabaseSessionStore,
    private val httpClient: OkHttpClient
) {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val refreshMutex = Mutex()
    // Evita que las corrutinas que esperan el Mutex repitan inmediatamente un refresh
    // cuando GoTrue responde 429. El estado solo se consulta/modifica bajo refreshMutex.
    private var refreshBlockedUntilMillis = 0L
    private var refreshBackoffMillis = 5_000L
    private var refreshRateLimitError: DeptBoardException.ErrorRemoto? = null
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    val currentUserId: String?
        get() = sessionStore.currentSession?.userId?.takeIf { it.isNotBlank() }

    val currentUserEmail: String?
        get() = sessionStore.currentSession?.email

    // -----------------------------------------------------------------
    // GoTrue Auth (/auth/v1)
    // -----------------------------------------------------------------

    suspend fun signUp(email: String, password: String): Result<SupabaseAuthSession> = runCatching {
        asegurarConfigurado()
        val payload = json.encodeToString(
            GoTrueCredentialsRequest.serializer(),
            GoTrueCredentialsRequest(email = email, password = password)
        )
        val request = Request.Builder()
            .url("${config.baseUrl}/auth/v1/signup")
            .header("apikey", config.anonKey)
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        val raw = ejecutarSinAuthRetry(request)
        val dto = json.decodeFromString(GoTrueSessionResponse.serializer(), raw)
        if (dto.accessToken.isBlank() || dto.user?.id.isNullOrBlank()) {
            throw DeptBoardException.ErrorRemoto(
                400,
                "email_confirmation_required",
                "Tu proyecto Supabase requiere confirmación por correo. Desactiva 'Confirm email' en Authentication → Providers → Email (o activa GOTRUE_MAILER_AUTOCONFIRM=true)."
            )
        }
        val session = dto.toAuthSession()
        sessionStore.saveSession(session)
        session
    }.onFailure { err ->
        if (err is CancellationException) throw err
        logSupabaseError(err, OperationType.AUTH, "auth/v1/signup")
    }

    suspend fun signInWithPassword(email: String, password: String): Result<SupabaseAuthSession> = runCatching {
        asegurarConfigurado()
        val payload = json.encodeToString(
            GoTrueCredentialsRequest.serializer(),
            GoTrueCredentialsRequest(email = email, password = password)
        )
        val request = Request.Builder()
            .url("${config.baseUrl}/auth/v1/token?grant_type=password")
            .header("apikey", config.anonKey)
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        val raw = ejecutarSinAuthRetry(request)
        val dto = json.decodeFromString(GoTrueSessionResponse.serializer(), raw)
        if (dto.accessToken.isBlank() || dto.user?.id.isNullOrBlank()) {
            throw DeptBoardException.CredencialesInvalidas()
        }
        val session = dto.toAuthSession()
        sessionStore.saveSession(session)
        session
    }.onFailure { err ->
        if (err is CancellationException) throw err
        logSupabaseError(err, OperationType.AUTH, "auth/v1/token")
    }

    suspend fun refreshSession(): Result<SupabaseAuthSession> = refreshMutex.withLock {
        runCatching {
            asegurarConfigurado()

            // Leer la sesión DESPUÉS de adquirir el Mutex. Otra operación pudo haberla
            // renovado mientras esta corrutina esperaba. Una sesión ya renovada y válida
            // debe reutilizarse incluso si existe un cooldown de un intento anterior.
            val actual = sessionStore.awaitLoaded()
                ?: throw DeptBoardException.AutenticacionRequerida()
            if (!actual.estaPorExpirar() && actual.accessToken.isNotBlank()) {
                limpiarCooldownRefresh()
                return@runCatching actual
            }
            verificarCooldownRefresh()
            if (actual.refreshToken.isBlank()) {
                sessionStore.clearSession()
                throw DeptBoardException.AutenticacionRequerida()
            }

            val payload = json.encodeToString(
                GoTrueRefreshRequest.serializer(),
                GoTrueRefreshRequest(refreshToken = actual.refreshToken)
            )
            val request = Request.Builder()
                .url("${config.baseUrl}/auth/v1/token?grant_type=refresh_token")
                .header("apikey", config.anonKey)
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            val raw = try {
                ejecutarSinAuthRetry(request)
            } catch (e: DeptBoardException.AutenticacionRequerida) {
                sessionStore.clearSession()
                throw e
            } catch (e: DeptBoardException.ErrorRemoto) {
                registrarFalloRefresh(e)
                throw e
            }
            val dto = json.decodeFromString(GoTrueSessionResponse.serializer(), raw)
            if (dto.accessToken.isBlank() || dto.user?.id.isNullOrBlank()) {
                sessionStore.clearSession()
                throw DeptBoardException.AutenticacionRequerida()
            }
            val nueva = dto.toAuthSession()
            sessionStore.saveSession(nueva)
            limpiarCooldownRefresh()
            nueva
        }
    }

    suspend fun updatePassword(newPassword: String): Result<Unit> = runCatching {
        asegurarConfigurado()
        val body = json.encodeToString(
            GoTrueUpdateUserRequest.serializer(),
            GoTrueUpdateUserRequest(password = newPassword)
        )
        ejecutarAutenticado("auth/v1/user", OperationType.AUTH) { token ->
            Request.Builder()
                .url("${config.baseUrl}/auth/v1/user")
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer $token")
                .put(body.toRequestBody(jsonMediaType))
                .build()
        }
        Unit
    }

    suspend fun signOut() {
        val session = sessionStore.awaitLoaded()
        if (config.estaConfigurado && session != null && session.accessToken.isNotBlank()) {
            runCatching {
                val request = Request.Builder()
                    .url("${config.baseUrl}/auth/v1/logout")
                    .header("apikey", config.anonKey)
                    .header("Authorization", "Bearer ${session.accessToken}")
                    .post("{}".toRequestBody(jsonMediaType))
                    .build()
                httpClient.newCall(request).awaitResponse().close()
            }
        }
        sessionStore.clearSession()
    }

    suspend fun obtenerAccesoValido(): SupabaseAuthSession {
        asegurarConfigurado()
        val actual = sessionStore.awaitLoaded() ?: throw DeptBoardException.AutenticacionRequerida()
        return if (actual.estaPorExpirar()) {
            refreshSession().getOrThrow()
        } else {
            actual
        }
    }

    // -----------------------------------------------------------------
    // PostgREST (/rest/v1)
    // -----------------------------------------------------------------

    suspend inline fun <reified T> selectList(
        table: String,
        query: String = "select=*"
    ): List<T> {
        val raw = getRawRest("$table?$query")
        return json.decodeFromString(raw)
    }

    suspend inline fun <reified T> selectSingleOrNull(
        table: String,
        query: String
    ): T? {
        val list = selectList<T>(table, "$query&limit=1")
        return list.firstOrNull()
    }

    suspend inline fun <reified B, reified R> upsert(
        table: String,
        body: B,
        onConflict: String? = null
    ): List<R> {
        val element = json.encodeToJsonElement(body)
        val raw = postRestRaw(
            path = if (onConflict.isNullOrBlank()) table else "$table?on_conflict=${encodeQuery(onConflict)}",
            jsonBody = element.toString(),
            prefer = "resolution=merge-duplicates,return=representation"
        )
        return json.decodeFromString(raw)
    }

    suspend inline fun <reified B> upsertUnit(
        table: String,
        body: B,
        onConflict: String? = null
    ) {
        val element = json.encodeToJsonElement(body)
        postRestRaw(
            path = if (onConflict.isNullOrBlank()) table else "$table?on_conflict=${encodeQuery(onConflict)}",
            jsonBody = element.toString(),
            prefer = "resolution=merge-duplicates,return=minimal"
        )
    }

    suspend fun patch(
        table: String,
        filterQuery: String,
        body: JsonObject
    ) {
        patchRestRaw(
            path = "$table?$filterQuery",
            jsonBody = body.toString()
        )
    }

    suspend fun delete(
        table: String,
        filterQuery: String
    ) {
        deleteRestRaw("$table?$filterQuery")
    }

    suspend inline fun <reified P, reified R> rpc(
        functionName: String,
        params: P
    ): R {
        val element = json.encodeToJsonElement(params)
        val raw = postRpcRaw(functionName, element.toString())
        return json.decodeFromString(raw)
    }

    suspend inline fun <reified P> rpcUnit(
        functionName: String,
        params: P
    ) {
        val element = json.encodeToJsonElement(params)
        postRpcRaw(functionName, element.toString())
    }

    suspend inline fun <reified R> decodeElement(element: JsonElement): R =
        json.decodeFromJsonElement(element)

    // -----------------------------------------------------------------
    // Storage (/storage/v1)
    // -----------------------------------------------------------------

    suspend fun uploadFile(
        storagePath: String,
        file: File,
        contentType: String,
        onProgress: ((Int) -> Unit)? = null
    ): String {
        asegurarConfigurado()
        val cleanPath = storagePath.trimStart('/')
        val url = "${config.baseUrl}/storage/v1/object/${config.bucket}/$cleanPath"
        onProgress?.invoke(15)
        ejecutarAutenticado("storage/$cleanPath", OperationType.STORAGE) { token ->
            Request.Builder()
                .url(url)
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer $token")
                .header("x-upsert", "true")
                .post(file.asRequestBody(contentType.toMediaType()))
                .build()
        }
        onProgress?.invoke(100)
        return config.publicStorageUrl(cleanPath)
    }

    // -----------------------------------------------------------------
    // Internals (HTTP + Auth Retry)
    // -----------------------------------------------------------------

    suspend fun getRawRest(pathAndQuery: String): String {
        return ejecutarAutenticado("rest/v1/$pathAndQuery", OperationType.LIST) { token ->
            Request.Builder()
                .url("${config.baseUrl}/rest/v1/$pathAndQuery")
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
        }
    }

    suspend fun postRestRaw(path: String, jsonBody: String, prefer: String): String {
        return ejecutarAutenticado("rest/v1/$path", OperationType.WRITE) { token ->
            Request.Builder()
                .url("${config.baseUrl}/rest/v1/$path")
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer $token")
                .header("Prefer", prefer)
                .post(jsonBody.toRequestBody(jsonMediaType))
                .build()
        }
    }

    suspend fun patchRestRaw(path: String, jsonBody: String): String {
        return ejecutarAutenticado("rest/v1/$path", OperationType.UPDATE) { token ->
            Request.Builder()
                .url("${config.baseUrl}/rest/v1/$path")
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer $token")
                .header("Prefer", "return=minimal")
                .patch(jsonBody.toRequestBody(jsonMediaType))
                .build()
        }
    }

    suspend fun deleteRestRaw(path: String): String {
        return ejecutarAutenticado("rest/v1/$path", OperationType.DELETE) { token ->
            Request.Builder()
                .url("${config.baseUrl}/rest/v1/$path")
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
        }
    }

    suspend fun postRpcRaw(functionName: String, jsonBody: String): String {
        return ejecutarAutenticado("rest/v1/rpc/$functionName", OperationType.RPC) { token ->
            Request.Builder()
                .url("${config.baseUrl}/rest/v1/rpc/$functionName")
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer $token")
                .post(jsonBody.toRequestBody(jsonMediaType))
                .build()
        }
    }

    private suspend fun ejecutarAutenticado(
        pathDiagnostico: String,
        opType: OperationType,
        buildRequest: (String) -> Request
    ): String {
        val session = obtenerAccesoValido()
        val firstResp = withContext(Dispatchers.IO) {
            httpClient.newCall(buildRequest(session.accessToken)).awaitResponse()
        }
        firstResp.use { resp ->
            val body = resp.body?.string().orEmpty()
            if (resp.isSuccessful) return body

            if (resp.code == 401 && session.refreshToken.isNotBlank()) {
                val refreshed = refreshMutex.withLock {
                    // Otra petición pudo renovar mientras esta esperaba el Mutex.
                    // Reutilizar la sesión nueva evita consumir dos veces el refresh token.
                    val current = sessionStore.awaitLoaded()
                    if (
                        current != null &&
                        current.accessToken != session.accessToken &&
                        !current.estaPorExpirar()
                    ) {
                        current
                    } else {
                        forzarRefresh(current?.refreshToken?.takeIf { it.isNotBlank() }
                            ?: session.refreshToken)
                    }
                }
                if (refreshed != null) {
                    val retryResp = withContext(Dispatchers.IO) {
                        httpClient.newCall(buildRequest(refreshed.accessToken)).awaitResponse()
                    }
                    retryResp.use { second ->
                        val secondBody = second.body?.string().orEmpty()
                        if (second.isSuccessful) return secondBody
                        val mapped = SupabaseErrorMapper.desdeRespuestaHttp(second.code, secondBody)
                        logSupabaseError(mapped, opType, pathDiagnostico, refreshed.userId)
                        throw mapped
                    }
                }
            }

            val mapped = SupabaseErrorMapper.desdeRespuestaHttp(resp.code, body)
            logSupabaseError(mapped, opType, pathDiagnostico, session.userId)
            throw mapped
        }
    }

    private suspend fun forzarRefresh(refreshToken: String): SupabaseAuthSession {
        verificarCooldownRefresh()
        val payload = json.encodeToString(
            GoTrueRefreshRequest.serializer(),
            GoTrueRefreshRequest(refreshToken = refreshToken)
        )
        val request = Request.Builder()
            .url("${config.baseUrl}/auth/v1/token?grant_type=refresh_token")
            .header("apikey", config.anonKey)
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        val raw = try {
            ejecutarSinAuthRetry(request)
        } catch (e: DeptBoardException.AutenticacionRequerida) {
            sessionStore.clearSession()
            throw e
        } catch (e: DeptBoardException.ErrorRemoto) {
            registrarFalloRefresh(e)
            throw e
        }
        val dto = json.decodeFromString(GoTrueSessionResponse.serializer(), raw)
        if (dto.accessToken.isBlank() || dto.user?.id.isNullOrBlank()) {
            sessionStore.clearSession()
            throw DeptBoardException.AutenticacionRequerida()
        }
        return dto.toAuthSession().also {
            sessionStore.saveSession(it)
            limpiarCooldownRefresh()
        }
    }

    /**
     * Debe llamarse siempre con refreshMutex adquirido. Un 429 abre una ventana
     * de enfriamiento compartida para que las corrutinas en espera no vuelvan a
     * golpear GoTrue de inmediato.
     */
    private fun verificarCooldownRefresh() {
        if (System.currentTimeMillis() < refreshBlockedUntilMillis) {
            throw refreshRateLimitError
                ?: DeptBoardException.ErrorRemoto(
                    429,
                    "rate_limit",
                    "Supabase Auth limitó temporalmente las renovaciones. Reintenta más tarde."
                )
        }
    }

    private fun registrarFalloRefresh(error: DeptBoardException.ErrorRemoto) {
        if (error.statusCode != 429) return
        refreshRateLimitError = error
        refreshBlockedUntilMillis = System.currentTimeMillis() + refreshBackoffMillis
        refreshBackoffMillis = (refreshBackoffMillis * 2L).coerceAtMost(60_000L)
    }

    private fun limpiarCooldownRefresh() {
        refreshBlockedUntilMillis = 0L
        refreshBackoffMillis = 5_000L
        refreshRateLimitError = null
    }

    private suspend fun ejecutarSinAuthRetry(request: Request): String {
        val resp = withContext(Dispatchers.IO) {
            httpClient.newCall(request).awaitResponse()
        }
        return resp.use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                throw SupabaseErrorMapper.desdeRespuestaHttp(r.code, body)
            }
            body
        }
    }

    private fun asegurarConfigurado() {
        if (!config.estaConfigurado) {
            throw DeptBoardException.ServidorNoConfigurado()
        }
    }

    private fun GoTrueSessionResponse.toAuthSession(): SupabaseAuthSession {
        val nowSec = System.currentTimeMillis() / 1000L
        // GoTrue entrega expires_at como timestamp Unix, pero algunas respuestas o
        // sesiones antiguas pueden traerlo vencido. En ese caso expires_in es la
        // referencia relativa más fiable y evita renovar inmediatamente tras login.
        val expSec = expiresAt
            ?.takeIf { it > nowSec + 60L }
            ?: (nowSec + (expiresIn.takeIf { it > 0L } ?: 3600L))
        return SupabaseAuthSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            userId = user?.id.orEmpty(),
            email = user?.email,
            expiresAtEpochSec = expSec
        )
    }

    fun encodeQuery(raw: String): String = URLEncoder.encode(raw, "UTF-8")

    private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response)
            }
        })
    }
}
