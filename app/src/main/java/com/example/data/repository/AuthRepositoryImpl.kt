package com.example.data.repository

import androidx.room.withTransaction
import com.example.core.Constantes
import com.example.core.DeptBoardException
import com.example.core.NetworkMonitor
import com.example.core.OperationType
import com.example.core.PasswordHasher
import com.example.core.handleFirestoreError
import com.example.data.local.DeptBoardDatabase
import com.example.data.local.DeptBoardDatabaseSeeder
import com.example.data.local.InvitacionDao
import com.example.data.local.PerfilPublicoDao
import com.example.data.local.SesionLocalDao
import com.example.data.local.SesionLocalEntity
import com.example.data.local.UsuarioDao
import com.example.data.local.UsuarioEntity
import com.example.data.local.toEntity
import com.example.data.remote.InvitacionDto
import com.example.data.remote.UsuarioDto
import com.example.domain.model.RolUsuario
import com.example.domain.model.Usuario
import com.example.domain.repository.AuthRepository
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val auth: FirebaseAuth,
    private val db: FirebaseFirestore,
    private val messaging: FirebaseMessaging,
    private val localDb: DeptBoardDatabase,
    private val seeder: DeptBoardDatabaseSeeder,
    private val sesionLocalDao: SesionLocalDao,
    private val usuarioDao: UsuarioDao,
    private val perfilPublicoDao: PerfilPublicoDao,
    private val invitacionDao: InvitacionDao,
    private val networkMonitor: NetworkMonitor
) : AuthRepository {

    @Volatile
    private var uidCache: String? = null

    override fun observarUidSesion(): Flow<String?> =
        sesionLocalDao.observarUid()
            .onStart {
                seeder.asegurarDatosIniciales()
                val localUid = sesionLocalDao.obtenerUid()
                val fbUid = auth.currentUser?.uid
                if (localUid == null && fbUid != null) {
                    sesionLocalDao.guardarSesion(SesionLocalEntity(uid = fbUid))
                    uidCache = fbUid
                } else {
                    uidCache = localUid ?: fbUid
                }
            }
            .onEach { uid -> uidCache = uid }

    override fun obtenerUidActual(): String? = uidCache ?: auth.currentUser?.uid

    override suspend fun iniciarSesion(username: String, password: String): Result<Usuario> {
        return try {
            seeder.asegurarDatosIniciales()
            val usernameLimpio = username.trim().lowercase()
            val usuarioLocal = usuarioDao.obtenerPorUsername(usernameLimpio)

            // Si hay red y el usuario es remoto (o aún no está en caché local), intentar Firebase Auth primero
            if (networkMonitor.estaConectadoAhora() && (usuarioLocal == null || usuarioLocal.esCuentaFirebase)) {
                val resultadoFirebase = intentarLoginFirebase(usernameLimpio, password, usuarioLocal)
                if (resultadoFirebase != null) {
                    return resultadoFirebase
                }
            }

            // Validación local persistente (funciona sin conexión y para el admin inicial Yandry)
            if (usuarioLocal != null &&
                PasswordHasher.verificar(password, usuarioLocal.passwordSalt, usuarioLocal.passwordHash)
            ) {
                if (!usuarioLocal.activo) {
                    cerrarSesion()
                    return Result.failure(DeptBoardException.CuentaDesactivada())
                }
                guardarSesionLocal(usuarioLocal.uid)
                return Result.success(usuarioLocal.toDomain())
            }

            Result.failure(Exception("Usuario o contraseña incorrectos"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, Constantes.COLECCION_USUARIOS, auth)
            Result.failure(e)
        }
    }

    private suspend fun intentarLoginFirebase(
        usernameLimpio: String,
        password: String,
        usuarioLocal: UsuarioEntity?
    ): Result<Usuario>? {
        return try {
            val emailSintetico = Constantes.construirEmailSintetico(usernameLimpio)
            val authRes = runCatching {
                auth.signInWithEmailAndPassword(emailSintetico, password).await()
            }.getOrElse { error ->
                if (error is FirebaseAuthInvalidUserException || error is FirebaseAuthInvalidCredentialsException) {
                    runCatching {
                        val createRes = auth.createUserWithEmailAndPassword(emailSintetico, password).await()
                        val uid = createRes.user?.uid
                        if (uid != null) {
                            val rolAdmin = if (usernameLimpio == PasswordHasher.INITIAL_ADMIN_USERNAME) "ADMIN" else (usuarioLocal?.rol ?: "MIEMBRO")
                            val nombreVis = if (usernameLimpio == PasswordHasher.INITIAL_ADMIN_USERNAME) "Yandry" else usuarioLocal?.nombreVisible
                            val userDoc = mapOf(
                                "username" to usernameLimpio,
                                "rol" to rolAdmin,
                                "fechaAlta" to FieldValue.serverTimestamp(),
                                "activo" to true,
                                "nombreVisible" to (nombreVis ?: usernameLimpio)
                            )
                            db.collection(Constantes.COLECCION_USUARIOS).document(uid).set(userDoc).await()
                            val perfilDoc = mapOf(
                                "username" to usernameLimpio,
                                "rol" to rolAdmin,
                                "nombreVisible" to (nombreVis ?: usernameLimpio)
                            )
                            db.collection(Constantes.COLECCION_PERFILES_PUBLICOS).document(uid).set(perfilDoc).await()
                        }
                        createRes
                    }.getOrNull()
                } else {
                    null
                }
            } ?: return null

            val uid = authRes.user?.uid
                ?: return Result.failure(Exception("Usuario o contraseña incorrectos"))

            val usuarioRemoto = runCatching {
                val snap = db.collection(Constantes.COLECCION_USUARIOS).document(uid).get().await()
                snap.toObject(
                    UsuarioDto::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.toDomain()
            }.getOrNull() ?: usuarioLocal?.toDomain()

            if (usuarioRemoto == null || !usuarioRemoto.activo) {
                cerrarSesion()
                return Result.failure(DeptBoardException.CuentaDesactivada())
            }

            val (salt, hash) = PasswordHasher.generarHash(password)
            val entity = usuarioRemoto.toEntity(
                passwordSalt = salt,
                passwordHash = hash,
                esCuentaFirebase = true
            )
            usuarioDao.upsert(entity)
            perfilPublicoDao.upsert(entity.toPerfilPublicoEntity())
            guardarSesionLocal(usuarioRemoto.uid)
            Result.success(usuarioRemoto)
        } catch (e: CancellationException) {
            throw e
        } catch (_: FirebaseAuthInvalidCredentialsException) {
            null
        } catch (_: FirebaseAuthInvalidUserException) {
            null
        } catch (_: FirebaseAuthException) {
            null
        } catch (_: FirebaseNetworkException) {
            null
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, Constantes.COLECCION_USUARIOS, auth)
            null
        }
    }

    override suspend fun registrarConInvitacion(
        username: String,
        password: String,
        codigoInvitacion: String
    ): Result<Usuario> {
        return try {
            seeder.asegurarDatosIniciales()
            val usernameLimpio = username.trim().lowercase()
            val codigoLimpio = codigoInvitacion.trim().uppercase()

            if (usuarioDao.obtenerPorUsername(usernameLimpio) != null) {
                return Result.failure(DeptBoardException.UsernameOcupado())
            }

            val invLocal = invitacionDao.obtenerPorCodigo(codigoLimpio)

            // Si estamos online y la invitación no es exclusivamente local, intentar registro en Firebase
            if (networkMonitor.estaConectadoAhora() && invLocal == null) {
                val remoto = intentarRegistroFirebase(usernameLimpio, password, codigoLimpio)
                if (remoto != null) {
                    return remoto
                }
            }

            // Registro atómico en Room (funciona sin conexión e invitaciones generadas localmente)
            val usuarioCreado = localDb.withTransaction {
                if (usuarioDao.obtenerPorUsername(usernameLimpio) != null) {
                    throw DeptBoardException.UsernameOcupado()
                }
                val invTx = invitacionDao.obtenerPorCodigo(codigoLimpio)
                    ?: throw DeptBoardException.InvitacionInvalida("El código de invitación no existe.")
                if (invTx.usada) {
                    throw DeptBoardException.InvitacionInvalida("Este código de invitación ya fue utilizado.")
                }

                val nuevoUid = "usr_${UUID.randomUUID().toString().replace("-", "").take(18)}"
                val (salt, hash) = PasswordHasher.generarHash(password)
                val ahora = System.currentTimeMillis()
                val entity = UsuarioEntity(
                    uid = nuevoUid,
                    username = usernameLimpio,
                    rol = RolUsuario.fromString(invTx.rolAsignado).name,
                    fechaAltaMillis = ahora,
                    activo = true,
                    nombreVisible = null,
                    fotoUrl = null,
                    fcmToken = null,
                    passwordSalt = salt,
                    passwordHash = hash,
                    esCuentaFirebase = false
                )

                usuarioDao.upsert(entity)
                perfilPublicoDao.upsert(entity.toPerfilPublicoEntity())
                invitacionDao.marcarUsada(codigoLimpio)
                sesionLocalDao.guardarSesion(SesionLocalEntity(uid = nuevoUid))
                uidCache = nuevoUid
                entity.toDomain()
            }

            Result.success(usuarioCreado)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, Constantes.COLECCION_USUARIOS, auth)
            Result.failure(e)
        }
    }

    private suspend fun intentarRegistroFirebase(
        usernameLimpio: String,
        password: String,
        codigoLimpio: String
    ): Result<Usuario>? {
        return try {
            val invRef = db.collection(Constantes.COLECCION_INVITACIONES).document(codigoLimpio)
            val invSnap = invRef.get().await()
            val invDto = invSnap.toObject(
                InvitacionDto::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            if (invDto == null || !invSnap.exists()) {
                return null
            }
            if (invDto.usada) {
                return Result.failure(
                    DeptBoardException.InvitacionInvalida("Este código de invitación ya fue utilizado.")
                )
            }

            val emailSintetico = Constantes.construirEmailSintetico(usernameLimpio)
            val authResult = auth.createUserWithEmailAndPassword(emailSintetico, password).await()
            val firebaseUser = authResult.user
                ?: return Result.failure(Exception("No se pudo crear la cuenta."))
            val uid = firebaseUser.uid

            try {
                val rolAsignado = db.runTransaction { transaction ->
                    val snapTx = transaction.get(invRef)
                    val dtoTx = snapTx.toObject(InvitacionDto::class.java)
                        ?: throw DeptBoardException.InvitacionInvalida("Código de invitación no encontrado.")
                    if (dtoTx.usada) {
                        throw DeptBoardException.InvitacionInvalida("El código ya fue usado por otro usuario.")
                    }

                    val rolStr = RolUsuario.fromString(dtoTx.rolAsignado).name
                    val usuarioRef = db.collection(Constantes.COLECCION_USUARIOS).document(uid)
                    val perfilRef = db.collection(Constantes.COLECCION_PERFILES_PUBLICOS).document(uid)
                    val registroRef = db.collection(Constantes.COLECCION_REGISTROS).document(uid)

                    transaction.set(
                        usuarioRef,
                        mapOf(
                            "username" to usernameLimpio,
                            "rol" to rolStr,
                            "fechaAlta" to FieldValue.serverTimestamp(),
                            "activo" to true
                        )
                    )
                    transaction.set(
                        perfilRef,
                        mapOf("username" to usernameLimpio, "rol" to rolStr)
                    )
                    transaction.set(registroRef, mapOf("codigo" to codigoLimpio))
                    transaction.update(invRef, mapOf("usada" to true))
                    RolUsuario.fromString(rolStr)
                }.await()

                val ahora = System.currentTimeMillis()
                val usuario = Usuario(
                    uid = uid,
                    username = usernameLimpio,
                    rol = rolAsignado,
                    fechaAltaMillis = ahora,
                    activo = true
                )
                val (salt, hash) = PasswordHasher.generarHash(password)
                val entity = usuario.toEntity(
                    passwordSalt = salt,
                    passwordHash = hash,
                    esCuentaFirebase = true
                )
                usuarioDao.upsert(entity)
                perfilPublicoDao.upsert(entity.toPerfilPublicoEntity())
                guardarSesionLocal(uid)
                Result.success(usuario)
            } catch (txError: Exception) {
                withContext(NonCancellable) {
                    runCatching { firebaseUser.delete().await() }
                    runCatching { auth.signOut() }
                }
                throw txError
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthException) {
            if (e.errorCode == "ERROR_OPERATION_NOT_ALLOWED" || e.errorCode == "ERROR_NETWORK_REQUEST_FAILED") {
                null
            } else {
                Result.failure(e)
            }
        } catch (_: FirebaseNetworkException) {
            null
        }
    }

    override suspend fun verificarUsuarioActivo(): Result<Usuario?> {
        return try {
            seeder.asegurarDatosIniciales()
            val uid = sesionLocalDao.obtenerUid() ?: auth.currentUser?.uid
            if (uid.isNullOrBlank()) {
                uidCache = null
                return Result.success(null)
            }

            guardarSesionLocal(uid)

            if (auth.currentUser?.uid == uid && networkMonitor.estaConectadoAhora()) {
                runCatching {
                    val snap = db.collection(Constantes.COLECCION_USUARIOS).document(uid).get().await()
                    val remoto = snap.toObject(
                        UsuarioDto::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )?.toDomain()
                    if (remoto != null) {
                        val existente = usuarioDao.obtenerPorUid(uid)
                        val entity = remoto.toEntity(
                            passwordSalt = existente?.passwordSalt,
                            passwordHash = existente?.passwordHash,
                            esCuentaFirebase = true
                        )
                        usuarioDao.upsert(entity)
                        perfilPublicoDao.upsert(entity.toPerfilPublicoEntity())
                    }
                }
            }

            val usuario = usuarioDao.obtenerPorUid(uid)?.toDomain()
            if (usuario == null || !usuario.activo) {
                cerrarSesion()
                return Result.failure(DeptBoardException.CuentaDesactivada())
            }
            Result.success(usuario)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, Constantes.COLECCION_USUARIOS, auth)
            Result.failure(e)
        }
    }

    override suspend fun cambiarPassword(passwordActual: String, passwordNueva: String): Result<Unit> {
        return try {
            val uid = obtenerUidActual()
                ?: return Result.failure(DeptBoardException.SinPermiso("Sesión no iniciada."))
            val local = usuarioDao.obtenerPorUid(uid)

            val fbUser = auth.currentUser
            if (fbUser != null && fbUser.uid == uid && networkMonitor.estaConectadoAhora()) {
                val email = fbUser.email
                    ?: return Result.failure(IllegalStateException("Cuenta sin identificador de acceso."))
                val credential = EmailAuthProvider.getCredential(email, passwordActual)
                fbUser.reauthenticate(credential).await()
                fbUser.updatePassword(passwordNueva).await()
            } else {
                if (local == null ||
                    !PasswordHasher.verificar(passwordActual, local.passwordSalt, local.passwordHash)
                ) {
                    return Result.failure(Exception("La contraseña actual no es correcta."))
                }
            }

            val (nuevoSalt, nuevoHash) = PasswordHasher.generarHash(passwordNueva)
            usuarioDao.actualizarPassword(uid, nuevoSalt, nuevoHash)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthInvalidCredentialsException) {
            Result.failure(Exception("La contraseña actual no es correcta."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun cerrarSesion() {
        withContext(NonCancellable) {
            uidCache = null
            runCatching { sesionLocalDao.limpiarSesion() }
            runCatching { messaging.unsubscribeFromTopic(Constantes.TOPICO_PUBLICACIONES_OFICIALES).await() }
            runCatching { messaging.unsubscribeFromTopic(Constantes.TOPICO_CHAT_GENERAL).await() }
            runCatching { auth.signOut() }
        }
    }

    private suspend fun guardarSesionLocal(uid: String) {
        uidCache = uid
        sesionLocalDao.guardarSesion(SesionLocalEntity(uid = uid))
    }
}
