package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import com.example.core.Constantes
import com.example.core.NetworkMonitor
import com.example.core.SupabaseErrorMapper
import com.example.core.SyncManager
import com.example.data.local.PendingUploadDao
import com.example.data.local.PendingUploadEntity
import com.example.data.local.SesionLocalDao
import com.example.data.remote.supabase.SupabaseClient
import com.example.domain.model.EstadoSubida
import com.example.domain.model.SyncEntityType
import com.example.domain.model.SyncStatus
import com.example.domain.repository.StorageRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StorageRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val supabase: SupabaseClient,
    private val networkMonitor: NetworkMonitor,
    private val sesionLocalDao: SesionLocalDao,
    private val pendingUploadDao: PendingUploadDao
) : StorageRepository {

    override fun subirArchivoPublicacion(
        publicacionId: String,
        uri: Uri,
        extension: String
    ): Flow<EstadoSubida> {
        val extLimpia = extension.trim().lowercase().ifEmpty { "bin" }
        val nombreArchivo = "archivo.$extLimpia"
        val ruta = "${Constantes.STORAGE_PUBLICACIONES}/$publicacionId/$nombreArchivo"
        return subirUriConCola(
            entityType = SyncEntityType.PUBLICACION.name,
            entityId = publicacionId,
            parentId = null,
            rutaStorage = ruta,
            uri = uri,
            tamanoMaximoBytes = Constantes.MAX_DOC_SIZE_BYTES
        )
    }

    override fun subirImagenChat(
        chatId: String,
        mensajeId: String,
        uri: Uri
    ): Flow<EstadoSubida> {
        val ruta = "${Constantes.STORAGE_CHATS}/$chatId/$mensajeId.jpg"
        return subirUriConCola(
            entityType = SyncEntityType.MENSAJE.name,
            entityId = mensajeId,
            parentId = chatId,
            rutaStorage = ruta,
            uri = uri,
            tamanoMaximoBytes = Constantes.MAX_IMAGE_SIZE_BYTES,
            comprimirImagen = true
        )
    }

    override fun subirImagenHistoria(historiaId: String, uri: Uri): Flow<EstadoSubida> {
        val ruta = "${Constantes.STORAGE_HISTORIAS}/$historiaId.jpg"
        return subirUriConCola(
            entityType = SyncEntityType.HISTORIA.name,
            entityId = historiaId,
            parentId = null,
            rutaStorage = ruta,
            uri = uri,
            tamanoMaximoBytes = Constantes.MAX_IMAGE_SIZE_BYTES,
            comprimirImagen = true
        )
    }

    override fun subirFotoPerfil(uid: String, uri: Uri): Flow<EstadoSubida> {
        val remoteUid = supabase.currentUserId ?: uid
        val ruta = "${Constantes.STORAGE_PERFILES}/$remoteUid"
        return subirUriConCola(
            entityType = SyncEntityType.PERFIL_PUBLICO.name,
            entityId = uid,
            parentId = null,
            rutaStorage = ruta,
            uri = uri,
            tamanoMaximoBytes = Constantes.MAX_IMAGE_SIZE_BYTES,
            comprimirImagen = true
        )
    }

    private fun subirUriConCola(
        entityType: String,
        entityId: String,
        parentId: String?,
        rutaStorage: String,
        uri: Uri,
        tamanoMaximoBytes: Long,
        comprimirImagen: Boolean = false
    ): Flow<EstadoSubida> = channelFlow {
        val tamano = obtenerTamanoArchivo(uri)
        if (!comprimirImagen && tamano != null && tamano > tamanoMaximoBytes) {
            val mbMax = tamanoMaximoBytes / (1024 * 1024)
            send(EstadoSubida.Error("El archivo supera el tamaño máximo permitido ($mbMax MB)."))
            return@channelFlow
        }

        send(EstadoSubida.EnProgreso(10))

        // Guardar siempre copia persistente en filesDir/deptboard_media para soportar modo offline y reintentos
        val archivoLocal = withContext(Dispatchers.IO) {
            if (comprimirImagen) {
                guardarImagenChatOptimizada(rutaStorage, uri, tamanoMaximoBytes)
            } else {
                guardarCopiaLocal(rutaStorage, uri, tamanoMaximoBytes)
            }
        }
        if (archivoLocal == null) {
            send(EstadoSubida.Error("No se pudo guardar el archivo localmente o supera el límite permitido."))
            return@channelFlow
        }

        val uriLocal = Uri.fromFile(archivoLocal).toString()
        val ownerLocalUid = sesionLocalDao.obtenerUid() ?: supabase.currentUserId.orEmpty()
        val uploadId = "up_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val ahora = System.currentTimeMillis()
        val estadoInicial = if (supabase.currentUserId != null) SyncStatus.PENDIENTE.name else SyncStatus.ESPERANDO_AUTH.name

        pendingUploadDao.upsert(
            PendingUploadEntity(
                id = uploadId,
                entityType = entityType,
                entityId = entityId,
                parentId = parentId,
                ownerLocalUid = ownerLocalUid,
                localFilePath = archivoLocal.absolutePath,
                storagePath = rutaStorage,
                remoteDownloadUrl = null,
                status = estadoInicial,
                retryCount = 0,
                lastError = null,
                createdAtMillis = ahora,
                updatedAtMillis = ahora
            )
        )

        if (!networkMonitor.estaConectadoAhora() ||
            supabase.currentUserId == null ||
            !supabase.config.estaConfigurado
        ) {
            send(EstadoSubida.EnProgreso(100))
            send(EstadoSubida.Completada(uriLocal))
            return@channelFlow
        }

        val contentType = resolverContentType(rutaStorage, entityType)
        try {
            val remoteUrl = supabase.uploadFile(
                storagePath = rutaStorage,
                file = archivoLocal,
                contentType = contentType,
                onProgress = { pct -> trySend(EstadoSubida.EnProgreso(pct.coerceIn(15, 99))) }
            )
            pendingUploadDao.actualizarEstado(
                id = uploadId,
                status = SyncManager.ESTADO_COMPLETADO,
                remoteUrl = remoteUrl,
                lastError = null,
                retryCount = 0,
                updatedAt = System.currentTimeMillis()
            )
            send(EstadoSubida.EnProgreso(100))
            send(EstadoSubida.Completada(remoteUrl))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = SupabaseErrorMapper.mapearError(e)
            pendingUploadDao.actualizarEstado(
                id = uploadId,
                status = SyncStatus.PENDIENTE.name,
                remoteUrl = null,
                lastError = msg,
                retryCount = 1,
                updatedAt = System.currentTimeMillis()
            )
            if (archivoLocal.exists()) {
                send(EstadoSubida.Completada(uriLocal))
            } else {
                send(EstadoSubida.Error(msg))
            }
        }
    }

    private fun resolverContentType(storagePath: String, entityType: String): String {
        return when (storagePath.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "pdf" -> "application/pdf"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            else -> if (entityType == SyncEntityType.PUBLICACION.name) {
                "application/octet-stream"
            } else {
                "image/jpeg"
            }
        }
    }

    /**
     * Reduce las fotos del chat antes de copiarlas a la cola persistente y subirlas.
     * Limita el lado mayor a 1600 px y codifica JPEG con calidad 82 para reducir
     * notablemente el tráfico móvil sin degradar excesivamente la imagen.
     */
    private fun guardarImagenChatOptimizada(
        rutaRelativa: String,
        uriOrigen: Uri,
        tamanoMaximoBytes: Long
    ): File? {
        val dirBase = File(context.filesDir, "deptboard_media")
        val destino = File(dirBase, rutaRelativa)

        return runCatching {
            val directorio = destino.parentFile
                ?: throw IllegalStateException("No se pudo determinar el directorio de destino.")
            if (!directorio.exists() && !directorio.mkdirs()) {
                throw IllegalStateException("No se pudo crear el directorio local para guardar la imagen.")
            }
            if (!directorio.isDirectory || !directorio.canWrite()) {
                throw IllegalStateException("El directorio local no permite guardar imágenes.")
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uriOrigen)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            } ?: return@runCatching null

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return@runCatching guardarCopiaLocal(rutaRelativa, uriOrigen, tamanoMaximoBytes)
            }

            val maxDimension = 1600
            var sampleSize = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sampleSize * 2) >= maxDimension) {
                sampleSize *= 2
            }

            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = context.contentResolver.openInputStream(uriOrigen)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return@runCatching guardarCopiaLocal(rutaRelativa, uriOrigen, tamanoMaximoBytes)

            var bitmapFinal: Bitmap = bitmap
            var bitmapRotado: Bitmap? = null
            try {
                val orientacion = context.contentResolver.openInputStream(uriOrigen)?.use {
                    ExifInterface(it).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL

                val matriz = Matrix().apply {
                    when (orientacion) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
                        ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
                        ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
                        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
                        ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
                        ExifInterface.ORIENTATION_TRANSPOSE -> {
                            postRotate(90f)
                            postScale(-1f, 1f)
                        }
                        ExifInterface.ORIENTATION_TRANSVERSE -> {
                            postRotate(270f)
                            postScale(-1f, 1f)
                        }
                    }
                }
                if (!matriz.isIdentity) {
                    bitmapRotado = Bitmap.createBitmap(
                        bitmap, 0, 0, bitmap.width, bitmap.height, matriz, true
                    )
                    bitmapFinal = bitmapRotado!!
                }

                val factor = minOf(1f, maxDimension.toFloat() / maxOf(bitmapFinal.width, bitmapFinal.height))
                val salida = if (factor < 1f) {
                    Bitmap.createScaledBitmap(
                        bitmapFinal,
                        (bitmapFinal.width * factor).toInt().coerceAtLeast(1),
                        (bitmapFinal.height * factor).toInt().coerceAtLeast(1),
                        true
                    )
                } else {
                    bitmapFinal
                }

                try {
                    FileOutputStream(destino).use { output ->
                        if (!salida.compress(Bitmap.CompressFormat.JPEG, 82, output)) {
                            destino.delete()
                            return@runCatching guardarCopiaLocal(rutaRelativa, uriOrigen, tamanoMaximoBytes)
                        }
                    }
                    if (destino.length() > tamanoMaximoBytes) {
                        destino.delete()
                        return@runCatching null
                    }
                    if (destino.exists() && destino.length() > 0L) destino else null
                } finally {
                    if (salida !== bitmapFinal && salida !== bitmap) salida.recycle()
                }
            } finally {
                if (bitmapRotado != null && bitmapRotado !== bitmap) bitmapRotado.recycle()
                bitmap.recycle()
            }
        }.getOrNull()
    }

    private fun guardarCopiaLocal(
        rutaRelativa: String,
        uriOrigen: Uri,
        tamanoMaximoBytes: Long
    ): File? {
        return runCatching {
            val dirBase = File(context.filesDir, "deptboard_media")
            val destino = File(dirBase, rutaRelativa)
            val directorio = destino.parentFile
                ?: throw IllegalStateException("No se pudo determinar el directorio de destino.")
            if (!directorio.exists() && !directorio.mkdirs()) {
                throw IllegalStateException("No se pudo crear el directorio local para guardar el archivo.")
            }
            if (!directorio.isDirectory || !directorio.canWrite()) {
                throw IllegalStateException("El directorio local no permite guardar archivos.")
            }

            context.contentResolver.openInputStream(uriOrigen)?.use { input ->
                var totalCopiado = 0L
                val buffer = ByteArray(8192)
                destino.outputStream().use { output ->
                    while (true) {
                        val leidos = input.read(buffer)
                        if (leidos <= 0) break
                        totalCopiado += leidos
                        if (totalCopiado > tamanoMaximoBytes) {
                            destino.delete()
                            return null
                        }
                        output.write(buffer, 0, leidos)
                    }
                }
            } ?: return null

            if (destino.exists() && destino.length() > 0L) destino else null
        }.getOrNull()
    }

    private fun obtenerTamanoArchivo(uri: Uri): Long? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (cursor.moveToFirst() && sizeIndex != -1) {
                        cursor.getLong(sizeIndex)
                    } else null
                }
        }.getOrNull()
    }
}
