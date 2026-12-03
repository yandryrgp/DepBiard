package com.example.domain.repository

import android.net.Uri
import com.example.domain.model.CategoriaPublicacion
import com.example.domain.model.Chat
import com.example.domain.model.Comentario
import com.example.domain.model.Comunidad
import com.example.domain.model.EstadoSubida
import com.example.domain.model.Historia
import com.example.domain.model.Invitacion
import com.example.domain.model.MensajeChat
import com.example.domain.model.PerfilPublico
import com.example.domain.model.Publicacion
import com.example.domain.model.RolUsuario
import com.example.domain.model.TipoPublicacion
import com.example.domain.model.Usuario
import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    fun observarUidSesion(): Flow<String?>
    fun obtenerUidActual(): String?
    suspend fun iniciarSesion(username: String, password: String): Result<Usuario>
    suspend fun registrarConInvitacion(
        username: String,
        password: String,
        codigoInvitacion: String
    ): Result<Usuario>
    suspend fun verificarUsuarioActivo(): Result<Usuario?>
    suspend fun vincularCuentaRemota(password: String): Result<Usuario>
    suspend fun cambiarPassword(passwordActual: String, passwordNueva: String): Result<Unit>
    suspend fun cerrarSesion()
}

interface UsuarioRepository {
    fun observarUsuarioActual(uid: String): Flow<Usuario?>
    fun observarPerfilesPublicos(): Flow<Map<String, PerfilPublico>>
    suspend fun actualizarPerfil(nombreVisible: String?, fotoUrl: String?): Result<Unit>
    suspend fun sincronizarPushToken(uid: String? = null)
    suspend fun guardarPushToken(token: String)
}

interface MuroRepository {
    fun observarPublicaciones(categoria: CategoriaPublicacion? = null): Flow<List<Publicacion>>
    fun observarPublicacion(publicacionId: String): Flow<Publicacion?>
    fun observarComentarios(publicacionId: String): Flow<List<Comentario>>
    suspend fun crearPublicacion(
        idDocumento: String,
        titulo: String,
        texto: String,
        tipo: TipoPublicacion,
        url: String?,
        categoria: CategoriaPublicacion
    ): Result<String>
    suspend fun eliminarPublicacion(publicacionId: String): Result<Unit>
    suspend fun alternarDestacada(publicacionId: String, destacada: Boolean): Result<Unit>
    suspend fun agregarComentario(publicacionId: String, texto: String): Result<Unit>
    suspend fun eliminarComentario(comentarioId: String): Result<Unit>
}

interface ChatRepository {
    fun observarChats(uid: String): Flow<List<Chat>>
    fun observarMensajes(chatId: String): Flow<List<MensajeChat>>
    suspend fun asegurarChatGeneral()
    suspend fun crearChatEquipo(nombre: String, miembrosUids: List<String>): Result<String>
    suspend fun eliminarChat(chatId: String): Result<Unit>
    suspend fun enviarMensajeTexto(chatId: String, texto: String): Result<Unit>
    suspend fun enviarMensajeImagen(
        chatId: String,
        mensajeId: String,
        urlImagen: String,
        pieFoto: String = ""
    ): Result<Unit>
    suspend fun eliminarMensaje(chatId: String, mensajeId: String): Result<Unit>
}

interface HistoriaRepository {
    fun observarHistorias(): Flow<List<Historia>>
    suspend fun publicarHistoriaTexto(texto: String, colorFondoArgb: Long): Result<String>
    suspend fun publicarHistoriaImagen(
        historiaId: String,
        imagenUrl: String,
        pieFoto: String = ""
    ): Result<String>
    suspend fun marcarHistoriaVista(historiaId: String): Result<Unit>
    suspend fun eliminarHistoria(historiaId: String): Result<Unit>
}

interface ComunidadRepository {
    fun observarComunidades(uid: String): Flow<List<Comunidad>>
    suspend fun asegurarComunidadDepartamento()
    suspend fun crearComunidad(
        nombre: String,
        descripcion: String,
        miembrosUids: List<String>
    ): Result<String>
    suspend fun agregarGrupoAComunidad(
        comunidadId: String,
        nombreGrupo: String,
        miembrosUids: List<String>
    ): Result<String>
}

interface AdminRepository {
    fun observarTodosLosUsuarios(): Flow<List<Usuario>>
    fun observarInvitaciones(): Flow<List<Invitacion>>
    suspend fun cambiarRolUsuario(uid: String, nuevoRol: RolUsuario): Result<Unit>
    suspend fun cambiarEstadoActivo(uid: String, activo: Boolean): Result<Unit>
    suspend fun generarInvitacion(rolAsignado: RolUsuario): Result<Invitacion>
    suspend fun revocarInvitacion(codigo: String): Result<Unit>
}

interface StorageRepository {
    fun subirArchivoPublicacion(publicacionId: String, uri: Uri, extension: String): Flow<EstadoSubida>
    fun subirImagenChat(chatId: String, mensajeId: String, uri: Uri): Flow<EstadoSubida>
    fun subirImagenHistoria(historiaId: String, uri: Uri): Flow<EstadoSubida>
    fun subirFotoPerfil(uid: String, uri: Uri): Flow<EstadoSubida>
}
