package com.example.core

import android.util.Log
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.storage.StorageException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

/**
 * Excepciones de dominio para representar reglas de negocio de DeptBoard con mensajes claros.
 */
sealed class DeptBoardException(message: String) : Exception(message) {
    class CuentaDesactivada : DeptBoardException("Tu cuenta está desactivada. Contacta con un administrador.")
    class InvitacionInvalida(razon: String) : DeptBoardException(razon)
    class UsernameOcupado : DeptBoardException("Ese nombre de usuario ya está en uso.")
    class SinPermiso(detalle: String = "No tienes permisos para realizar esta acción.") : DeptBoardException(detalle)
    class ArchivoInvalido(detalle: String) : DeptBoardException(detalle)
}

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

/**
 * Registra errores de Firestore en formato JSON estructurado para diagnóstico sin exponer datos internos en UI.
 */
fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?,
    auth: FirebaseAuth? = runCatching { FirebaseAuth.getInstance() }.getOrNull()
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = auth?.currentUser
    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

/**
 * Traduce cualquier excepción de Firebase o de dominio a mensajes amigables en español.
 */
object FirebaseErrorMapper {

    fun mapearError(throwable: Throwable): String {
        val root = generateSequence(throwable) { it.cause }
            .firstOrNull {
                it is DeptBoardException ||
                    it is FirebaseAuthException ||
                    it is FirebaseFirestoreException ||
                    it is StorageException ||
                    it is FirebaseNetworkException
            } ?: throwable

        return when (root) {
            is DeptBoardException -> root.message ?: "Error en la operación"

            is FirebaseAuthUserCollisionException ->
                "Ese nombre de usuario ya está registrado."

            is FirebaseAuthWeakPasswordException ->
                "La contraseña es demasiado débil. Usa al menos 6 caracteres."

            is FirebaseAuthInvalidCredentialsException,
            is FirebaseAuthInvalidUserException ->
                "Usuario o contraseña incorrectos"

            is FirebaseAuthRecentLoginRequiredException ->
                "Por seguridad, vuelve a iniciar sesión antes de cambiar tu contraseña."

            is FirebaseAuthException -> when (root.errorCode) {
                "ERROR_TOO_MANY_REQUESTS" ->
                    "Demasiados intentos seguidos. Espera unos minutos e inténtalo de nuevo."
                "ERROR_OPERATION_NOT_ALLOWED" ->
                    "El acceso por usuario/contraseña no está habilitado en Firebase Console."
                "ERROR_NETWORK_REQUEST_FAILED" ->
                    "Sin conexión a internet. Verifica tu red e inténtalo de nuevo."
                else -> "Error de autenticación (${root.errorCode}). Inténtalo de nuevo."
            }

            is FirebaseNetworkException ->
                "Sin conexión a internet. Verifica tu red e inténtalo de nuevo."

            is FirebaseFirestoreException -> when (root.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "No tienes permisos para acceder o modificar este recurso."
                FirebaseFirestoreException.Code.UNAVAILABLE ->
                    "Servicio temporalmente no disponible. Comprueba tu conexión."
                FirebaseFirestoreException.Code.NOT_FOUND ->
                    "El elemento solicitado ya no existe."
                FirebaseFirestoreException.Code.ABORTED ->
                    "Conflicto de escritura simultánea. Vuelve a intentarlo."
                FirebaseFirestoreException.Code.FAILED_PRECONDITION ->
                    "Falta un índice o condición previa en la base de datos."
                else -> "Error al sincronizar con la base de datos. Inténtalo de nuevo."
            }

            is StorageException -> when (root.errorCode) {
                StorageException.ERROR_NOT_AUTHORIZED ->
                    "No tienes permisos para subir o descargar este archivo."
                StorageException.ERROR_OBJECT_NOT_FOUND ->
                    "El archivo no se encontró en el almacenamiento."
                StorageException.ERROR_RETRY_LIMIT_EXCEEDED ->
                    "Se agotó el tiempo de espera al subir el archivo. Revisa tu conexión."
                StorageException.ERROR_CANCELED ->
                    "Subida de archivo cancelada."
                else -> "Error al procesar el archivo en almacenamiento."
            }

            else -> root.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Ha ocurrido un error inesperado. Inténtalo de nuevo."
        }
    }
}
