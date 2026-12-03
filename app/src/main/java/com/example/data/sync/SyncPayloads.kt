package com.example.data.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object SyncJson {
    val codec = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    inline fun <reified T> encode(value: T): String = codec.encodeToString(value)

    inline fun <reified T> decode(raw: String): T = codec.decodeFromString(raw)
}

@Serializable
data class PublicacionCreatePayload(
    val autorId: String,
    val titulo: String,
    val texto: String,
    val tipo: String,
    val url: String? = null,
    val categoria: String,
    val destacada: Boolean = false
)

@Serializable
data class PublicacionUpdateDestacadaPayload(
    val destacada: Boolean
)

@Serializable
data class ComentarioCreatePayload(
    val publicacionId: String,
    val autorId: String,
    val texto: String
)

@Serializable
data class ChatCreatePayload(
    val nombre: String,
    val tipo: String,
    val miembros: List<String>,
    val comunidadId: String? = null,
    val creadorId: String? = null
)

@Serializable
data class MensajeCreatePayload(
    val chatId: String,
    val autorId: String,
    val texto: String,
    val tipo: String,
    val url: String? = null
)

@Serializable
data class HistoriaCreatePayload(
    val autorId: String,
    val tipo: String,
    val texto: String,
    val imagenUrl: String? = null,
    val colorFondoArgb: Long,
    val expiraMillis: Long,
    val vistaPorUids: List<String> = emptyList()
)

@Serializable
data class HistoriaVistaPayload(
    val viewerUid: String
)

@Serializable
data class ComunidadCreatePayload(
    val nombre: String,
    val descripcion: String,
    val creadorId: String,
    val canalAvisosId: String,
    val gruposIds: List<String> = emptyList(),
    val miembros: List<String> = emptyList()
)

@Serializable
data class ComunidadAddGrupoPayload(
    val comunidadId: String,
    val grupoId: String,
    val miembros: List<String> = emptyList()
)

@Serializable
data class InvitacionCreatePayload(
    val creadaPor: String,
    val usada: Boolean = false,
    val rolAsignado: String
)

@Serializable
data class UsuarioUpdatePerfilPayload(
    val nombreVisible: String,
    val fotoUrl: String? = null
)

@Serializable
data class UsuarioUpdateRolPayload(
    val rol: String
)

@Serializable
data class UsuarioUpdateActivoPayload(
    val activo: Boolean
)

@Serializable
data class DeleteEntityPayload(
    val entityId: String,
    val parentId: String? = null
)
