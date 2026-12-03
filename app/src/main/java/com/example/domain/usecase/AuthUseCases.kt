package com.example.domain.usecase

import com.example.core.DeptBoardException
import com.example.core.ValidationResult
import com.example.core.Validators
import com.example.domain.model.Usuario
import com.example.domain.repository.AuthRepository
import com.example.domain.repository.UsuarioRepository
import javax.inject.Inject

/**
 * Inicia sesión validando formato local de credenciales, autenticando con correo sintético
 * y comprobando que la cuenta no esté desactivada.
 */
class IniciarSesionUseCase @Inject constructor(
    private val authRepository: AuthRepository,
    private val usuarioRepository: UsuarioRepository
) {
    suspend operator fun invoke(username: String, password: String): Result<Usuario> {
        val usernameNorm = username.trim().lowercase()
        val valUser = Validators.validarUsername(usernameNorm)
        if (valUser is ValidationResult.Invalido) {
            return Result.failure(IllegalArgumentException(valUser.mensaje))
        }
        val valPass = Validators.validarPassword(password)
        if (valPass is ValidationResult.Invalido) {
            return Result.failure(IllegalArgumentException(valPass.mensaje))
        }

        val resultado = authRepository.iniciarSesion(usernameNorm, password)
        if (resultado.isSuccess) {
            val usuario = resultado.getOrNull()
            if (usuario == null || !usuario.activo) {
                authRepository.cerrarSesion()
                return Result.failure(DeptBoardException.CuentaDesactivada())
            }
            usuarioRepository.sincronizarTokenFcm(usuario.uid)
        }
        return resultado
    }
}

/**
 * Registra un nuevo usuario mediante código de invitación cerrado y transacción atómica.
 */
class RegistrarConInvitacionUseCase @Inject constructor(
    private val authRepository: AuthRepository,
    private val usuarioRepository: UsuarioRepository
) {
    suspend operator fun invoke(
        username: String,
        password: String,
        codigoInvitacion: String
    ): Result<Usuario> {
        val usernameNorm = username.trim().lowercase()
        val codigoNorm = codigoInvitacion.trim().uppercase()

        val valUser = Validators.validarUsername(usernameNorm)
        if (valUser is ValidationResult.Invalido) {
            return Result.failure(IllegalArgumentException(valUser.mensaje))
        }
        val valPass = Validators.validarPassword(password)
        if (valPass is ValidationResult.Invalido) {
            return Result.failure(IllegalArgumentException(valPass.mensaje))
        }
        val valCode = Validators.validarCodigoInvitacion(codigoNorm)
        if (valCode is ValidationResult.Invalido) {
            return Result.failure(IllegalArgumentException(valCode.mensaje))
        }

        val resultado = authRepository.registrarConInvitacion(
            username = usernameNorm,
            password = password,
            codigoInvitacion = codigoNorm
        )
        if (resultado.isSuccess) {
            val usuario = resultado.getOrNull()
            if (usuario != null) {
                usuarioRepository.sincronizarTokenFcm(usuario.uid)
            }
        }
        return resultado
    }
}

/**
 * Verifica al arrancar si hay sesión activa en Firebase Auth y si el usuario sigue activo en Firestore.
 */
class VerificarSesionActivaUseCase @Inject constructor(
    private val authRepository: AuthRepository,
    private val usuarioRepository: UsuarioRepository
) {
    suspend operator fun invoke(): Result<Usuario?> {
        val resultado = authRepository.verificarUsuarioActivo()
        val usuario = resultado.getOrNull()
        if (usuario != null && usuario.activo) {
            usuarioRepository.sincronizarTokenFcm(usuario.uid)
        }
        return resultado
    }
}
