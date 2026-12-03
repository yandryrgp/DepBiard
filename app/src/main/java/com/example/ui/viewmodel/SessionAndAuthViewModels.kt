package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.NetworkMonitor
import com.example.core.SupabaseDiagnostics
import com.example.core.SupabaseErrorMapper
import com.example.core.SyncManager
import com.example.core.ValidationResult
import com.example.core.Validators
import com.example.domain.model.SupabaseConfigStatus
import com.example.domain.model.SyncDiagnosticEntry
import com.example.domain.model.SyncStateSummary
import com.example.domain.model.Usuario
import com.example.domain.repository.AuthRepository
import com.example.domain.repository.UsuarioRepository
import com.example.domain.usecase.IniciarSesionUseCase
import com.example.domain.usecase.RegistrarConInvitacionUseCase
import com.example.domain.usecase.VerificarSesionActivaUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface EstadoSesionGlobal {
    data object Cargando : EstadoSesionGlobal
    data object NoAutenticado : EstadoSesionGlobal
    data class Desactivado(val mensaje: String) : EstadoSesionGlobal
    data class Autenticado(val usuario: Usuario) : EstadoSesionGlobal
}

@HiltViewModel
class SessionViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val usuarioRepository: UsuarioRepository,
    private val syncManager: SyncManager,
    private val supabaseDiagnostics: SupabaseDiagnostics,
    networkMonitor: NetworkMonitor
) : ViewModel() {

    val estaConectado: StateFlow<Boolean> = networkMonitor.isConnected
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val syncSummary: StateFlow<SyncStateSummary> = syncManager.syncSummary
    val logsDiagnostico: StateFlow<List<SyncDiagnosticEntry>> = syncManager.logsDiagnostico

    private val _avisoDesactivacion = MutableStateFlow<String?>(null)
    val avisoDesactivacion: StateFlow<String?> = _avisoDesactivacion.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val usuarioActual: StateFlow<Usuario?> = authRepository.observarUidSesion()
        .flatMapLatest { uid ->
            if (uid.isNullOrBlank()) {
                flowOf(null)
            } else {
                usuarioRepository.observarUsuarioActual(uid)
                    .catch { emit(null) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    init {
        viewModelScope.launch {
            usuarioActual.collect { usuario ->
                if (usuario != null && !usuario.activo && authRepository.obtenerUidActual() != null) {
                    _avisoDesactivacion.value = "Tu cuenta ha sido desactivada por un administrador."
                    authRepository.cerrarSesion()
                }
            }
        }
    }

    fun obtenerConfigStatus(): SupabaseConfigStatus = supabaseDiagnostics.obtenerEstadoConfiguracion()

    fun sincronizarAhora() {
        viewModelScope.launch {
            syncManager.sincronizarAhora()
        }
    }

    fun reintentarFallidos() {
        viewModelScope.launch {
            syncManager.reintentarFallidos()
        }
    }

    fun limpiarAvisoDesactivacion() {
        _avisoDesactivacion.value = null
    }
}

sealed interface SplashDestino {
    data object Cargando : SplashDestino
    data object IrALogin : SplashDestino
    data object IrAHome : SplashDestino
}

@HiltViewModel
class SplashViewModel @Inject constructor(
    private val verificarSesionActivaUseCase: VerificarSesionActivaUseCase
) : ViewModel() {

    private val _destino = MutableStateFlow<SplashDestino>(SplashDestino.Cargando)
    val destino: StateFlow<SplashDestino> = _destino.asStateFlow()

    private val _mensajeAviso = MutableStateFlow<String?>(null)
    val mensajeAviso: StateFlow<String?> = _mensajeAviso.asStateFlow()

    init {
        verificar()
    }

    fun verificar() {
        viewModelScope.launch {
            _destino.value = SplashDestino.Cargando
            val res = verificarSesionActivaUseCase()
            res.onSuccess { usuario ->
                _destino.value = if (usuario != null && usuario.activo) {
                    SplashDestino.IrAHome
                } else {
                    SplashDestino.IrALogin
                }
            }.onFailure { error ->
                _mensajeAviso.value = SupabaseErrorMapper.mapearError(error)
                _destino.value = SplashDestino.IrALogin
            }
        }
    }
}

data class LoginUiState(
    val username: String = "",
    val password: String = "",
    val passwordVisible: Boolean = false,
    val errorUsername: String? = null,
    val errorPassword: String? = null,
    val errorGeneral: String? = null,
    val cargando: Boolean = false,
    val loginExitoso: Boolean = false
)

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val iniciarSesionUseCase: IniciarSesionUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun onUsernameChange(valor: String) {
        _uiState.update {
            it.copy(username = valor, errorUsername = null, errorGeneral = null)
        }
    }

    fun onPasswordChange(valor: String) {
        _uiState.update {
            it.copy(password = valor, errorPassword = null, errorGeneral = null)
        }
    }

    fun togglePasswordVisible() {
        _uiState.update { it.copy(passwordVisible = !it.passwordVisible) }
    }

    fun iniciarSesion() {
        val estadoActual = _uiState.value
        val usernameLimpio = estadoActual.username.trim().lowercase()
        val valUser = Validators.validarUsername(usernameLimpio)
        val valPass = Validators.validarPassword(estadoActual.password)

        if (!valUser.esValido || !valPass.esValido) {
            _uiState.update {
                it.copy(
                    errorUsername = (valUser as? ValidationResult.Invalido)?.mensaje,
                    errorPassword = (valPass as? ValidationResult.Invalido)?.mensaje
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(cargando = true, errorGeneral = null) }
            val res = iniciarSesionUseCase(usernameLimpio, estadoActual.password)
            res.onSuccess {
                _uiState.update { it.copy(cargando = false, loginExitoso = true) }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        cargando = false,
                        errorGeneral = SupabaseErrorMapper.mapearError(error)
                    )
                }
            }
        }
    }
}

data class RegistroUiState(
    val username: String = "",
    val password: String = "",
    val codigoInvitacion: String = "",
    val passwordVisible: Boolean = false,
    val errorUsername: String? = null,
    val errorPassword: String? = null,
    val errorCodigo: String? = null,
    val errorGeneral: String? = null,
    val cargando: Boolean = false,
    val registroExitoso: Boolean = false
)

@HiltViewModel
class RegistroViewModel @Inject constructor(
    private val registrarConInvitacionUseCase: RegistrarConInvitacionUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(RegistroUiState())
    val uiState: StateFlow<RegistroUiState> = _uiState.asStateFlow()

    fun onUsernameChange(valor: String) {
        _uiState.update { it.copy(username = valor, errorUsername = null, errorGeneral = null) }
    }

    fun onPasswordChange(valor: String) {
        _uiState.update { it.copy(password = valor, errorPassword = null, errorGeneral = null) }
    }

    fun onCodigoChange(valor: String) {
        _uiState.update { it.copy(codigoInvitacion = valor, errorCodigo = null, errorGeneral = null) }
    }

    fun togglePasswordVisible() {
        _uiState.update { it.copy(passwordVisible = !it.passwordVisible) }
    }

    fun registrar() {
        val estado = _uiState.value
        val usernameLimpio = estado.username.trim().lowercase()
        val codigoLimpio = estado.codigoInvitacion.trim().uppercase()
        val valUser = Validators.validarUsername(usernameLimpio)
        val valPass = Validators.validarPassword(estado.password)
        val valCode = Validators.validarCodigoInvitacion(codigoLimpio)

        if (!valUser.esValido || !valPass.esValido || !valCode.esValido) {
            _uiState.update {
                it.copy(
                    errorUsername = (valUser as? ValidationResult.Invalido)?.mensaje,
                    errorPassword = (valPass as? ValidationResult.Invalido)?.mensaje,
                    errorCodigo = (valCode as? ValidationResult.Invalido)?.mensaje
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(cargando = true, errorGeneral = null) }
            val res = registrarConInvitacionUseCase(
                username = usernameLimpio,
                password = estado.password,
                codigoInvitacion = codigoLimpio
            )
            res.onSuccess {
                _uiState.update { it.copy(cargando = false, registroExitoso = true) }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        cargando = false,
                        errorGeneral = SupabaseErrorMapper.mapearError(error)
                    )
                }
            }
        }
    }
}
