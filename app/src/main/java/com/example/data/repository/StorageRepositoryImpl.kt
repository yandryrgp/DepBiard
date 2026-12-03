package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.core.Constantes
import com.example.core.FirebaseErrorMapper
import com.example.core.NetworkMonitor
import com.example.domain.model.EstadoSubida
import com.example.domain.repository.StorageRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.storage.FirebaseStorage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StorageRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val auth: FirebaseAuth,
    private val storage: FirebaseStorage,
    private val networkMonitor: NetworkMonitor
) : StorageRepository {

    override fun subirArchivoPublicacion(
        publicacionId: String,
        uri: Uri,
        extension: String
    ): Flow<EstadoSubida> {
        val extLimpia = extension.trim().lowercase().ifEmpty { "bin" }
        val nombreArchivo = "archivo.$extLimpia"
        val ruta = "${Constantes.STORAGE_PUBLICACIONES}/$publicacionId/$nombreArchivo"
        return subirUriConFallbackLocal(ruta, uri, Constantes.MAX_DOC_SIZE_BYTES)
    }

    override fun subirImagenChat(
        chatId: String,
        mensajeId: String,
        uri: Uri
    ): Flow<EstadoSubida> {
        val ruta = "${Constantes.STORAGE_CHATS}/$chatId/$mensajeId.jpg"
        return subirUriConFallbackLocal(ruta, uri, Constantes.MAX_IMAGE_SIZE_BYTES)
    }

    override fun subirFotoPerfil(uid: String, uri: Uri): Flow<EstadoSubida> {
        val ruta = "${Constantes.STORAGE_PERFILES}/$uid.jpg"
        return subirUriConFallbackLocal(ruta, uri, Constantes.MAX_IMAGE_SIZE_BYTES)
    }

    private fun subirUriConFallbackLocal(
        rutaStorage: String,
        uri: Uri,
        tamanoMaximoBytes: Long
    ): Flow<EstadoSubida> = callbackFlow {
        val tamano = obtenerTamanoArchivo(uri)
        if (tamano != null && tamano > tamanoMaximoBytes) {
            val mbMax = tamanoMaximoBytes / (1024 * 1024)
            trySend(EstadoSubida.Error("El archivo supera el tamaño máximo permitido ($mbMax MB)."))
            close()
            return@callbackFlow
        }

        trySend(EstadoSubida.EnProgreso(10))

        // Guardar siempre copia persistente en almacenamiento interno privado para funcionar sin conexión
        val archivoLocal = guardarCopiaLocal(rutaStorage, uri, tamanoMaximoBytes)
        if (archivoLocal == null) {
            trySend(EstadoSubida.Error("No se pudo guardar el archivo localmente o supera el límite permitido."))
            close()
            return@callbackFlow
        }
        val uriLocal = Uri.fromFile(archivoLocal).toString()

        // Si no hay conexión o sesión Firebase Auth activa, completar con la ruta local persistente
        if (!networkMonitor.estaConectadoAhora() || auth.currentUser == null) {
            trySend(EstadoSubida.EnProgreso(100))
            trySend(EstadoSubida.Completada(uriLocal))
            close()
            return@callbackFlow
        }

        val ref = storage.reference.child(rutaStorage)
        val uploadTask = ref.putFile(Uri.fromFile(archivoLocal))

        uploadTask.addOnProgressListener { snapshot ->
            val total = snapshot.totalByteCount
            val porcentaje = if (total > 0) {
                ((snapshot.bytesTransferred * 100) / total).toInt().coerceIn(15, 99)
            } else {
                35
            }
            trySend(EstadoSubida.EnProgreso(porcentaje))
        }.addOnSuccessListener {
            ref.downloadUrl.addOnSuccessListener { downloadUri ->
                trySend(EstadoSubida.Completada(downloadUri.toString()))
                close()
            }.addOnFailureListener {
                trySend(EstadoSubida.Completada(uriLocal))
                close()
            }
        }.addOnFailureListener { e ->
            // Si falla la nube pero la copia local ya está persistida, permitir continuar sin bloqueo
            if (archivoLocal.exists()) {
                trySend(EstadoSubida.Completada(uriLocal))
            } else {
                trySend(EstadoSubida.Error(FirebaseErrorMapper.mapearError(e)))
            }
            close()
        }

        awaitClose {
            if (uploadTask.isInProgress) {
                uploadTask.cancel()
            }
        }
    }

    private fun guardarCopiaLocal(
        rutaRelativa: String,
        uriOrigen: Uri,
        tamanoMaximoBytes: Long
    ): File? {
        return runCatching {
            val dirBase = File(context.filesDir, "deptboard_media")
            val destino = File(dirBase, rutaRelativa)
            destino.parentFile?.mkdirs()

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
