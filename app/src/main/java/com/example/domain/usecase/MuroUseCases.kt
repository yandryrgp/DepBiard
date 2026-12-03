package com.example.domain.usecase

import com.example.core.ValidationResult
import com.example.core.Validators
import com.example.domain.model.CategoriaPublicacion
import com.example.domain.model.Publicacion
import com.example.domain.model.TipoPublicacion
import com.example.domain.repository.MuroRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * Observa publicaciones del muro ordenadas siempre por destacada descendente y luego fecha descendente,
 * aplicando búsqueda local por título/texto.
 */
class ObservarMuroUseCase @Inject constructor(
    private val muroRepository: MuroRepository
) {
    operator fun invoke(
        categoria: CategoriaPublicacion? = null,
        consultaBusqueda: String = ""
    ): Flow<List<Publicacion>> {
        val query = consultaBusqueda.trim()
        return muroRepository.observarPublicaciones(categoria).map { lista ->
            val filtradas = if (query.isEmpty()) {
                lista
            } else {
                lista.filter { pub ->
                    pub.titulo.contains(query, ignoreCase = true) ||
                        pub.texto.contains(query, ignoreCase = true)
                }
            }
            filtradas.sortedWith(
                compareByDescending<Publicacion> { it.destacada }
                    .thenByDescending { it.fechaMillis }
            )
        }
    }
}

class CrearPublicacionUseCase @Inject constructor(
    private val muroRepository: MuroRepository
) {
    suspend operator fun invoke(
        idDocumento: String,
        titulo: String,
        texto: String,
        tipo: TipoPublicacion,
        url: String?,
        categoria: CategoriaPublicacion
    ): Result<String> {
        val valTitulo = Validators.validarTituloPublicacion(titulo)
        if (valTitulo is ValidationResult.Invalido) {
            return Result.failure(IllegalArgumentException(valTitulo.mensaje))
        }
        val valTexto = Validators.validarTextoPublicacion(texto)
        if (valTexto is ValidationResult.Invalido) {
            return Result.failure(IllegalArgumentException(valTexto.mensaje))
        }
        if (tipo == TipoPublicacion.ENLACE) {
            val valUrl = Validators.validarUrl(url.orEmpty())
            if (valUrl is ValidationResult.Invalido) {
                return Result.failure(IllegalArgumentException(valUrl.mensaje))
            }
        }
        if ((tipo == TipoPublicacion.FOTO || tipo == TipoPublicacion.DOCUMENTO) && url.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Debes adjuntar el archivo antes de publicar"))
        }

        return muroRepository.crearPublicacion(
            idDocumento = idDocumento,
            titulo = titulo.trim(),
            texto = texto.trim(),
            tipo = tipo,
            url = url?.trim()?.takeIf { it.isNotEmpty() },
            categoria = categoria
        )
    }
}

class ComentarPublicacionUseCase @Inject constructor(
    private val muroRepository: MuroRepository
) {
    suspend operator fun invoke(publicacionId: String, texto: String): Result<Unit> {
        val valComentario = Validators.validarComentario(texto)
        if (valComentario is ValidationResult.Invalido) {
            return Result.failure(IllegalArgumentException(valComentario.mensaje))
        }
        return muroRepository.agregarComentario(publicacionId, texto.trim())
    }
}
