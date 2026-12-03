package com.example.domain.usecase

import com.example.core.Constantes
import com.example.domain.model.Invitacion
import com.example.domain.model.RolUsuario
import com.example.domain.repository.AdminRepository
import com.example.domain.repository.ChatRepository
import javax.inject.Inject

class EnviarMensajeChatUseCase @Inject constructor(
    private val chatRepository: ChatRepository
) {
    suspend operator fun invoke(chatId: String, texto: String): Result<Unit> {
        val limpio = texto.trim()
        if (limpio.isEmpty()) {
            return Result.failure(IllegalArgumentException("Escribe un mensaje antes de enviar"))
        }
        if (limpio.length > Constantes.MAX_MENSAJE_LENGTH) {
            return Result.failure(
                IllegalArgumentException("El mensaje supera los ${Constantes.MAX_MENSAJE_LENGTH} caracteres")
            )
        }
        return chatRepository.enviarMensajeTexto(chatId, limpio)
    }
}

class GenerarInvitacionUseCase @Inject constructor(
    private val adminRepository: AdminRepository
) {
    suspend operator fun invoke(rolAsignado: RolUsuario): Result<Invitacion> {
        return adminRepository.generarInvitacion(rolAsignado)
    }
}
