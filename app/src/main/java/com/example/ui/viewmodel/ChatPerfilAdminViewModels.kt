package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.FirebaseErrorMapper
import com.example.core.ValidationResult
import com.example.core.Validators
import com.example.domain.model.Chat
import com.example.domain.model.EstadoSubida
import com.example.domain.model.Invitacion
import com.example.domain.model.MensajeChat
import com.example.domain.model.PerfilPublico
import com.example.domain.model.Publicacion
import com.example.domain.model.RolUsuario
import com.example.domain.model.Usuario
import com.example.domain.repository.AdminRepository
import com.example.domain.repository.AuthRepository
import com.example.domain.repository.ChatRepository
import com.example.domain.repository.MuroRepository
import com.example.domain.repository.StorageRepository
import com.example.domain.repository.UsuarioRepository
import com.example.domain.usecase.EnviarMensajeChatUseCase
import com.example.domain.usecase.GenerarInvitacionUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

sealed interface ChatListaUiState {
    data object Cargando : ChatListaUiState
    data object Vacio : ChatListaUiState
    data class Exito(val chats: List<Chat>) : ChatListaUiState
    data class Error(val mensaje: String) : ChatListaUiState
}

sealed interface MensajesUiState {
    data object Cargando : MensajesUiState
    data object Vacio : MensajesUiState
    data class Exito(val mensajes: List<MensajeChat>) : MensajesUiState
    data class Error(val mensaje: String) : MensajesUiState
}

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val chatRepository: ChatRepository,
    private val storageRepository: StorageRepository,
    private val enviarMensajeChatUseCase: EnviarMensajeChatUseCase,
    usuarioRepository: UsuarioRepository
) : ViewModel() {

    val perfiles: StateFlow<Map<String, PerfilPublico>> = usuarioRepository.observarPerfilesPublicos()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    @OptIn(ExperimentalCoroutinesApi::class)
    val chatsState: StateFlow<ChatListaUiState> = authRepository.observarUidSesion()
        .flatMapLatest { uid ->
            if (uid.isNullOrBlank()) {
                flowOf(ChatListaUiState.Vacio)
            } else {
                chatRepository.observarChats(uid)
                    .map<List<Chat>, ChatListaUiState> { lista ->
                        if (lista.isEmpty()) ChatListaUiState.Vacio else ChatListaUiState.Exito(lista)
                    }
                    .catch { error ->
                        if (error is CancellationException && error.cause == null) throw error
                        emit(ChatListaUiState.Error(FirebaseErrorMapper.mapearError(error)))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ChatListaUiState.Cargando)

    private val _chatActivoId = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val mensajesState: StateFlow<MensajesUiState> = _chatActivoId
        .flatMapLatest { chatId ->
            if (chatId.isNullOrBlank()) {
                flowOf(MensajesUiState.Cargando)
            } else {
                chatRepository.observarMensajes(chatId)
                    .map<List<MensajeChat>, MensajesUiState> { lista ->
                        if (lista.isEmpty()) MensajesUiState.Vacio else MensajesUiState.Exito(lista)
                    }
                    .catch { error ->
                        if (error is CancellationException && error.cause == null) throw error
                        emit(MensajesUiState.Error(FirebaseErrorMapper.mapearError(error)))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), MensajesUiState.Cargando)

    private val _textoMensaje = MutableStateFlow("")
    val textoMensaje: StateFlow<String> = _textoMensaje.asStateFlow()

    private val _progresoImagen = MutableStateFlow<Int?>(null)
    val progresoImagen: StateFlow<Int?> = _progresoImagen.asStateFlow()

    private val _errorMensaje = MutableStateFlow<String?>(null)
    val errorMensaje: StateFlow<String?> = _errorMensaje.asStateFlow()

    init {
        viewModelScope.launch {
            chatRepository.asegurarChatGeneral()
        }
    }

    fun abrirChat(chatId: String) {
        _chatActivoId.value = chatId
    }

    fun onTextoMensajeChange(texto: String) {
        _textoMensaje.value = texto
    }

    fun enviarTexto(chatId: String) {
        val texto = _textoMensaje.value
        viewModelScope.launch {
            val res = enviarMensajeChatUseCase(chatId, texto)
            res.onSuccess {
                _textoMensaje.value = ""
            }.onFailure { error ->
                _errorMensaje.value = FirebaseErrorMapper.mapearError(error)
            }
        }
    }

    fun enviarImagen(chatId: String, uri: Uri) {
        viewModelScope.launch {
            val mensajeId = UUID.randomUUID().toString().replace("-", "").take(20)
            var urlSubida: String? = null
            var errorSubida: String? = null

            storageRepository.subirImagenChat(chatId, mensajeId, uri).collect { estado ->
                when (estado) {
                    is EstadoSubida.EnProgreso -> _progresoImagen.value = estado.porcentaje
                    is EstadoSubida.Completada -> urlSubida = estado.urlDescarga
                    is EstadoSubida.Error -> errorSubida = estado.mensaje
                }
            }

            _progresoImagen.value = null
            if (errorSubida != null) {
                _errorMensaje.value = errorSubida
                return@launch
            }
            val url = urlSubida ?: return@launch
            chatRepository.enviarMensajeImagen(chatId, mensajeId, url).onFailure { error ->
                _errorMensaje.value = FirebaseErrorMapper.mapearError(error)
            }
        }
    }

    fun crearChatEquipo(nombre: String, miembrosUids: List<String>, onCreado: (String) -> Unit) {
        if (nombre.trim().length < 2) {
            _errorMensaje.value = "Introduce un nombre válido para el chat de equipo"
            return
        }
        viewModelScope.launch {
            chatRepository.crearChatEquipo(nombre, miembrosUids)
                .onSuccess { onCreado(it) }
                .onFailure { _errorMensaje.value = FirebaseErrorMapper.mapearError(it) }
        }
    }

    fun eliminarMensaje(chatId: String, mensajeId: String) {
        viewModelScope.launch {
            chatRepository.eliminarMensaje(chatId, mensajeId).onFailure { error ->
                _errorMensaje.value = FirebaseErrorMapper.mapearError(error)
            }
        }
    }

    fun limpiarError() {
        _errorMensaje.value = null
    }
}

data class PerfilUiState(
    val nombreVisibleEditado: String = "",
    val cargandoGuardado: Boolean = false,
    val progresoFoto: Int? = null,
    val mensajeExito: String? = null,
    val mensajeError: String? = null,
    val cambiandoPassword: Boolean = false
)

@HiltViewModel
class PerfilViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val usuarioRepository: UsuarioRepository,
    private val storageRepository: StorageRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(PerfilUiState())
    val uiState: StateFlow<PerfilUiState> = _uiState.asStateFlow()

    fun inicializarNombre(nombreActual: String?) {
        if (_uiState.value.nombreVisibleEditado.isEmpty() && !nombreActual.isNullOrEmpty()) {
            _uiState.update { it.copy(nombreVisibleEditado = nombreActual) }
        }
    }

    fun onNombreVisibleChange(valor: String) {
        _uiState.update { it.copy(nombreVisibleEditado = valor, mensajeError = null, mensajeExito = null) }
    }

    fun guardarNombreVisible(fotoActualUrl: String?) {
        val nombre = _uiState.value.nombreVisibleEditado
        val validacion = Validators.validarNombreVisible(nombre)
        if (validacion is ValidationResult.Invalido) {
            _uiState.update { it.copy(mensajeError = validacion.mensaje) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(cargandoGuardado = true, mensajeError = null, mensajeExito = null) }
            usuarioRepository.actualizarPerfil(nombre, fotoActualUrl)
                .onSuccess {
                    _uiState.update {
                        it.copy(cargandoGuardado = false, mensajeExito = "Perfil actualizado correctamente")
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(cargandoGuardado = false, mensajeError = FirebaseErrorMapper.mapearError(error))
                    }
                }
        }
    }

    fun subirFotoPerfil(uid: String, uri: Uri, nombreVisibleActual: String?) {
        viewModelScope.launch {
            var urlFinal: String? = null
            var errorSubida: String? = null
            storageRepository.subirFotoPerfil(uid, uri).collect { estado ->
                when (estado) {
                    is EstadoSubida.EnProgreso -> _uiState.update { it.copy(progresoFoto = estado.porcentaje) }
                    is EstadoSubida.Completada -> urlFinal = estado.urlDescarga
                    is EstadoSubida.Error -> errorSubida = estado.mensaje
                }
            }
            _uiState.update { it.copy(progresoFoto = null) }
            if (errorSubida != null) {
                _uiState.update { it.copy(mensajeError = errorSubida) }
                return@launch
            }
            usuarioRepository.actualizarPerfil(nombreVisibleActual, urlFinal)
                .onSuccess {
                    _uiState.update { it.copy(mensajeExito = "Foto de perfil actualizada") }
                }
                .onFailure { error ->
                    _uiState.update { it.copy(mensajeError = FirebaseErrorMapper.mapearError(error)) }
                }
        }
    }

    fun cambiarPassword(actual: String, nueva: String, onExito: () -> Unit) {
        val valNueva = Validators.validarPassword(nueva)
        if (valNueva is ValidationResult.Invalido) {
            _uiState.update { it.copy(mensajeError = valNueva.mensaje) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(cambiandoPassword = true, mensajeError = null) }
            authRepository.cambiarPassword(actual, nueva)
                .onSuccess {
                    _uiState.update {
                        it.copy(cambiandoPassword = false, mensajeExito = "Contraseña actualizada correctamente")
                    }
                    onExito()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(cambiandoPassword = false, mensajeError = FirebaseErrorMapper.mapearError(error))
                    }
                }
        }
    }

    fun cerrarSesion(onCerrado: () -> Unit) {
        viewModelScope.launch {
            authRepository.cerrarSesion()
            onCerrado()
        }
    }

    fun limpiarMensajes() {
        _uiState.update { it.copy(mensajeError = null, mensajeExito = null) }
    }
}

data class AdminFeedback(
    val mensaje: String? = null,
    val esError: Boolean = false
)

@HiltViewModel
class AdminViewModel @Inject constructor(
    private val adminRepository: AdminRepository,
    private val muroRepository: MuroRepository,
    private val generarInvitacionUseCase: GenerarInvitacionUseCase
) : ViewModel() {

    val usuarios: StateFlow<List<Usuario>> = adminRepository.observarTodosLosUsuarios()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val invitaciones: StateFlow<List<Invitacion>> = adminRepository.observarInvitaciones()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val publicaciones: StateFlow<List<Publicacion>> = muroRepository.observarPublicaciones(null)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _feedback = MutableStateFlow(AdminFeedback())
    val feedback: StateFlow<AdminFeedback> = _feedback.asStateFlow()

    fun cambiarRol(uid: String, nuevoRol: RolUsuario) {
        viewModelScope.launch {
            adminRepository.cambiarRolUsuario(uid, nuevoRol)
                .onSuccess { _feedback.value = AdminFeedback("Rol actualizado a ${nuevoRol.etiqueta}") }
                .onFailure { _feedback.value = AdminFeedback(FirebaseErrorMapper.mapearError(it), esError = true) }
        }
    }

    fun alternarActivo(uid: String, activoActual: Boolean) {
        viewModelScope.launch {
            adminRepository.cambiarEstadoActivo(uid, !activoActual)
                .onSuccess {
                    val texto = if (!activoActual) "Usuario activado" else "Usuario desactivado"
                    _feedback.value = AdminFeedback(texto)
                }
                .onFailure { _feedback.value = AdminFeedback(FirebaseErrorMapper.mapearError(it), esError = true) }
        }
    }

    fun generarInvitacion(rol: RolUsuario) {
        viewModelScope.launch {
            generarInvitacionUseCase(rol)
                .onSuccess { inv ->
                    _feedback.value = AdminFeedback("Código generado: ${inv.codigo}")
                }
                .onFailure { _feedback.value = AdminFeedback(FirebaseErrorMapper.mapearError(it), esError = true) }
        }
    }

    fun revocarInvitacion(codigo: String) {
        viewModelScope.launch {
            adminRepository.revocarInvitacion(codigo)
                .onSuccess { _feedback.value = AdminFeedback("Invitación eliminada") }
                .onFailure { _feedback.value = AdminFeedback(FirebaseErrorMapper.mapearError(it), esError = true) }
        }
    }

    fun eliminarPublicacion(publicacionId: String) {
        viewModelScope.launch {
            muroRepository.eliminarPublicacion(publicacionId)
                .onSuccess { _feedback.value = AdminFeedback("Publicación eliminada") }
                .onFailure { _feedback.value = AdminFeedback(FirebaseErrorMapper.mapearError(it), esError = true) }
        }
    }

    fun limpiarFeedback() {
        _feedback.value = AdminFeedback()
    }
}
