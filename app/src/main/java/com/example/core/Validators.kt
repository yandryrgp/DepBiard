package com.example.core

/**
 * Resultado de validación reutilizable en capa domain, UI y tests unitarios.
 */
sealed class ValidationResult {
    data object Valido : ValidationResult()
    data class Invalido(val mensaje: String) : ValidationResult()

    val esValido: Boolean
        get() = this is Valido
}

/**
 * Validadores puros en Kotlin sin dependencias de Android para facilitar pruebas unitarias.
 */
object Validators {

    fun validarUsername(username: String): ValidationResult {
        val limpio = username.trim()
        return when {
            limpio.isEmpty() -> ValidationResult.Invalido("Introduce tu nombre de usuario")
            limpio.length < 3 -> ValidationResult.Invalido("El usuario debe tener al menos 3 caracteres")
            limpio.length > 20 -> ValidationResult.Invalido("El usuario no puede superar 20 caracteres")
            !Constantes.USERNAME_REGEX.matches(limpio) ->
                ValidationResult.Invalido("Usa solo minúsculas, números y guion bajo (_)")
            else -> ValidationResult.Valido
        }
    }

    fun validarPassword(password: String): ValidationResult {
        return when {
            password.isEmpty() -> ValidationResult.Invalido("Introduce una contraseña")
            password.length < Constantes.PASSWORD_MIN_LENGTH ->
                ValidationResult.Invalido("La contraseña debe tener al menos ${Constantes.PASSWORD_MIN_LENGTH} caracteres")
            else -> ValidationResult.Valido
        }
    }

    fun validarCodigoInvitacion(codigo: String): ValidationResult {
        val limpio = codigo.trim()
        return when {
            limpio.isEmpty() -> ValidationResult.Invalido("Introduce el código de invitación")
            !Constantes.CODIGO_INVITACION_REGEX.matches(limpio) ->
                ValidationResult.Invalido("El formato del código de invitación no es válido")
            else -> ValidationResult.Valido
        }
    }

    fun validarTituloPublicacion(titulo: String): ValidationResult {
        val limpio = titulo.trim()
        return when {
            limpio.isEmpty() -> ValidationResult.Invalido("El título es obligatorio")
            limpio.length > Constantes.MAX_TITULO_LENGTH ->
                ValidationResult.Invalido("El título no puede superar ${Constantes.MAX_TITULO_LENGTH} caracteres")
            else -> ValidationResult.Valido
        }
    }

    fun validarTextoPublicacion(texto: String): ValidationResult {
        val limpio = texto.trim()
        return when {
            limpio.isEmpty() -> ValidationResult.Invalido("El contenido no puede estar vacío")
            limpio.length > Constantes.MAX_TEXTO_PUBLICACION ->
                ValidationResult.Invalido("El texto supera el límite de ${Constantes.MAX_TEXTO_PUBLICACION} caracteres")
            else -> ValidationResult.Valido
        }
    }

    fun validarUrl(url: String): ValidationResult {
        val limpio = url.trim()
        return when {
            limpio.isEmpty() -> ValidationResult.Invalido("Introduce un enlace válido")
            !(limpio.startsWith("https://", ignoreCase = true) ||
                limpio.startsWith("http://", ignoreCase = true)) ->
                ValidationResult.Invalido("El enlace debe empezar por https:// o http://")
            limpio.length > 500 -> ValidationResult.Invalido("El enlace es demasiado largo")
            else -> ValidationResult.Valido
        }
    }

    fun validarNombreVisible(nombre: String): ValidationResult {
        val limpio = nombre.trim()
        return if (limpio.length > Constantes.MAX_NOMBRE_VISIBLE) {
            ValidationResult.Invalido("El nombre visible no puede superar ${Constantes.MAX_NOMBRE_VISIBLE} caracteres")
        } else {
            ValidationResult.Valido
        }
    }

    fun validarComentario(texto: String): ValidationResult {
        val limpio = texto.trim()
        return when {
            limpio.isEmpty() -> ValidationResult.Invalido("El comentario no puede estar vacío")
            limpio.length > Constantes.MAX_COMENTARIO_LENGTH ->
                ValidationResult.Invalido("Máximo ${Constantes.MAX_COMENTARIO_LENGTH} caracteres")
            else -> ValidationResult.Valido
        }
    }
}
