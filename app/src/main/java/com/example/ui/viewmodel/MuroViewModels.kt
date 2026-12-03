package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.FirebaseErrorMapper
import com.example.core.ValidationResult
import com.example.core.Validators
import com.example.domain.model.CategoriaPublicacion
import com.example.domain.model.Comentario
import com.example.domain.model.EstadoSubida
import com.example.domain.model.PerfilPublico
import com.example.domain.model.Publicacion
import com.example.domain.model.TipoPublicacion
import com.example.domain.repository.MuroRepository
import com.example.domain.repository.StorageRepository
import com.example.domain.repository.UsuarioRepository
import com.example.domain.usecase.ComentarPublicacionUseCase
import com.example.domain.usecase.CrearPublicacionUseCase
import com.example.domain.usecase.ObservarMuroUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

sealed interface MuroUiState {
    data object Cargando : MuroUiState
    data object Vacio : MuroUiState
    data class Exito(val publicaciones: List<Publicacion>) : MuroUiState
    data class Error(val mensaje: String) : MuroUiState
}

@HiltViewModel
class MuroViewModel @Inject constructor(
    private val observarMuroUseCase: ObservarMuroUseCase,
    usuarioRepository: UsuarioRepository
) : ViewModel() {

    private val _categoriaSeleccionada = MutableStateFlow<CategoriaPublicacion?>(null)
    val categoriaSeleccionada: StateFlow<CategoriaPublicacion?> = _categoriaSeleccionada.asStateFlow()

    private val _consultaBusqueda = MutableStateFlow("")
    val consultaBusqueda: StateFlow<String> = _consultaBusqueda.asStateFlow()

    private val _refrescando = MutableStateFlow(false)
    val refrescando: StateFlow<Boolean> = _refrescando.asStateFlow()

    private val _triggerRecarga = MutableStateFlow(0)

    val perfiles: StateFlow<Map<String, PerfilPublico>> = usuarioRepository.observarPerfilesPublicos()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<MuroUiState> = combine(
        _categoriaSeleccionada,
        _consultaBusqueda,
        _triggerRecarga
    ) { categoria, busqueda, _ -> categoria to busqueda }
        .flatMapLatest { (categoria, busqueda) ->
            observarMuroUseCase(categoria, busqueda)
                .map<List<Publicacion>, MuroUiState> { lista ->
                    if (lista.isEmpty()) MuroUiState.Vacio else MuroUiState.Exito(lista)
                }
                .catch { error ->
                    if (error is CancellationException && error.cause == null) throw error
                    emit(MuroUiState.Error(FirebaseErrorMapper.mapearError(error)))
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), MuroUiState.Cargando)

    fun seleccionarCategoria(categoria: CategoriaPublicacion?) {
        _categoriaSeleccionada.value = categoria
    }

    fun onBusquedaChange(texto: String) {
        _consultaBusqueda.value = texto
    }

    fun refrescar() {
        viewModelScope.launch {
            _refrescando.value = true
            _triggerRecarga.update { it + 1 }
            delay(450L)
            _refrescando.value = false
        }
    }
}

data class CrearPublicacionUiState(
    val titulo: String = "",
    val texto: String = "",
    val tipo: TipoPublicacion = TipoPublicacion.TEXTO,
    val categoria: CategoriaPublicacion = CategoriaPublicacion.OFICIAL,
    val enlaceUrl: String = "",
    val archivoUri: Uri? = null,
    val nombreArchivo: String? = null,
    val extensionArchivo: String = "bin",
    val progresoSubida: Int? = null,
    val errorMensaje: String? = null,
    val publicando: Boolean = false,
    val publicadaId: String? = null
)

@HiltViewModel
class CrearPublicacionViewModel @Inject constructor(
    private val crearPublicacionUseCase: CrearPublicacionUseCase,
    private val storageRepository: StorageRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CrearPublicacionUiState())
    val uiState: StateFlow<CrearPublicacionUiState> = _uiState.asStateFlow()

    fun onTituloChange(valor: String) {
        _uiState.update { it.copy(titulo = valor, errorMensaje = null) }
    }

    fun onTextoChange(valor: String) {
        _uiState.update { it.copy(texto = valor, errorMensaje = null) }
    }

    fun onTipoChange(tipo: TipoPublicacion) {
        _uiState.update {
            it.copy(
                tipo = tipo,
                archivoUri = if (tipo == TipoPublicacion.FOTO || tipo == TipoPublicacion.DOCUMENTO) it.archivoUri else null,
                nombreArchivo = if (tipo == TipoPublicacion.FOTO || tipo == TipoPublicacion.DOCUMENTO) it.nombreArchivo else null,
                errorMensaje = null
            )
        }
    }

    fun onCategoriaChange(categoria: CategoriaPublicacion) {
        _uiState.update { it.copy(categoria = categoria, errorMensaje = null) }
    }

    fun onEnlaceChange(url: String) {
        _uiState.update { it.copy(enlaceUrl = url, errorMensaje = null) }
    }

    fun onArchivoSeleccionado(uri: Uri, nombre: String, extension: String) {
        _uiState.update {
            it.copy(
                archivoUri = uri,
                nombreArchivo = nombre,
                extensionArchivo = extension,
                errorMensaje = null
            )
        }
    }

    fun publicar() {
        val estado = _uiState.value
        val valTitulo = Validators.validarTituloPublicacion(estado.titulo)
        if (valTitulo is ValidationResult.Invalido) {
            _uiState.update { it.copy(errorMensaje = valTitulo.mensaje) }
            return
        }
        val valTexto = Validators.validarTextoPublicacion(estado.texto)
        if (valTexto is ValidationResult.Invalido) {
            _uiState.update { it.copy(errorMensaje = valTexto.mensaje) }
            return
        }
        if (estado.tipo == TipoPublicacion.ENLACE) {
            val valUrl = Validators.validarUrl(estado.enlaceUrl)
            if (valUrl is ValidationResult.Invalido) {
                _uiState.update { it.copy(errorMensaje = valUrl.mensaje) }
                return
            }
        }
        if ((estado.tipo == TipoPublicacion.FOTO || estado.tipo == TipoPublicacion.DOCUMENTO) && estado.archivoUri == null) {
            _uiState.update { it.copy(errorMensaje = "Selecciona un archivo antes de publicar") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(publicando = true, errorMensaje = null) }
            val nuevoId = UUID.randomUUID().toString().replace("-", "").take(20)

            var urlFinal: String? = when (estado.tipo) {
                TipoPublicacion.ENLACE -> estado.enlaceUrl.trim()
                TipoPublicacion.TEXTO -> null
                else -> null
            }

            if (estado.tipo == TipoPublicacion.FOTO || estado.tipo == TipoPublicacion.DOCUMENTO) {
                var falloSubida: String? = null
                storageRepository.subirArchivoPublicacion(
                    publicacionId = nuevoId,
                    uri = estado.archivoUri!!,
                    extension = estado.extensionArchivo
                ).collect { progreso ->
                    when (progreso) {
                        is EstadoSubida.EnProgreso -> {
                            _uiState.update { it.copy(progresoSubida = progreso.porcentaje) }
                        }
                        is EstadoSubida.Completada -> {
                            urlFinal = progreso.urlDescarga
                        }
                        is EstadoSubida.Error -> {
                            falloSubida = progreso.mensaje
                        }
                    }
                }
                if (falloSubida != null) {
                    _uiState.update {
                        it.copy(publicando = false, progresoSubida = null, errorMensaje = falloSubida)
                    }
                    return@launch
                }
            }

            val res = crearPublicacionUseCase(
                idDocumento = nuevoId,
                titulo = estado.titulo,
                texto = estado.texto,
                tipo = estado.tipo,
                url = urlFinal,
                categoria = estado.categoria
            )
            res.onSuccess { id ->
                _uiState.update {
                    it.copy(publicando = false, progresoSubida = null, publicadaId = id)
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        publicando = false,
                        progresoSubida = null,
                        errorMensaje = FirebaseErrorMapper.mapearError(error)
                    )
                }
            }
        }
    }
}

sealed interface DetallePublicacionUiState {
    data object Cargando : DetallePublicacionUiState
    data class Exito(
        val publicacion: Publicacion,
        val comentarios: List<Comentario>
    ) : DetallePublicacionUiState
    data class Error(val mensaje: String) : DetallePublicacionUiState
}

@HiltViewModel
class DetallePublicacionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val muroRepository: MuroRepository,
    private val comentarPublicacionUseCase: ComentarPublicacionUseCase,
    usuarioRepository: UsuarioRepository
) : ViewModel() {

    private val publicacionId: String = savedStateHandle.get<String>("publicacionId").orEmpty()

    val perfiles: StateFlow<Map<String, PerfilPublico>> = usuarioRepository.observarPerfilesPublicos()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    private val _nuevoComentario = MutableStateFlow("")
    val nuevoComentario: StateFlow<String> = _nuevoComentario.asStateFlow()

    private val _enviandoComentario = MutableStateFlow(false)
    val enviandoComentario: StateFlow<Boolean> = _enviandoComentario.asStateFlow()

    private val _eventoMensaje = MutableStateFlow<String?>(null)
    val eventoMensaje: StateFlow<String?> = _eventoMensaje.asStateFlow()

    private val _eliminada = MutableStateFlow(false)
    val eliminada: StateFlow<Boolean> = _eliminada.asStateFlow()

    val uiState: StateFlow<DetallePublicacionUiState> = combine(
        muroRepository.observarPublicacion(publicacionId),
        muroRepository.observarComentarios(publicacionId)
    ) { pub, comentarios ->
        if (pub == null) {
            DetallePublicacionUiState.Error("Esta publicación ya no está disponible.")
        } else {
            DetallePublicacionUiState.Exito(pub, comentarios)
        }
    }.catch { error ->
        if (error is CancellationException && error.cause == null) throw error
        emit(DetallePublicacionUiState.Error(FirebaseErrorMapper.mapearError(error)))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DetallePublicacionUiState.Cargando)

    fun onComentarioChange(texto: String) {
        _nuevoComentario.value = texto
    }

    fun enviarComentario() {
        val texto = _nuevoComentario.value
        viewModelScope.launch {
            _enviandoComentario.value = true
            val res = comentarPublicacionUseCase(publicacionId, texto)
            res.onSuccess {
                _nuevoComentario.value = ""
            }.onFailure { error ->
                _eventoMensaje.value = FirebaseErrorMapper.mapearError(error)
            }
            _enviandoComentario.value = false
        }
    }

    fun alternarDestacada(actual: Boolean) {
        viewModelScope.launch {
            muroRepository.alternarDestacada(publicacionId, !actual).onFailure { error ->
                _eventoMensaje.value = FirebaseErrorMapper.mapearError(error)
            }
        }
    }

    fun eliminarPublicacion() {
        viewModelScope.launch {
            muroRepository.eliminarPublicacion(publicacionId).onSuccess {
                _eliminada.value = true
            }.onFailure { error ->
                _eventoMensaje.value = FirebaseErrorMapper.mapearError(error)
            }
        }
    }

    fun eliminarComentario(comentarioId: String) {
        viewModelScope.launch {
            muroRepository.eliminarComentario(comentarioId).onFailure { error ->
                _eventoMensaje.value = FirebaseErrorMapper.mapearError(error)
            }
        }
    }

    fun limpiarMensaje() {
        _eventoMensaje.value = null
    }
}
