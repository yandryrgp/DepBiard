package com.example.core

import android.util.Log
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Excepciones de dominio para representar reglas de negocio y errores de servidor de DeptBoard.
 */
sealed class DeptBoardException(message: String) : Exception(message) {
    class CuentaDesactivada : DeptBoardException("Tu cuenta está desactivada. Contacta con un administrador.")
    class InvitacionInvalida(razon: String) : DeptBoardException(razon)
    class UsernameOcupado : DeptBoardException("Ese nombre de usuario ya está en uso.")
    class SinPermiso(detalle: String = "No tienes permisos para realizar esta acción.") : DeptBoardException(detalle)
    class ArchivoInvalido(detalle: String) : DeptBoardException(detalle)
    class ServidorNoConfigurado(
        detalle: String = "Configura SUPABASE_URL y SUPABASE_ANON_KEY en Secrets para sincronizar con tu servidor."
    ) : DeptBoardException(detalle)
    class AutenticacionRequerida(
        detalle: String = "Vincula o inicia sesión en Supabase para sincronizar."
    ) : DeptBoardException(detalle)
    class CredencialesInvalidas : DeptBoardException("Usuario o contraseña incorrectos")
    class ErrorRemoto(
        val statusCode: Int,
        val errorCode: String? = null,
        detalle: String
    ) : DeptBoardException(detalle)
}

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
    RPC("rpc"),
    STORAGE("storage"),
    AUTH("auth")
}

private val errorLogTimestamps = java.util.concurrent.ConcurrentHashMap<String, Long>()

/**
 * Registra errores remotos de Supabase en formato JSON estructurado para diagnóstico
 * sin exponer credenciales ni tokens. Aplica deduplicación para no saturar el logcat
 * con errores idénticos en sondeos periódicos.
 */
fun logSupabaseError(
    exception: Throwable,
    operationType: OperationType,
    path: String?,
    userId: String? = null
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it !is CancellationException } ?: exception
    val errMsg = rootError.message ?: rootError.toString()
    val jsonString = JSONObject().apply {
        put("error", errMsg)
        put("operationType", operationType.value)
        put("path", path ?: "")
        put("userId", userId ?: "")
    }.toString()

    val key = "${operationType.value}:${path.orEmpty()}:${errMsg.take(60)}"
    val now = System.currentTimeMillis()
    val last = errorLogTimestamps[key] ?: 0L
    if (now - last >= 60_000L) {
        errorLogTimestamps[key] = now
        Log.e("SupabaseError", "Supabase Error: $jsonString")
    } else {
        Log.d("SupabaseError", "Supabase Error (repetido): $jsonString")
    }
    return jsonString
}

/**
 * Traduce cualquier excepción de Supabase (GoTrue, PostgREST, Storage), red o dominio
 * a mensajes claros y seguros en español.
 */
object SupabaseErrorMapper {

    fun mapearError(throwable: Throwable): String {
        val root = generateSequence(throwable) { it.cause }
            .firstOrNull {
                it is DeptBoardException ||
                    it is IOException
            } ?: throwable

        return when (root) {
            is DeptBoardException -> root.message ?: "Error en la operación"

            is UnknownHostException,
            is ConnectException ->
                "No se pudo conectar con el servidor Supabase. Verifica tu red y la URL del servidor."

            is SocketTimeoutException ->
                "Tiempo de espera agotado al conectar con el servidor Supabase."

            is IOException ->
                "Error de conexión con el servidor. Verifica tu red e inténtalo de nuevo."

            else -> root.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Ha ocurrido un error inesperado. Inténtalo de nuevo."
        }
    }

    fun desdeRespuestaHttp(statusCode: Int, rawBody: String): DeptBoardException {
        val parsed = runCatching { JSONObject(rawBody) }.getOrNull()
        val msg = listOf(
            parsed?.optString("msg"),
            parsed?.optString("message"),
            parsed?.optString("error_description"),
            parsed?.optString("error"),
            parsed?.optString("hint")
        ).firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()

        val code = listOf(
            parsed?.optString("error_code"),
            parsed?.optString("code"),
            parsed?.optString("error")
        ).firstOrNull { !it.isNullOrBlank() }?.trim()

        val upperMsg = msg.uppercase()

        return when {
            upperMsg.contains("INVITACION_INVALIDA") ->
                DeptBoardException.InvitacionInvalida("Código de invitación inválido o ya utilizado.")
            upperMsg.contains("USERNAME_EN_USO") || upperMsg.contains("USER_ALREADY_EXISTS") ||
                code == "user_already_exists" || upperMsg.contains("ALREADY BEEN REGISTERED") ->
                DeptBoardException.UsernameOcupado()
            upperMsg.contains("USERNAME_INVALIDO") ->
                DeptBoardException.ErrorRemoto(statusCode, code, "El nombre de usuario no cumple el formato permitido.")
            upperMsg.contains("ADMIN_YA_EXISTE") ->
                DeptBoardException.SinPermiso("Ya existe un administrador registrado en el servidor.")
            upperMsg.contains("AUTENTICACION_REQUERIDA") || statusCode == 401 ->
                DeptBoardException.AutenticacionRequerida()
            upperMsg.contains("ROW-LEVEL SECURITY") || code == "42501" ->
                DeptBoardException.SinPermiso(
                    "Permiso denegado en Supabase (RLS): asegúrate de haber ejecutado supabase/schema.sql y vinculado tu usuario. ($msg)"
                )
            upperMsg.contains("SIN_PERMISO") ->
                DeptBoardException.SinPermiso()
            statusCode == 403 ->
                DeptBoardException.SinPermiso(
                    "Acceso denegado por Supabase (HTTP 403). ${msg.ifBlank { "Verifica supabase/schema.sql y que tu cuenta esté vinculada." }}"
                )
            code == "invalid_credentials" ||
                upperMsg.contains("INVALID LOGIN CREDENTIALS") ->
                DeptBoardException.CredencialesInvalidas()
            code == "weak_password" || upperMsg.contains("PASSWORD SHOULD BE AT LEAST") ->
                DeptBoardException.ErrorRemoto(statusCode, code, "La contraseña debe tener al menos 6 caracteres.")
            upperMsg.contains("EMAIL NOT CONFIRMED") ->
                DeptBoardException.ErrorRemoto(
                    statusCode,
                    code,
                    "Tu proyecto Supabase requiere confirmación por correo. Desactiva 'Confirm email' en Authentication → Providers → Email."
                )
            upperMsg.contains("DOES NOT EXIST") ||
                upperMsg.contains("COULD NOT FIND THE TABLE") ||
                upperMsg.contains("COULD NOT FIND THE FUNCTION") ||
                upperMsg.contains("BUCKET NOT FOUND") ->
                DeptBoardException.ErrorRemoto(
                    statusCode,
                    code,
                    "Falta crear tablas, funciones o el bucket en Supabase: ejecuta supabase/schema.sql en el SQL Editor. ($msg)"
                )
            statusCode == 404 ->
                DeptBoardException.ErrorRemoto(statusCode, code, "Recurso o función no encontrado en Supabase ($msg).")
            statusCode == 409 ->
                DeptBoardException.ErrorRemoto(statusCode, code, "Conflicto de datos en el servidor.")
            statusCode >= 500 ->
                DeptBoardException.ErrorRemoto(statusCode, code, "El servidor Supabase no está disponible temporalmente ($statusCode).")
            else ->
                DeptBoardException.ErrorRemoto(
                    statusCode,
                    code,
                    msg.ifBlank { "Error del servidor Supabase (HTTP $statusCode)." }
                )
        }
    }
}
