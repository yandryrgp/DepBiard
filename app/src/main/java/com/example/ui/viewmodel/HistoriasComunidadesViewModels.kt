package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.SupabaseErrorMapper
import com.example.domain.model.Chat
import com.example.domain.model.Comunidad
import com.example.domain.model.EstadoSubida
import com.example.domain.model.Historia
import com.example.domain.model.PerfilPublico
import com.example.domain.model.Usuario
import com.example.domain.repository.AuthRepository
import com.example.domain.repository.ChatRepository
import com.example.domain.repository.ComunidadRepository
import com.example.domain.repository.HistoriaRepository
import com.example.domain.repository.StorageRepository
import com.example.domain.repository.UsuarioRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class HistoriaGrupoAutor(
    val autorId: String,
    val autorNombre: String,
    val autorFotoUrl: String?,
    val esPropia: Boolean,
    val historias: List<Historia>,
    val tieneNoVistas: Boolean
) {
    val ultimaFechaMillis: Long
        get() = historias.maxOfOrNull { it.fechaMillis } ?: 0L
}

data class HistoriasUiState(
    val cargando: Boolean = true,
    val misHistorias: List<Historia> = emptyList(),
    val recientes: List<HistoriaGrupoAutor> = emptyList(),
    val vistas: List<HistoriaGrupoAutor> = emptyList(),
    val progresoSubida: Int? = null,
    val publicando: Boolean = false,
    val mensajeEvento: String? = null
)

@HiltViewModel
class HistoriasViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val usuarioRepository: UsuarioRepository,
    private val historiaRepository: HistoriaRepository,
    private val storageRepository: StorageRepository
) : ViewModel() {

    val perfiles: StateFlow<Map<String, PerfilPublico>> = usuarioRepository.observarPerfilesPublicos()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    private val _progresoSubida = MutableStateFlow<Int?>(null)
    private val _publicando = MutableStateFlow(false)
    private val _mensajeEvento = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val usuarioActualFlow = authRepository.observarUidSesion()
        .flatMapLatest { uid ->
            if (uid.isNullOrBlank()) flowOf<Usuario?>(null)
            else usuarioRepository.observarUsuarioActual(uid)
        }

    private val baseDataFlow = combine(
        usuarioActualFlow,
        perfiles,
        historiaRepository.observarHistorias()
            .catch { error ->
                if (error is CancellationException && error.cause == null) throw error
                emit(emptyList())
            }
    ) { usuario, mapaPerfiles, historias ->
        Triple(usuario, mapaPerfiles, historias)
    }

    val uiState: StateFlow<HistoriasUiState> = combine(
        baseDataFlow,
        _progresoSubida,
        _publicando,
        _mensajeEvento
    ) { (usuario, mapaPerfiles, historias), progreso, publicando, evento ->
        val propias = mutableListOf<Historia>()
        val porAutorOtros = linkedMapOf<String, MutableList<Historia>>()

        for (historia in historias.sortedBy { it.fechaMillis }) {
            if (usuario?.coincideConAutor(historia.autorId) == true) {
                propias += historia
            } else {
                porAutorOtros.getOrPut(historia.autorId) { mutableListOf() }.add(historia)
            }
        }

        val gruposOtros = porAutorOtros.map { (autorId, lista) ->
            val perfil = mapaPerfiles[autorId]
            val noVistas = lista.any { !it.fueVistaPor(usuario) }
            HistoriaGrupoAutor(
                autorId = autorId,
                autorNombre = perfil?.nombreParaMostrar ?: "Compañero",
                autorFotoUrl = perfil?.fotoUrl,
                esPropia = false,
                historias = lista.sortedBy { it.fechaMillis },
                tieneNoVistas = noVistas
            )
        }

        HistoriasUiState(
            cargando = false,
            misHistorias = propias.sortedBy { it.fechaMillis },
            recientes = gruposOtros.filter { it.tieneNoVistas }.sortedByDescending { it.ultimaFechaMillis },
            vistas = gruposOtros.filter { !it.tieneNoVistas }.sortedByDescending { it.ultimaFechaMillis },
            progresoSubida = progreso,
            publicando = publicando,
            mensajeEvento = evento
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), HistoriasUiState())

    fun publicarTexto(texto: String, colorFondoArgb: Long, onExito: () -> Unit) {
        if (texto.trim().isEmpty()) {
            _mensajeEvento.value = "Escribe algo antes de publicar tu estado"
            return
        }
        viewModelScope.launch {
            _publicando.value = true
            historiaRepository.publicarHistoriaTexto(texto, colorFondoArgb)
                .onSuccess {
                    _publicando.value = false
                    _mensajeEvento.value = "Estado publicado"
                    onExito()
                }
                .onFailure { err ->
                    _publicando.value = false
                    _mensajeEvento.value = SupabaseErrorMapper.mapearError(err)
                }
        }
    }

    fun publicarFoto(uri: Uri, pieFoto: String, onExito: () -> Unit) {
        viewModelScope.launch {
            _publicando.value = true
            val historiaId = "his_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            var urlSubida: String? = null
            var errorSubida: String? = null

            storageRepository.subirImagenHistoria(historiaId, uri).collect { estado ->
                when (estado) {
                    is EstadoSubida.EnProgreso -> _progresoSubida.value = estado.porcentaje
                    is EstadoSubida.Completada -> urlSubida = estado.urlDescarga
                    is EstadoSubida.Error -> errorSubida = estado.mensaje
                }
            }

            _progresoSubida.value = null
            if (errorSubida != null) {
                _publicando.value = false
                _mensajeEvento.value = errorSubida
                return@launch
            }
            val url = urlSubida
            if (url == null) {
                _publicando.value = false
                return@launch
            }
            historiaRepository.publicarHistoriaImagen(historiaId, url, pieFoto)
                .onSuccess {
                    _publicando.value = false
                    _mensajeEvento.value = "Estado con foto publicado"
                    onExito()
                }
                .onFailure { err ->
                    _publicando.value = false
                    _mensajeEvento.value = SupabaseErrorMapper.mapearError(err)
                }
        }
    }

    fun marcarVista(historiaId: String) {
        viewModelScope.launch {
            historiaRepository.marcarHistoriaVista(historiaId)
        }
    }

    fun eliminarHistoria(historiaId: String) {
        viewModelScope.launch {
            historiaRepository.eliminarHistoria(historiaId)
                .onSuccess { _mensajeEvento.value = "Estado eliminado" }
                .onFailure { _mensajeEvento.value = SupabaseErrorMapper.mapearError(it) }
        }
    }

    fun limpiarEvento() {
        _mensajeEvento.value = null
    }
}

data class ComunidadConCanales(
    val comunidad: Comunidad,
    val canalAvisos: Chat?,
    val grupos: List<Chat>
)

sealed interface ComunidadesUiState {
    data object Cargando : ComunidadesUiState
    data object Vacio : ComunidadesUiState
    data class Exito(val comunidades: List<ComunidadConCanales>) : ComunidadesUiState
    data class Error(val mensaje: String) : ComunidadesUiState
}

@HiltViewModel
class ComunidadesViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val usuarioRepository: UsuarioRepository,
    private val comunidadRepository: ComunidadRepository,
    private val chatRepository: ChatRepository
) : ViewModel() {

    val perfiles: StateFlow<Map<String, PerfilPublico>> = usuarioRepository.observarPerfilesPublicos()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    private val _creando = MutableStateFlow(false)
    val creando: StateFlow<Boolean> = _creando.asStateFlow()

    private val _mensajeEvento = MutableStateFlow<String?>(null)
    val mensajeEvento: StateFlow<String?> = _mensajeEvento.asStateFlow()

    init {
        viewModelScope.launch {
            comunidadRepository.asegurarComunidadDepartamento()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<ComunidadesUiState> = authRepository.observarUidSesion()
        .flatMapLatest { uid ->
            if (uid.isNullOrBlank()) {
                flowOf(ComunidadesUiState.Vacio)
            } else {
                combine(
                    comunidadRepository.observarComunidades(uid),
                    chatRepository.observarChats(uid)
                ) { comunidades, chats ->
                    if (comunidades.isEmpty()) {
                        ComunidadesUiState.Vacio
                    } else {
                        val chatsPorId = chats.associateBy { it.id }
                        val mapped = comunidades.map { com ->
                            val canalAvisos = chatsPorId[com.canalAvisosId]
                            val grupos = chats.filter { chat ->
                                chat.id != com.canalAvisosId &&
                                    (chat.comunidadId == com.id || chat.id in com.gruposIds)
                            }
                            ComunidadConCanales(
                                comunidad = com,
                                canalAvisos = canalAvisos,
                                grupos = grupos
                            )
                        }
                        ComunidadesUiState.Exito(mapped)
                    }
                }.catch { error ->
                    if (error is CancellationException && error.cause == null) throw error
                    emit(ComunidadesUiState.Error(SupabaseErrorMapper.mapearError(error)))
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ComunidadesUiState.Cargando)

    fun crearComunidad(
        nombre: String,
        descripcion: String,
        miembrosUids: List<String>,
        onCreada: (String) -> Unit
    ) {
        if (nombre.trim().length < 2) {
            _mensajeEvento.value = "Introduce un nombre válido para la comunidad"
            return
        }
        viewModelScope.launch {
            _creando.value = true
            comunidadRepository.crearComunidad(nombre, descripcion, miembrosUids)
                .onSuccess { id ->
                    _creando.value = false
                    _mensajeEvento.value = "Comunidad creada"
                    onCreada(id)
                }
                .onFailure { err ->
                    _creando.value = false
                    _mensajeEvento.value = SupabaseErrorMapper.mapearError(err)
                }
        }
    }

    fun agregarGrupo(
        comunidadId: String,
        nombreGrupo: String,
        miembrosUids: List<String>,
        onCreado: (String) -> Unit
    ) {
        if (nombreGrupo.trim().length < 2) {
            _mensajeEvento.value = "Introduce un nombre válido para el grupo"
            return
        }
        viewModelScope.launch {
            _creando.value = true
            comunidadRepository.agregarGrupoAComunidad(comunidadId, nombreGrupo, miembrosUids)
                .onSuccess { chatId ->
                    _creando.value = false
                    _mensajeEvento.value = "Grupo añadido a la comunidad"
                    onCreado(chatId)
                }
                .onFailure { err ->
                    _creando.value = false
                    _mensajeEvento.value = SupabaseErrorMapper.mapearError(err)
                }
        }
    }

    fun limpiarEvento() {
        _mensajeEvento.value = null
    }
}
