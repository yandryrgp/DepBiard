package com.example.data.repository

import androidx.room.withTransaction
import com.example.core.Constantes
import com.example.core.DeptBoardException
import com.example.core.NetworkMonitor
import com.example.core.OperationType
import com.example.core.PasswordHasher
import com.example.core.SyncManager
import com.example.core.logSupabaseError
import com.example.data.local.DeptBoardDatabase
import com.example.data.local.DeptBoardDatabaseSeeder
import com.example.data.local.InvitacionDao
import com.example.data.local.PerfilPublicoDao
import com.example.data.local.SesionLocalDao
import com.example.data.local.SesionLocalEntity
import com.example.data.local.UsuarioDao
import com.example.data.local.UsuarioEntity
import com.example.data.local.toEntity
import com.example.data.remote.supabase.BootstrapAdminParams
import com.example.data.remote.supabase.ReclamarInvitacionParams
import com.example.data.remote.supabase.SupabaseClient
import com.example.data.remote.supabase.SupabaseRealtimeSync
import com.example.data.remote.supabase.SupabaseUsuarioDto
import com.example.domain.model.RolUsuario
import com.example.domain.model.SyncStatus
import com.example.domain.model.Usuario
import com.example.domain.repository.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val supabase: SupabaseClient,
    private val realtimeSync: SupabaseRealtimeSync,
    private val localDb: DeptBoardDatabase,
    private val seeder: DeptBoardDatabaseSeeder,
    private val sesionLocalDao: SesionLocalDao,
    private val usuarioDao: UsuarioDao,
    private val perfilPublicoDao: PerfilPublicoDao,
    private val invitacionDao: InvitacionDao,
    private val networkMonitor: NetworkMonitor,
    private val syncManager: SyncManager
) : AuthRepository {

    @Volatile
    private var uidCache: String? = null

    override fun observarUidSesion(): Flow<String?> =
        sesionLocalDao.observarUid()
            .onStart {
                seeder.asegurarDatosIniciales()
                supabase.sessionStore.awaitLoaded()
                var localUid = sesionLocalDao.obtenerUid()
                val remoteUid = supabase.currentUserId
                val userEmail = supabase.currentUserEmail
                if (remoteUid != null) {
                    val adminLocal = usuarioDao.obtenerPorUid(PasswordHasher.INITIAL_ADMIN_UID)
                    val esYandry = userEmail?.contains("yandry", ignoreCase = true) == true ||
                        userEmail.equals(Constantes.construirEmailSintetico(PasswordHasher.INITIAL_ADMIN_USERNAME), ignoreCase = true) ||
                        localUid == PasswordHasher.INITIAL_ADMIN_UID ||
                        localUid == remoteUid
                    if (adminLocal != null && esYandry) {
                        if (adminLocal.remoteUid != remoteUid || !adminLocal.esCuentaRemota) {
                            val linked = adminLocal.copy(
                                esCuentaRemota = true,
                                remoteUid = remoteUid,
                                syncStatus = SyncStatus.SINCRONIZADO.name,
                                updatedAtMillis = System.currentTimeMillis()
                            )
                            usuarioDao.upsert(linked)
                            perfilPublicoDao.upsert(linked.toPerfilPublicoEntity())
                            perfilPublicoDao.upsert(linked.toPerfilPublicoEntity().copy(uid = remoteUid))
                        }
                        if (localUid == null || localUid == remoteUid) {
                            sesionLocalDao.guardarSesion(SesionLocalEntity(uid = PasswordHasher.INITIAL_ADMIN_UID))
                            localUid = PasswordHasher.INITIAL_ADMIN_UID
                        }
                    }
                }
                if (localUid == null && remoteUid != null) {
                    val existente = usuarioDao.obtenerPorRemoteUid(remoteUid)
                        ?: usuarioDao.obtenerPorUid(remoteUid)
                    val resuelto = existente?.uid ?: remoteUid
                    sesionLocalDao.guardarSesion(SesionLocalEntity(uid = resuelto))
                    uidCache = resuelto
                } else {
                    uidCache = localUid ?: remoteUid
                }
            }
            .onEach { uid -> uidCache = uid }

    override fun obtenerUidActual(): String? = uidCache ?: supabase.currentUserId

    override suspend fun iniciarSesion(username: String, password: String): Result<Usuario> {
        return try {
            seeder.asegurarDatosIniciales()
            val usernameLimpio = username.trim().lowercase()
            val usuarioLocal = usuarioDao.obtenerPorUsername(usernameLimpio)

            if (networkMonitor.estaConectadoAhora() &&
                supabase.config.estaConfigurado
            ) {
                val resultadoRemoto = intentarLoginSupabase(usernameLimpio, password, usuarioLocal)
                if (resultadoRemoto != null) {
                    return resultadoRemoto
                }
                if (usuarioLocal?.esCuentaRemota == true &&
                    !PasswordHasher.verificar(password, usuarioLocal.passwordSalt, usuarioLocal.passwordHash)
                ) {
                    return Result.failure(Exception("Usuario o contraseña incorrectos"))
                }
            }

            if (usuarioLocal != null &&
                PasswordHasher.verificar(password, usuarioLocal.passwordSalt, usuarioLocal.passwordHash)
            ) {
                if (!usuarioLocal.activo) {
                    cerrarSesion()
                    return Result.failure(DeptBoardException.CuentaDesactivada())
                }
                guardarSesionLocal(usuarioLocal.uid)
                if (usuarioLocal.esCuentaRemota &&
                    networkMonitor.estaConectadoAhora() &&
                    supabase.currentUserId != null
                ) {
                    syncManager.reactivarPendientesTrasVinculacion(usuarioLocal.uid)
                    syncManager.programarSincronizacion()
                }
                return Result.success(usuarioLocal.toDomain())
            }

            Result.failure(Exception("Usuario o contraseña incorrectos"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.AUTH, Constantes.TABLA_USUARIOS, supabase.currentUserId)
            Result.failure(e)
        }
    }

    private suspend fun intentarLoginSupabase(
        usernameLimpio: String,
        password: String,
        usuarioLocal: UsuarioEntity?
    ): Result<Usuario>? {
        val emailSintetico = Constantes.construirEmailSintetico(usernameLimpio)
        val signInRes = supabase.signInWithPassword(emailSintetico, password)
        if (signInRes.isFailure) {
            val err = signInRes.exceptionOrNull()
            return when (err) {
                is CancellationException -> throw err
                is DeptBoardException.CredencialesInvalidas -> {
                    if (usuarioLocal == null || usuarioLocal.esCuentaRemota) {
                        Result.failure(Exception("Usuario o contraseña incorrectos"))
                    } else {
                        null
                    }
                }
                is IOException,
                is DeptBoardException.ServidorNoConfigurado -> null
                is DeptBoardException.ErrorRemoto -> {
                    if (err.statusCode >= 500) null else Result.failure(err)
                }
                else -> null
            }
        }

        val session = signInRes.getOrThrow()
        val remoteUid = session.userId
        if (remoteUid.isBlank()) {
            return Result.failure(Exception("Usuario o contraseña incorrectos"))
        }

        var usuarioRemoto = runCatching {
            supabase.selectSingleOrNull<SupabaseUsuarioDto>(
                table = Constantes.TABLA_USUARIOS,
                query = "select=*&uid=eq.${supabase.encodeQuery(remoteUid)}"
            )?.toDomain()
        }.getOrNull()

        if (usuarioRemoto == null && usernameLimpio == PasswordHasher.INITIAL_ADMIN_USERNAME) {
            usuarioRemoto = runCatching {
                crearPerfilBootstrapEnSupabase(
                    usernameLimpio = usernameLimpio,
                    nombreVisible = usuarioLocal?.nombreVisible ?: PasswordHasher.INITIAL_ADMIN_NOMBRE_VISIBLE
                )
            }.getOrNull()
        }

        val resuelto = usuarioRemoto ?: usuarioLocal?.toDomain()
            ?: return Result.failure(
                DeptBoardException.SinPermiso("La cuenta en el servidor no tiene perfil registrado.")
            )

        if (!resuelto.activo) {
            cerrarSesion()
            return Result.failure(DeptBoardException.CuentaDesactivada())
        }

        val localUid = usuarioLocal?.uid ?: remoteUid
        val (salt, hash) = PasswordHasher.generarHash(password)
        val ahora = System.currentTimeMillis()
        val entity = resuelto.toEntity(
            passwordSalt = salt,
            passwordHash = hash,
            esCuentaRemota = true,
            remoteUid = remoteUid,
            codigoInvitacionUsado = usuarioLocal?.codigoInvitacionUsado,
            syncStatus = SyncStatus.SINCRONIZADO,
            updatedAtMillis = ahora
        ).copy(uid = localUid)

        localDb.withTransaction {
            usuarioDao.upsert(entity)
            perfilPublicoDao.upsert(entity.toPerfilPublicoEntity())
        }
        guardarSesionLocal(localUid)
        syncManager.reactivarPendientesTrasVinculacion(localUid)
        syncManager.programarSincronizacion()
        realtimeSync.notificarCambioLocal("*")
        return Result.success(entity.toDomain())
    }

    override suspend fun vincularCuentaRemota(password: String): Result<Usuario> {
        return try {
            seeder.asegurarDatosIniciales()
            if (!supabase.config.estaConfigurado) {
                return Result.failure(DeptBoardException.ServidorNoConfigurado())
            }
            if (!networkMonitor.estaConectadoAhora()) {
                return Result.failure(
                    IllegalStateException("Necesitas conexión a internet para vincular la cuenta con Supabase.")
                )
            }

            val localUid = sesionLocalDao.obtenerUid()
                ?: return Result.failure(DeptBoardException.SinPermiso("No hay ninguna sesión activa."))
            val localUser = usuarioDao.obtenerPorUid(localUid)
                ?: return Result.failure(DeptBoardException.SinPermiso("Usuario local no encontrado."))

            if (!PasswordHasher.verificar(password, localUser.passwordSalt, localUser.passwordHash)) {
                return Result.failure(IllegalArgumentException("La contraseña actual no es correcta."))
            }

            val emailSintetico = Constantes.construirEmailSintetico(localUser.username)
            val loginRes = supabase.signInWithPassword(emailSintetico, password)
            val session = if (loginRes.isSuccess) {
                loginRes.getOrThrow()
            } else {
                val err = loginRes.exceptionOrNull()
                if (err is DeptBoardException.CredencialesInvalidas) {
                    crearCuentaSupabaseAlVincular(localUser, emailSintetico, password)
                } else {
                    throw (err ?: IllegalStateException("No se pudo iniciar sesión en Supabase."))
                }
            }

            val remoteUid = session.userId
            if (remoteUid.isBlank()) {
                return Result.failure(IllegalStateException("No se pudo obtener el identificador de Supabase."))
            }

            var remoto = runCatching {
                supabase.selectSingleOrNull<SupabaseUsuarioDto>(
                    table = Constantes.TABLA_USUARIOS,
                    query = "select=*&uid=eq.${supabase.encodeQuery(remoteUid)}"
                )?.toDomain()
            }.getOrElse { err ->
                if (err is CancellationException) throw err
                null
            }

            if (remoto == null) {
                remoto = when {
                    localUser.username == PasswordHasher.INITIAL_ADMIN_USERNAME -> {
                        crearPerfilBootstrapEnSupabase(
                            usernameLimpio = localUser.username,
                            nombreVisible = localUser.nombreVisible ?: PasswordHasher.INITIAL_ADMIN_NOMBRE_VISIBLE
                        )
                    }
                    !localUser.codigoInvitacionUsado.isNullOrBlank() -> {
                        supabase.rpc<ReclamarInvitacionParams, SupabaseUsuarioDto>(
                            functionName = Constantes.RPC_RECLAMAR_INVITACION,
                            params = ReclamarInvitacionParams(
                                codigo = localUser.codigoInvitacionUsado,
                                username = localUser.username
                            )
                        ).toDomain()
                    }
                    else -> null
                }
            }

            if (remoto == null) {
                return Result.failure(
                    IllegalStateException(
                        "Esta cuenta local no tiene perfil ni código de invitación válido para crearse en Supabase."
                    )
                )
            }
            if (!remoto.activo) {
                cerrarSesion()
                return Result.failure(DeptBoardException.CuentaDesactivada())
            }

            val ahora = System.currentTimeMillis()
            val actualizado = localUser.copy(
                rol = remoto.rol.name,
                activo = remoto.activo,
                nombreVisible = localUser.nombreVisible ?: remoto.nombreVisible,
                fotoUrl = localUser.fotoUrl ?: remoto.fotoUrl,
                esCuentaRemota = true,
                remoteUid = remoteUid,
                syncStatus = SyncStatus.SINCRONIZADO.name,
                updatedAtMillis = ahora
            )

            localDb.withTransaction {
                usuarioDao.upsert(actualizado)
                perfilPublicoDao.upsert(actualizado.toPerfilPublicoEntity())
                if (remoteUid != localUid) {
                    perfilPublicoDao.upsert(
                        actualizado.toPerfilPublicoEntity().copy(uid = remoteUid)
                    )
                }
            }

            syncManager.reactivarPendientesTrasVinculacion(localUid)
            syncManager.sincronizarAhora()
            realtimeSync.notificarCambioLocal("*")
            Result.success(actualizado.toDomain())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.AUTH, Constantes.TABLA_USUARIOS, supabase.currentUserId)
            Result.failure(e)
        }
    }

    private suspend fun crearCuentaSupabaseAlVincular(
        localUser: UsuarioEntity,
        emailSintetico: String,
        password: String
    ) = when {
        localUser.username == PasswordHasher.INITIAL_ADMIN_USERNAME ||
            !localUser.codigoInvitacionUsado.isNullOrBlank() -> {
            val signUpRes = supabase.signUp(emailSintetico, password)
            if (signUpRes.isFailure) {
                val err = signUpRes.exceptionOrNull()
                if (err is DeptBoardException.UsernameOcupado) {
                    throw IllegalStateException(
                        "La cuenta ya existe en Supabase con otra contraseña. Inicia sesión con esa clave."
                    )
                }
                throw (err ?: IllegalStateException("No se pudo crear la cuenta en Supabase."))
            }
            val session = signUpRes.getOrThrow()
            try {
                if (localUser.username == PasswordHasher.INITIAL_ADMIN_USERNAME) {
                    crearPerfilBootstrapEnSupabase(
                        usernameLimpio = localUser.username,
                        nombreVisible = localUser.nombreVisible ?: PasswordHasher.INITIAL_ADMIN_NOMBRE_VISIBLE
                    )
                } else {
                    supabase.rpc<ReclamarInvitacionParams, SupabaseUsuarioDto>(
                        functionName = Constantes.RPC_RECLAMAR_INVITACION,
                        params = ReclamarInvitacionParams(
                            codigo = localUser.codigoInvitacionUsado.orEmpty(),
                            username = localUser.username
                        )
                    )
                }
                session
            } catch (e: Exception) {
                withContext(NonCancellable) {
                    runCatching { supabase.signOut() }
                }
                throw e
            }
        }
        else -> throw IllegalStateException(
            "Cuenta creada solo localmente sin código de invitación asociado para sincronizar."
        )
    }

    private suspend fun crearPerfilBootstrapEnSupabase(
        usernameLimpio: String,
        nombreVisible: String
    ): Usuario {
        return supabase.rpc<BootstrapAdminParams, SupabaseUsuarioDto>(
            functionName = Constantes.RPC_BOOTSTRAP_ADMIN,
            params = BootstrapAdminParams(
                username = usernameLimpio,
                nombreVisible = nombreVisible
            )
        ).toDomain()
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

            if (networkMonitor.estaConectadoAhora() && supabase.config.estaConfigurado) {
                val remoto = intentarRegistroSupabase(usernameLimpio, password, codigoLimpio)
                if (remoto != null) {
                    return remoto
                }
            }

            // Registro atómico local en Room cuando no hay red o la invitación solo existe en local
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
                    pushToken = null,
                    passwordSalt = salt,
                    passwordHash = hash,
                    esCuentaRemota = false,
                    remoteUid = null,
                    codigoInvitacionUsado = codigoLimpio,
                    syncStatus = SyncStatus.ESPERANDO_AUTH.name,
                    updatedAtMillis = ahora
                )

                usuarioDao.upsert(entity)
                perfilPublicoDao.upsert(entity.toPerfilPublicoEntity())
                invitacionDao.marcarUsada(codigoLimpio, ahora)
                sesionLocalDao.guardarSesion(SesionLocalEntity(uid = nuevoUid))
                uidCache = nuevoUid
                entity.toDomain()
            }

            Result.success(usuarioCreado)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.CREATE, Constantes.TABLA_USUARIOS, supabase.currentUserId)
            Result.failure(e)
        }
    }

    private suspend fun intentarRegistroSupabase(
        usernameLimpio: String,
        password: String,
        codigoLimpio: String
    ): Result<Usuario>? {
        val emailSintetico = Constantes.construirEmailSintetico(usernameLimpio)
        val signUpRes = supabase.signUp(emailSintetico, password)
        if (signUpRes.isFailure) {
            val err = signUpRes.exceptionOrNull()
            return when (err) {
                is CancellationException -> throw err
                is DeptBoardException.UsernameOcupado -> Result.failure(err)
                is IOException,
                is DeptBoardException.ServidorNoConfigurado -> null
                is DeptBoardException.ErrorRemoto -> {
                    if (err.statusCode >= 500) null else Result.failure(err)
                }
                else -> Result.failure(err ?: IllegalStateException("No se pudo crear la cuenta."))
            }
        }

        val session = signUpRes.getOrThrow()
        val remoteUid = session.userId
        if (remoteUid.isBlank()) {
            withContext(NonCancellable) { supabase.signOut() }
            return Result.failure(Exception("No se pudo crear la cuenta."))
        }

        return try {
            val usuario = supabase.rpc<ReclamarInvitacionParams, SupabaseUsuarioDto>(
                functionName = Constantes.RPC_RECLAMAR_INVITACION,
                params = ReclamarInvitacionParams(
                    codigo = codigoLimpio,
                    username = usernameLimpio
                )
            ).toDomain()

            val ahora = System.currentTimeMillis()
            val (salt, hash) = PasswordHasher.generarHash(password)
            val entity = usuario.toEntity(
                passwordSalt = salt,
                passwordHash = hash,
                esCuentaRemota = true,
                remoteUid = remoteUid,
                codigoInvitacionUsado = codigoLimpio,
                syncStatus = SyncStatus.SINCRONIZADO,
                updatedAtMillis = ahora
            )
            localDb.withTransaction {
                usuarioDao.upsert(entity)
                perfilPublicoDao.upsert(entity.toPerfilPublicoEntity())
                invitacionDao.marcarUsada(codigoLimpio, ahora)
            }
            guardarSesionLocal(remoteUid)
            syncManager.programarSincronizacion()
            realtimeSync.notificarCambioLocal("*")
            Result.success(entity.toDomain())
        } catch (txError: CancellationException) {
            throw txError
        } catch (txError: Exception) {
            withContext(NonCancellable) {
                runCatching { supabase.signOut() }
            }
            if (txError is DeptBoardException.InvitacionInvalida) {
                val invLocal = invitacionDao.obtenerPorCodigo(codigoLimpio)
                if (invLocal != null && !invLocal.usada && invLocal.syncStatus != SyncStatus.SINCRONIZADO.name) {
                    return null
                }
            }
            if (txError is IOException || (txError is DeptBoardException.ErrorRemoto && txError.statusCode >= 500)) {
                return null
            }
            Result.failure(txError)
        }
    }

    override suspend fun verificarUsuarioActivo(): Result<Usuario?> {
        return try {
            seeder.asegurarDatosIniciales()
            supabase.sessionStore.awaitLoaded()
            val remoteUid = supabase.currentUserId
            val localUid = sesionLocalDao.obtenerUid()
                ?: remoteUid?.let { usuarioDao.obtenerPorRemoteUid(it)?.uid ?: it }

            if (localUid.isNullOrBlank()) {
                uidCache = null
                return Result.success(null)
            }

            guardarSesionLocal(localUid)

            val existente = usuarioDao.obtenerPorUid(localUid)
            val targetRemoteUid = existente?.remoteUid ?: remoteUid
            if (remoteUid != null &&
                targetRemoteUid == remoteUid &&
                networkMonitor.estaConectadoAhora() &&
                supabase.config.estaConfigurado
            ) {
                runCatching {
                    var remoto = supabase.selectSingleOrNull<SupabaseUsuarioDto>(
                        table = Constantes.TABLA_USUARIOS,
                        query = "select=*&uid=eq.${supabase.encodeQuery(remoteUid)}"
                    )?.toDomain()
                    if (remoto == null && existente?.username == PasswordHasher.INITIAL_ADMIN_USERNAME) {
                        remoto = runCatching {
                            crearPerfilBootstrapEnSupabase(
                                usernameLimpio = existente.username,
                                nombreVisible = existente.nombreVisible ?: PasswordHasher.INITIAL_ADMIN_NOMBRE_VISIBLE
                            )
                        }.getOrNull()
                    }
                    if (remoto != null) {
                        val entity = remoto.toEntity(
                            passwordSalt = existente?.passwordSalt,
                            passwordHash = existente?.passwordHash,
                            esCuentaRemota = true,
                            remoteUid = remoteUid,
                            codigoInvitacionUsado = existente?.codigoInvitacionUsado,
                            syncStatus = SyncStatus.SINCRONIZADO
                        ).copy(uid = localUid)
                        localDb.withTransaction {
                            usuarioDao.upsert(entity)
                            perfilPublicoDao.upsert(entity.toPerfilPublicoEntity())
                        }
                    }
                }
                syncManager.programarSincronizacion()
            }

            val usuario = usuarioDao.obtenerPorUid(localUid)?.toDomain()
            if (usuario == null || !usuario.activo) {
                cerrarSesion()
                return Result.failure(DeptBoardException.CuentaDesactivada())
            }
            Result.success(usuario)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logSupabaseError(e, OperationType.GET, Constantes.TABLA_USUARIOS, supabase.currentUserId)
            Result.failure(e)
        }
    }

    override suspend fun cambiarPassword(passwordActual: String, passwordNueva: String): Result<Unit> {
        return try {
            val uid = obtenerUidActual()
                ?: return Result.failure(DeptBoardException.SinPermiso("Sesión no iniciada."))
            val local = usuarioDao.obtenerPorUid(uid)

            val remoteUid = supabase.currentUserId
            val coincideRemoto = remoteUid != null && (remoteUid == uid || remoteUid == local?.remoteUid)
            if (coincideRemoto && networkMonitor.estaConectadoAhora() && supabase.config.estaConfigurado) {
                val username = local?.username
                    ?: supabase.currentUserEmail?.substringBefore("@")
                    ?: return Result.failure(IllegalStateException("Cuenta sin identificador de acceso."))
                val email = Constantes.construirEmailSintetico(username)
                val reauth = supabase.signInWithPassword(email, passwordActual)
                if (reauth.isFailure) {
                    val err = reauth.exceptionOrNull()
                    return if (err is DeptBoardException.CredencialesInvalidas) {
                        Result.failure(Exception("La contraseña actual no es correcta."))
                    } else {
                        Result.failure(err ?: Exception("No se pudo verificar la contraseña actual."))
                    }
                }
                supabase.updatePassword(passwordNueva).getOrThrow()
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
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun cerrarSesion() {
        withContext(NonCancellable) {
            uidCache = null
            runCatching { sesionLocalDao.limpiarSesion() }
            runCatching { supabase.signOut() }
        }
    }

    private suspend fun guardarSesionLocal(uid: String) {
        uidCache = uid
        sesionLocalDao.guardarSesion(SesionLocalEntity(uid = uid))
    }
}
