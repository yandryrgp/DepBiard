package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.example.domain.model.CategoriaPublicacion
import com.example.domain.model.Chat
import com.example.domain.model.Comentario
import com.example.domain.model.Comunidad
import com.example.domain.model.Historia
import com.example.domain.model.Invitacion
import com.example.domain.model.MensajeChat
import com.example.domain.model.PerfilPublico
import com.example.domain.model.Publicacion
import com.example.domain.model.RolUsuario
import com.example.domain.model.SyncStatus
import com.example.domain.model.TipoChat
import com.example.domain.model.TipoHistoria
import com.example.domain.model.TipoMensaje
import com.example.domain.model.TipoPublicacion
import com.example.domain.model.Usuario
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class RoomConverters {
    @TypeConverter
    fun fromStringList(value: List<String>): String = Json.encodeToString(value)

    @TypeConverter
    fun toStringList(raw: String): List<String> = runCatching {
        Json.decodeFromString<List<String>>(raw)
    }.getOrDefault(emptyList())
}

@Entity(tableName = "sesion_local")
data class SesionLocalEntity(
    @PrimaryKey val id: Int = 1,
    val uid: String? = null
)

@Entity(
    tableName = "usuarios",
    indices = [Index(value = ["username"], unique = true)]
)
data class UsuarioEntity(
    @PrimaryKey val uid: String,
    val username: String,
    val rol: String,
    val fechaAltaMillis: Long,
    val activo: Boolean,
    val nombreVisible: String? = null,
    val fotoUrl: String? = null,
    @ColumnInfo(name = "fcmToken") val pushToken: String? = null,
    val passwordSalt: String? = null,
    val passwordHash: String? = null,
    @ColumnInfo(name = "esCuentaFirebase") val esCuentaRemota: Boolean = false,
    @ColumnInfo(name = "firebaseUid") val remoteUid: String? = null,
    val codigoInvitacionUsado: String? = null,
    val syncStatus: String = SyncStatus.SINCRONIZADO.name,
    val updatedAtMillis: Long = 0L
) {
    fun toDomain(): Usuario = Usuario(
        uid = uid,
        username = username,
        rol = RolUsuario.fromString(rol),
        fechaAltaMillis = fechaAltaMillis,
        activo = activo,
        nombreVisible = nombreVisible?.takeIf { it.isNotBlank() },
        fotoUrl = fotoUrl?.takeIf { it.isNotBlank() },
        pushToken = pushToken?.takeIf { it.isNotBlank() },
        remoteUid = remoteUid?.takeIf { it.isNotBlank() },
        esCuentaRemota = esCuentaRemota,
        syncStatus = SyncStatus.fromString(syncStatus)
    )

    fun toPerfilPublicoEntity(): PerfilPublicoEntity = PerfilPublicoEntity(
        uid = uid,
        username = username,
        nombreVisible = nombreVisible?.takeIf { it.isNotBlank() },
        fotoUrl = fotoUrl?.takeIf { it.isNotBlank() },
        rol = rol,
        syncStatus = syncStatus,
        updatedAtMillis = updatedAtMillis
    )
}

fun Usuario.toEntity(
    passwordSalt: String? = null,
    passwordHash: String? = null,
    esCuentaRemota: Boolean = this.esCuentaRemota,
    remoteUid: String? = this.remoteUid,
    codigoInvitacionUsado: String? = null,
    syncStatus: SyncStatus = this.syncStatus,
    updatedAtMillis: Long = System.currentTimeMillis()
): UsuarioEntity = UsuarioEntity(
    uid = uid,
    username = username,
    rol = rol.name,
    fechaAltaMillis = fechaAltaMillis,
    activo = activo,
    nombreVisible = nombreVisible?.takeIf { it.isNotBlank() },
    fotoUrl = fotoUrl?.takeIf { it.isNotBlank() },
    pushToken = pushToken?.takeIf { it.isNotBlank() },
    passwordSalt = passwordSalt,
    passwordHash = passwordHash,
    esCuentaRemota = esCuentaRemota,
    remoteUid = remoteUid?.takeIf { it.isNotBlank() },
    codigoInvitacionUsado = codigoInvitacionUsado?.takeIf { it.isNotBlank() },
    syncStatus = syncStatus.name,
    updatedAtMillis = updatedAtMillis
)

@Entity(tableName = "perfiles_publicos")
data class PerfilPublicoEntity(
    @PrimaryKey val uid: String,
    val username: String,
    val nombreVisible: String? = null,
    val fotoUrl: String? = null,
    val rol: String,
    val syncStatus: String = SyncStatus.SINCRONIZADO.name,
    val updatedAtMillis: Long = 0L
) {
    fun toDomain(): PerfilPublico = PerfilPublico(
        uid = uid,
        username = username,
        nombreVisible = nombreVisible?.takeIf { it.isNotBlank() },
        fotoUrl = fotoUrl?.takeIf { it.isNotBlank() },
        rol = RolUsuario.fromString(rol)
    )
}

fun PerfilPublico.toEntity(
    syncStatus: SyncStatus = SyncStatus.SINCRONIZADO,
    updatedAtMillis: Long = System.currentTimeMillis()
): PerfilPublicoEntity = PerfilPublicoEntity(
    uid = uid,
    username = username,
    nombreVisible = nombreVisible?.takeIf { it.isNotBlank() },
    fotoUrl = fotoUrl?.takeIf { it.isNotBlank() },
    rol = rol.name,
    syncStatus = syncStatus.name,
    updatedAtMillis = updatedAtMillis
)

@Entity(tableName = "publicaciones")
data class PublicacionEntity(
    @PrimaryKey val id: String,
    val autorId: String,
    val titulo: String,
    val texto: String,
    val tipo: String,
    val url: String? = null,
    val categoria: String,
    val fechaMillis: Long,
    val destacada: Boolean,
    val syncStatus: String = SyncStatus.SINCRONIZADO.name,
    val eliminadoLocalmente: Boolean = false,
    val updatedAtMillis: Long = 0L
) {
    fun toDomain(): Publicacion = Publicacion(
        id = id,
        autorId = autorId,
        titulo = titulo,
        texto = texto,
        tipo = TipoPublicacion.fromString(tipo),
        url = url?.takeIf { it.isNotBlank() },
        categoria = CategoriaPublicacion.fromString(categoria),
        fechaMillis = fechaMillis,
        destacada = destacada,
        syncStatus = SyncStatus.fromString(syncStatus)
    )
}

fun Publicacion.toEntity(
    syncStatus: SyncStatus = this.syncStatus,
    eliminadoLocalmente: Boolean = false,
    updatedAtMillis: Long = System.currentTimeMillis()
): PublicacionEntity = PublicacionEntity(
    id = id,
    autorId = autorId,
    titulo = titulo,
    texto = texto,
    tipo = tipo.name,
    url = url?.takeIf { it.isNotBlank() },
    categoria = categoria.name,
    fechaMillis = fechaMillis,
    destacada = destacada,
    syncStatus = syncStatus.name,
    eliminadoLocalmente = eliminadoLocalmente,
    updatedAtMillis = updatedAtMillis
)

@Entity(
    tableName = "comentarios",
    indices = [Index(value = ["publicacionId"])]
)
data class ComentarioEntity(
    @PrimaryKey val id: String,
    val publicacionId: String,
    val autorId: String,
    val texto: String,
    val fechaMillis: Long,
    val syncStatus: String = SyncStatus.SINCRONIZADO.name,
    val eliminadoLocalmente: Boolean = false,
    val updatedAtMillis: Long = 0L
) {
    fun toDomain(): Comentario = Comentario(
        id = id,
        publicacionId = publicacionId,
        autorId = autorId,
        texto = texto,
        fechaMillis = fechaMillis,
        syncStatus = SyncStatus.fromString(syncStatus)
    )
}

fun Comentario.toEntity(
    syncStatus: SyncStatus = this.syncStatus,
    eliminadoLocalmente: Boolean = false,
    updatedAtMillis: Long = System.currentTimeMillis()
): ComentarioEntity = ComentarioEntity(
    id = id,
    publicacionId = publicacionId,
    autorId = autorId,
    texto = texto,
    fechaMillis = fechaMillis,
    syncStatus = syncStatus.name,
    eliminadoLocalmente = eliminadoLocalmente,
    updatedAtMillis = updatedAtMillis
)

@Entity(tableName = "chats")
data class ChatEntity(
    @PrimaryKey val id: String,
    val nombre: String,
    val tipo: String,
    val miembros: List<String>,
    val comunidadId: String? = null,
    val creadorId: String? = null,
    val ultimoMensajeTexto: String? = null,
    val ultimoMensajeMillis: Long = 0L,
    val ultimoMensajeAutorId: String? = null,
    val syncStatus: String = SyncStatus.SINCRONIZADO.name,
    val eliminadoLocalmente: Boolean = false,
    val updatedAtMillis: Long = 0L
) {
    fun toDomain(): Chat = Chat(
        id = id,
        nombre = nombre,
        tipo = TipoChat.fromString(tipo),
        miembros = miembros,
        comunidadId = comunidadId?.takeIf { it.isNotBlank() },
        creadorId = creadorId?.takeIf { it.isNotBlank() },
        ultimoMensajeTexto = ultimoMensajeTexto?.takeIf { it.isNotBlank() },
        ultimoMensajeMillis = ultimoMensajeMillis,
        ultimoMensajeAutorId = ultimoMensajeAutorId?.takeIf { it.isNotBlank() },
        syncStatus = SyncStatus.fromString(syncStatus)
    )
}

fun Chat.toEntity(
    syncStatus: SyncStatus = this.syncStatus,
    eliminadoLocalmente: Boolean = false,
    updatedAtMillis: Long = System.currentTimeMillis()
): ChatEntity = ChatEntity(
    id = id,
    nombre = nombre,
    tipo = tipo.name,
    miembros = miembros,
    comunidadId = comunidadId?.takeIf { it.isNotBlank() },
    creadorId = creadorId?.takeIf { it.isNotBlank() },
    ultimoMensajeTexto = ultimoMensajeTexto?.takeIf { it.isNotBlank() },
    ultimoMensajeMillis = ultimoMensajeMillis,
    ultimoMensajeAutorId = ultimoMensajeAutorId?.takeIf { it.isNotBlank() },
    syncStatus = syncStatus.name,
    eliminadoLocalmente = eliminadoLocalmente,
    updatedAtMillis = updatedAtMillis
)

@Entity(
    tableName = "mensajes_chat",
    indices = [Index(value = ["chatId"])]
)
data class MensajeChatEntity(
    @PrimaryKey val id: String,
    val chatId: String,
    val autorId: String,
    val texto: String,
    val tipo: String,
    val url: String? = null,
    val fechaMillis: Long,
    val syncStatus: String = SyncStatus.SINCRONIZADO.name,
    val eliminadoLocalmente: Boolean = false,
    val updatedAtMillis: Long = 0L
) {
    fun toDomain(): MensajeChat = MensajeChat(
        id = id,
        autorId = autorId,
        texto = texto,
        tipo = TipoMensaje.fromString(tipo),
        url = url?.takeIf { it.isNotBlank() },
        fechaMillis = fechaMillis,
        syncStatus = SyncStatus.fromString(syncStatus)
    )
}

fun MensajeChat.toEntity(
    chatId: String,
    syncStatus: SyncStatus = this.syncStatus,
    eliminadoLocalmente: Boolean = false,
    updatedAtMillis: Long = System.currentTimeMillis()
): MensajeChatEntity = MensajeChatEntity(
    id = id,
    chatId = chatId,
    autorId = autorId,
    texto = texto,
    tipo = tipo.name,
    url = url?.takeIf { it.isNotBlank() },
    fechaMillis = fechaMillis,
    syncStatus = syncStatus.name,
    eliminadoLocalmente = eliminadoLocalmente,
    updatedAtMillis = updatedAtMillis
)

@Entity(
    tableName = "historias",
    indices = [
        Index(value = ["expiraMillis"]),
        Index(value = ["autorId"])
    ]
)
data class HistoriaEntity(
    @PrimaryKey val id: String,
    val autorId: String,
    val tipo: String,
    val texto: String,
    val imagenUrl: String? = null,
    val colorFondoArgb: Long,
    val fechaMillis: Long,
    val expiraMillis: Long,
    val vistaPorUids: List<String> = emptyList(),
    val syncStatus: String = SyncStatus.SINCRONIZADO.name,
    val eliminadoLocalmente: Boolean = false,
    val updatedAtMillis: Long = 0L
) {
    fun toDomain(): Historia = Historia(
        id = id,
        autorId = autorId,
        tipo = TipoHistoria.fromString(tipo),
        texto = texto,
        imagenUrl = imagenUrl?.takeIf { it.isNotBlank() },
        colorFondoArgb = colorFondoArgb,
        fechaMillis = fechaMillis,
        expiraMillis = expiraMillis,
        vistaPorUids = vistaPorUids,
        syncStatus = SyncStatus.fromString(syncStatus)
    )
}

fun Historia.toEntity(
    syncStatus: SyncStatus = this.syncStatus,
    eliminadoLocalmente: Boolean = false,
    updatedAtMillis: Long = System.currentTimeMillis()
): HistoriaEntity = HistoriaEntity(
    id = id,
    autorId = autorId,
    tipo = tipo.name,
    texto = texto,
    imagenUrl = imagenUrl?.takeIf { it.isNotBlank() },
    colorFondoArgb = colorFondoArgb,
    fechaMillis = fechaMillis,
    expiraMillis = expiraMillis,
    vistaPorUids = vistaPorUids,
    syncStatus = syncStatus.name,
    eliminadoLocalmente = eliminadoLocalmente,
    updatedAtMillis = updatedAtMillis
)

@Entity(tableName = "comunidades")
data class ComunidadEntity(
    @PrimaryKey val id: String,
    val nombre: String,
    val descripcion: String,
    val creadorId: String,
    val canalAvisosId: String,
    val gruposIds: List<String> = emptyList(),
    val miembros: List<String> = emptyList(),
    val fechaMillis: Long,
    val syncStatus: String = SyncStatus.SINCRONIZADO.name,
    val eliminadoLocalmente: Boolean = false,
    val updatedAtMillis: Long = 0L
) {
    fun toDomain(): Comunidad = Comunidad(
        id = id,
        nombre = nombre,
        descripcion = descripcion,
        creadorId = creadorId,
        canalAvisosId = canalAvisosId,
        gruposIds = gruposIds,
        miembros = miembros,
        fechaMillis = fechaMillis,
        syncStatus = SyncStatus.fromString(syncStatus)
    )
}

fun Comunidad.toEntity(
    syncStatus: SyncStatus = this.syncStatus,
    eliminadoLocalmente: Boolean = false,
    updatedAtMillis: Long = System.currentTimeMillis()
): ComunidadEntity = ComunidadEntity(
    id = id,
    nombre = nombre,
    descripcion = descripcion,
    creadorId = creadorId,
    canalAvisosId = canalAvisosId,
    gruposIds = gruposIds,
    miembros = miembros,
    fechaMillis = fechaMillis,
    syncStatus = syncStatus.name,
    eliminadoLocalmente = eliminadoLocalmente,
    updatedAtMillis = updatedAtMillis
)

@Entity(tableName = "invitaciones")
data class InvitacionEntity(
    @PrimaryKey val codigo: String,
    val creadaPor: String,
    val usada: Boolean,
    val rolAsignado: String,
    val syncStatus: String = SyncStatus.SINCRONIZADO.name,
    val eliminadoLocalmente: Boolean = false,
    val updatedAtMillis: Long = 0L
) {
    fun toDomain(): Invitacion = Invitacion(
        codigo = codigo,
        creadaPor = creadaPor,
        usada = usada,
        rolAsignado = RolUsuario.fromString(rolAsignado),
        syncStatus = SyncStatus.fromString(syncStatus)
    )
}

fun Invitacion.toEntity(
    syncStatus: SyncStatus = this.syncStatus,
    eliminadoLocalmente: Boolean = false,
    updatedAtMillis: Long = System.currentTimeMillis()
): InvitacionEntity = InvitacionEntity(
    codigo = codigo,
    creadaPor = creadaPor,
    usada = usada,
    rolAsignado = rolAsignado.name,
    syncStatus = syncStatus.name,
    eliminadoLocalmente = eliminadoLocalmente,
    updatedAtMillis = updatedAtMillis
)

/**
 * Cola persistente (Outbox) de operaciones pendientes hacia Firestore.
 */
@Entity(
    tableName = "sync_operations",
    indices = [
        Index(value = ["status"]),
        Index(value = ["entityType", "entityId"])
    ]
)
data class SyncOperationEntity(
    @PrimaryKey val id: String,
    val entityType: String,
    val entityId: String,
    val parentId: String? = null,
    val operationType: String,
    val payloadJson: String,
    val ownerLocalUid: String,
    val status: String = SyncStatus.PENDIENTE.name,
    val retryCount: Int = 0,
    val lastError: String? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

/**
 * Cola persistente de archivos locales pendientes de subir a Firebase Storage.
 */
@Entity(
    tableName = "pending_uploads",
    indices = [
        Index(value = ["status"]),
        Index(value = ["entityType", "entityId"])
    ]
)
data class PendingUploadEntity(
    @PrimaryKey val id: String,
    val entityType: String,
    val entityId: String,
    val parentId: String? = null,
    val ownerLocalUid: String,
    val localFilePath: String,
    val storagePath: String,
    val remoteDownloadUrl: String? = null,
    val status: String = SyncStatus.PENDIENTE.name,
    val retryCount: Int = 0,
    val lastError: String? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)
