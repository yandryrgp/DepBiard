package com.example.core

import com.example.data.local.ChatDao
import com.example.data.local.ChatEntity
import com.example.data.local.ComentarioDao
import com.example.data.local.ComentarioEntity
import com.example.data.local.ComunidadDao
import com.example.data.local.ComunidadEntity
import com.example.data.local.DeptBoardDatabase
import com.example.data.local.HistoriaDao
import com.example.data.local.HistoriaEntity
import com.example.data.local.InvitacionDao
import com.example.data.local.InvitacionEntity
import com.example.data.local.MensajeChatDao
import com.example.data.local.MensajeChatEntity
import com.example.data.local.PerfilPublicoDao
import com.example.data.local.PerfilPublicoEntity
import com.example.data.local.PublicacionDao
import com.example.data.local.PublicacionEntity
import com.example.data.local.SyncOperationDao
import com.example.data.local.UsuarioDao
import com.example.data.local.toEntity
import com.example.domain.model.CategoriaPublicacion
import com.example.domain.model.Chat
import com.example.domain.model.Comentario
import com.example.domain.model.Comunidad
import com.example.domain.model.Historia
import com.example.domain.model.Invitacion
import com.example.domain.model.MensajeChat
import com.example.domain.model.PerfilPublico
import com.example.domain.model.Publicacion
import com.example.domain.model.SyncEntityType
import com.example.domain.model.SyncStatus
import com.example.domain.model.TipoMensaje
import com.example.domain.model.Usuario
import androidx.room.withTransaction
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reconcilia instantáneas remotas de Firestore contra SQLite (Room) sin perder operaciones pendientes,
 * sin resucitar tombstones locales y borrando registros eliminados en remoto solo cuando el snapshot
 * está confirmado por servidor (!isFromCache).
 */
@Singleton
class SyncReconciler @Inject constructor(
    private val localDb: DeptBoardDatabase,
    private val usuarioDao: UsuarioDao,
    private val perfilPublicoDao: PerfilPublicoDao,
    private val publicacionDao: PublicacionDao,
    private val comentarioDao: ComentarioDao,
    private val chatDao: ChatDao,
    private val mensajeChatDao: MensajeChatDao,
    private val historiaDao: HistoriaDao,
    private val comunidadDao: ComunidadDao,
    private val invitacionDao: InvitacionDao,
    private val syncOperationDao: SyncOperationDao
) {
    suspend fun reconciliarPublicaciones(
        remotas: List<Publicacion>,
        categoriaFiltro: CategoriaPublicacion?,
        isFromCache: Boolean
    ) {
        val ahora = System.currentTimeMillis()
        localDb.withTransaction {
            val locales = if (categoriaFiltro == null) {
                publicacionDao.obtenerTodasOnce()
            } else {
                publicacionDao.obtenerPorCategoriaOnce(categoriaFiltro.name)
            }
            val localesPorId = locales.associateBy { it.id }
            val remotosIds = remotas.map { it.id }.toSet()

            val aInsertar = mutableListOf<PublicacionEntity>()
            for (remota in remotas) {
                val local = localesPorId[remota.id] ?: publicacionDao.obtenerPorId(remota.id)
                val tienePendiente = syncOperationDao.contarPorEntidad(
                    SyncEntityType.PUBLICACION.name,
                    remota.id
                ) > 0
                if (local?.eliminadoLocalmente == true || tienePendiente) {
                    continue
                }
                aInsertar += remota.toEntity(
                    syncStatus = SyncStatus.SINCRONIZADO,
                    eliminadoLocalmente = false,
                    updatedAtMillis = ahora
                )
            }
            if (aInsertar.isNotEmpty()) {
                publicacionDao.upsertAll(aInsertar)
            }

            if (!isFromCache) {
                for (local in locales) {
                    if (local.id !in remotosIds &&
                        !local.eliminadoLocalmente &&
                        local.syncStatus == SyncStatus.SINCRONIZADO.name &&
                        syncOperationDao.contarPorEntidad(SyncEntityType.PUBLICACION.name, local.id) == 0
                    ) {
                        publicacionDao.eliminarPorId(local.id)
                        comentarioDao.eliminarPorPublicacion(local.id)
                    }
                }
            }
        }
    }

    suspend fun reconciliarPublicacion(
        publicacionId: String,
        remota: Publicacion?,
        existeEnServidor: Boolean,
        isFromCache: Boolean
    ) {
        val ahora = System.currentTimeMillis()
        localDb.withTransaction {
            val local = publicacionDao.obtenerPorId(publicacionId)
            val tienePendiente = syncOperationDao.contarPorEntidad(
                SyncEntityType.PUBLICACION.name,
                publicacionId
            ) > 0
            if (local?.eliminadoLocalmente == true || tienePendiente) return@withTransaction

            if (remota != null && existeEnServidor) {
                publicacionDao.upsert(
                    remota.toEntity(
                        syncStatus = SyncStatus.SINCRONIZADO,
                        eliminadoLocalmente = false,
                        updatedAtMillis = ahora
                    )
                )
            } else if (!existeEnServidor && !isFromCache && local != null &&
                local.syncStatus == SyncStatus.SINCRONIZADO.name
            ) {
                publicacionDao.eliminarPorId(publicacionId)
                comentarioDao.eliminarPorPublicacion(publicacionId)
            }
        }
    }

    suspend fun reconciliarComentarios(
        publicacionId: String,
        remotos: List<Comentario>,
        isFromCache: Boolean
    ) {
        val ahora = System.currentTimeMillis()
        localDb.withTransaction {
            val locales = comentarioDao.obtenerPorPublicacionOnce(publicacionId)
            val localesPorId = locales.associateBy { it.id }
            val remotosIds = remotos.map { it.id }.toSet()

            val aInsertar = mutableListOf<ComentarioEntity>()
            for (remoto in remotos) {
                val local = localesPorId[remoto.id]
                val tienePendiente = syncOperationDao.contarPorEntidad(
                    SyncEntityType.COMENTARIO.name,
                    remoto.id
                ) > 0
                if (local?.eliminadoLocalmente == true || tienePendiente) continue
                aInsertar += remoto.toEntity(
                    syncStatus = SyncStatus.SINCRONIZADO,
                    eliminadoLocalmente = false,
                    updatedAtMillis = ahora
                )
            }
            if (aInsertar.isNotEmpty()) {
                comentarioDao.upsertAll(aInsertar)
            }

            if (!isFromCache) {
                for (local in locales) {
                    if (local.id !in remotosIds &&
                        !local.eliminadoLocalmente &&
                        local.syncStatus == SyncStatus.SINCRONIZADO.name &&
                        syncOperationDao.contarPorEntidad(SyncEntityType.COMENTARIO.name, local.id) == 0
                    ) {
                        comentarioDao.eliminarPorId(local.id)
                    }
                }
            }
        }
    }

    suspend fun reconciliarChats(
        remotos: List<Chat>,
        isFromCache: Boolean,
        soloTipo: String? = null,
        tiposParaBorrado: Set<String> = emptySet()
    ) {
        val ahora = System.currentTimeMillis()
        localDb.withTransaction {
            val locales = chatDao.obtenerTodosOnce()
            val localesPorId = locales.associateBy { it.id }
            val remotosIds = remotasIds(remotos)
            val tiposFiltrados = when {
                tiposParaBorrado.isNotEmpty() -> tiposParaBorrado
                soloTipo != null -> setOf(soloTipo)
                else -> emptySet()
            }

            val aInsertar = mutableListOf<ChatEntity>()
            for (remoto in remotos) {
                val local = localesPorId[remoto.id]
                val tienePendiente = syncOperationDao.contarPorEntidad(
                    SyncEntityType.CHAT.name,
                    remoto.id
                ) > 0
                if (local?.eliminadoLocalmente == true || tienePendiente) continue
                aInsertar += remoto.copy(
                    creadorId = remoto.creadorId ?: local?.creadorId,
                    ultimoMensajeTexto = local?.ultimoMensajeTexto ?: remoto.ultimoMensajeTexto,
                    ultimoMensajeMillis = local?.ultimoMensajeMillis ?: remoto.ultimoMensajeMillis,
                    ultimoMensajeAutorId = local?.ultimoMensajeAutorId ?: remoto.ultimoMensajeAutorId
                ).toEntity(
                    syncStatus = SyncStatus.SINCRONIZADO,
                    eliminadoLocalmente = false,
                    updatedAtMillis = ahora
                )
            }
            if (aInsertar.isNotEmpty()) {
                chatDao.upsertAll(aInsertar)
            }

            if (!isFromCache && tiposFiltrados.isNotEmpty()) {
                for (local in locales) {
                    if (local.tipo in tiposFiltrados &&
                        local.id != Constantes.CHAT_GENERAL_ID &&
                        local.id !in remotosIds &&
                        !local.eliminadoLocalmente &&
                        local.syncStatus == SyncStatus.SINCRONIZADO.name &&
                        syncOperationDao.contarPorEntidad(SyncEntityType.CHAT.name, local.id) == 0
                    ) {
                        chatDao.eliminarPorId(local.id)
                    }
                }
            }
        }
    }

    suspend fun reconciliarMensajes(
        chatId: String,
        remotos: List<MensajeChat>,
        isFromCache: Boolean
    ) {
        val ahora = System.currentTimeMillis()
        localDb.withTransaction {
            val locales = mensajeChatDao.obtenerPorChatOnce(chatId)
            val localesPorId = locales.associateBy { it.id }
            val remotosIds = remotos.map { it.id }.toSet()

            val aInsertar = mutableListOf<MensajeChatEntity>()
            for (remoto in remotos) {
                val local = localesPorId[remoto.id]
                val tienePendiente = syncOperationDao.contarPorEntidad(
                    SyncEntityType.MENSAJE.name,
                    remoto.id
                ) > 0
                if (local?.eliminadoLocalmente == true || tienePendiente) continue
                aInsertar += remoto.toEntity(
                    chatId = chatId,
                    syncStatus = SyncStatus.SINCRONIZADO,
                    eliminadoLocalmente = false,
                    updatedAtMillis = ahora
                )
            }
            if (aInsertar.isNotEmpty()) {
                mensajeChatDao.upsertAll(aInsertar)
            }

            if (!isFromCache) {
                for (local in locales) {
                    if (local.id !in remotosIds &&
                        !local.eliminadoLocalmente &&
                        local.syncStatus == SyncStatus.SINCRONIZADO.name &&
                        syncOperationDao.contarPorEntidad(SyncEntityType.MENSAJE.name, local.id) == 0
                    ) {
                        mensajeChatDao.eliminarPorId(local.id)
                    }
                }
            }

            val ultimoMensaje = mensajeChatDao.obtenerPorChatOnce(chatId)
                .filter { !it.eliminadoLocalmente }
                .maxWithOrNull(compareBy({ it.fechaMillis }, { it.id }))
            if (ultimoMensaje != null) {
                val preview = if (ultimoMensaje.tipo == TipoMensaje.IMAGEN.name && ultimoMensaje.texto.isBlank()) {
                    "Foto"
                } else {
                    ultimoMensaje.texto
                }
                chatDao.actualizarUltimoMensaje(
                    chatId = chatId,
                    texto = preview,
                    fechaMillis = ultimoMensaje.fechaMillis,
                    autorId = ultimoMensaje.autorId,
                    updatedAt = ahora
                )
            }
        }
    }

    suspend fun reconciliarHistorias(remotas: List<Historia>, isFromCache: Boolean) {
        val ahora = System.currentTimeMillis()
        localDb.withTransaction {
            val locales = historiaDao.obtenerTodasOnce()
            val localesPorId = locales.associateBy { it.id }
            val remotosIds = remotas.map { it.id }.toSet()

            val aInsertar = mutableListOf<HistoriaEntity>()
            for (remota in remotas) {
                val local = localesPorId[remota.id]
                val tienePendiente = syncOperationDao.contarPorEntidad(
                    SyncEntityType.HISTORIA.name,
                    remota.id
                ) > 0
                if (local?.eliminadoLocalmente == true || tienePendiente) continue
                val vistasCombinadas = ((local?.vistaPorUids ?: emptyList()) + remota.vistaPorUids).distinct()
                aInsertar += remota.copy(vistaPorUids = vistasCombinadas).toEntity(
                    syncStatus = SyncStatus.SINCRONIZADO,
                    eliminadoLocalmente = false,
                    updatedAtMillis = ahora
                )
            }
            if (aInsertar.isNotEmpty()) {
                historiaDao.upsertAll(aInsertar)
            }

            if (!isFromCache) {
                for (local in locales) {
                    if (local.id !in remotosIds &&
                        !local.eliminadoLocalmente &&
                        local.syncStatus == SyncStatus.SINCRONIZADO.name &&
                        syncOperationDao.contarPorEntidad(SyncEntityType.HISTORIA.name, local.id) == 0
                    ) {
                        historiaDao.eliminarPorId(local.id)
                    }
                }
            }
        }
    }

    suspend fun reconciliarComunidades(
        remotas: List<Comunidad>,
        isFromCache: Boolean,
        limpiarFaltantes: Boolean = true
    ) {
        val ahora = System.currentTimeMillis()
        localDb.withTransaction {
            val locales = comunidadDao.obtenerTodasOnce()
            val localesPorId = locales.associateBy { it.id }
            val remotosIds = remotas.map { it.id }.toSet()

            val aInsertar = mutableListOf<ComunidadEntity>()
            for (remota in remotas) {
                val local = localesPorId[remota.id]
                val tienePendiente = syncOperationDao.contarPorEntidad(
                    SyncEntityType.COMUNIDAD.name,
                    remota.id
                ) > 0
                if (local?.eliminadoLocalmente == true || tienePendiente) continue
                aInsertar += remota.toEntity(
                    syncStatus = SyncStatus.SINCRONIZADO,
                    eliminadoLocalmente = false,
                    updatedAtMillis = ahora
                )
            }
            if (aInsertar.isNotEmpty()) {
                comunidadDao.upsertAll(aInsertar)
            }

            if (!isFromCache && limpiarFaltantes) {
                for (local in locales) {
                    if (local.id != Constantes.COMUNIDAD_GENERAL_ID &&
                        local.id !in remotosIds &&
                        !local.eliminadoLocalmente &&
                        local.syncStatus == SyncStatus.SINCRONIZADO.name &&
                        syncOperationDao.contarPorEntidad(SyncEntityType.COMUNIDAD.name, local.id) == 0
                    ) {
                        comunidadDao.eliminarPorId(local.id)
                    }
                }
            }
        }
    }

    suspend fun reconciliarInvitaciones(remotos: List<Invitacion>, isFromCache: Boolean) {
        val ahora = System.currentTimeMillis()
        localDb.withTransaction {
            val locales = invitacionDao.obtenerTodasOnce()
            val localesPorCodigo = locales.associateBy { it.codigo }
            val remotosCodigos = remotos.map { it.codigo }.toSet()

            val aInsertar = mutableListOf<InvitacionEntity>()
            for (remota in remotos) {
                val local = localesPorCodigo[remota.codigo]
                val tienePendiente = syncOperationDao.contarPorEntidad(
                    SyncEntityType.INVITACION.name,
                    remota.codigo
                ) > 0
                if (local?.eliminadoLocalmente == true || tienePendiente) continue
                aInsertar += remota.toEntity(
                    syncStatus = SyncStatus.SINCRONIZADO,
                    eliminadoLocalmente = false,
                    updatedAtMillis = ahora
                )
            }
            if (aInsertar.isNotEmpty()) {
                invitacionDao.upsertAll(aInsertar)
            }

            if (!isFromCache) {
                for (local in locales) {
                    if (local.codigo !in remotosCodigos &&
                        !local.eliminadoLocalmente &&
                        local.syncStatus == SyncStatus.SINCRONIZADO.name &&
                        syncOperationDao.contarPorEntidad(SyncEntityType.INVITACION.name, local.codigo) == 0
                    ) {
                        invitacionDao.eliminarPorCodigo(local.codigo)
                    }
                }
            }
        }
    }

    suspend fun reconciliarUsuarios(remotos: List<Usuario>) {
        val ahora = System.currentTimeMillis()
        localDb.withTransaction {
            for (remoto in remotasValidas(remotos)) {
                val existentePorRemoto = usuarioDao.obtenerPorRemoteUid(remoto.uid)
                val existentePorUid = usuarioDao.obtenerPorUid(remoto.uid)
                val existentePorUsername = usuarioDao.obtenerPorUsername(remoto.username)
                val existente = existentePorRemoto ?: existentePorUid ?: existentePorUsername

                val localUid = existente?.uid ?: remoto.uid
                val tienePendiente = syncOperationDao.contarPorEntidad(
                    SyncEntityType.USUARIO.name,
                    localUid
                ) > 0
                if (tienePendiente) continue

                val entity = remoto.toEntity(
                    passwordSalt = existente?.passwordSalt,
                    passwordHash = existente?.passwordHash,
                    esCuentaRemota = true,
                    remoteUid = remoto.uid,
                    codigoInvitacionUsado = existente?.codigoInvitacionUsado,
                    syncStatus = SyncStatus.SINCRONIZADO,
                    updatedAtMillis = ahora
                ).copy(uid = localUid)
                usuarioDao.upsert(entity)
                perfilPublicoDao.upsert(entity.toPerfilPublicoEntity())
            }
        }
    }

    suspend fun reconciliarPerfilesPublicos(remotos: List<PerfilPublico>) {
        val ahora = System.currentTimeMillis()
        localDb.withTransaction {
            val aInsertar = mutableListOf<PerfilPublicoEntity>()
            for (remoto in remotos) {
                val usuarioLocal = usuarioDao.obtenerPorRemoteUid(remoto.uid)
                    ?: usuarioDao.obtenerPorUid(remoto.uid)
                    ?: usuarioDao.obtenerPorUsername(remoto.username)
                val localUid = usuarioLocal?.uid ?: remoto.uid
                val tienePendiente = syncOperationDao.contarPorEntidad(
                    SyncEntityType.USUARIO.name,
                    localUid
                ) > 0
                if (tienePendiente) continue

                aInsertar += remoto.toEntity(
                    syncStatus = SyncStatus.SINCRONIZADO,
                    updatedAtMillis = ahora
                )
                if (usuarioLocal != null && usuarioLocal.uid != remoto.uid) {
                    aInsertar += remoto.copy(uid = usuarioLocal.uid).toEntity(
                        syncStatus = SyncStatus.SINCRONIZADO,
                        updatedAtMillis = ahora
                    )
                }
            }
            if (aInsertar.isNotEmpty()) {
                perfilPublicoDao.upsertAll(aInsertar)
            }
        }
    }

    private fun remotasIds(chats: List<Chat>): Set<String> = chats.map { it.id }.toSet()

    private fun remotasValidas(usuarios: List<Usuario>): List<Usuario> =
        usuarios.filter { it.uid.isNotBlank() && it.username.isNotBlank() }
}
