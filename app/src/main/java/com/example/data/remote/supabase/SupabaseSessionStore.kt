package com.example.data.remote.supabase

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

private val Context.supabaseAuthDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "deptboard_supabase_auth"
)

data class SupabaseAuthSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val email: String? = null,
    val expiresAtEpochSec: Long = 0L
) {
    fun estaPorExpirar(margenSegundos: Long = 60L): Boolean {
        if (expiresAtEpochSec <= 0L) return false
        val ahoraSec = System.currentTimeMillis() / 1000L
        return ahoraSec + margenSegundos >= expiresAtEpochSec
    }
}

interface SupabaseSessionStore {
    val sessionFlow: StateFlow<SupabaseAuthSession?>
    val currentSession: SupabaseAuthSession?
    suspend fun awaitLoaded(): SupabaseAuthSession?
    suspend fun saveSession(session: SupabaseAuthSession)
    suspend fun clearSession()
}

@Singleton
class DataStoreSupabaseSessionStore @Inject constructor(
    @ApplicationContext private val context: Context
) : SupabaseSessionStore {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _sessionFlow = MutableStateFlow<SupabaseAuthSession?>(null)
    override val sessionFlow: StateFlow<SupabaseAuthSession?> = _sessionFlow.asStateFlow()

    @Volatile
    private var cargado = false
    private val loadMutex = Mutex()

    override val currentSession: SupabaseAuthSession?
        get() = _sessionFlow.value

    init {
        scope.launch {
            awaitLoaded()
        }
    }

    override suspend fun awaitLoaded(): SupabaseAuthSession? = loadMutex.withLock {
        if (!cargado) cargarDesdeDisk()
        _sessionFlow.value
    }

    override suspend fun saveSession(session: SupabaseAuthSession) {
        loadMutex.withLock {
            // Serializa la carga inicial con los inicios de sesión/renovaciones:
            // una lectura tardía del disco no debe sobrescribir una sesión nueva.
            _sessionFlow.value = session
            cargado = true
            context.supabaseAuthDataStore.edit { prefs ->
                prefs[KEY_ACCESS_TOKEN] = session.accessToken
                prefs[KEY_REFRESH_TOKEN] = session.refreshToken
                prefs[KEY_USER_ID] = session.userId
                if (session.email != null) {
                    prefs[KEY_EMAIL] = session.email
                } else {
                    prefs.remove(KEY_EMAIL)
                }
                prefs[KEY_EXPIRES_AT] = session.expiresAtEpochSec
            }
        }
    }

    override suspend fun clearSession() {
        loadMutex.withLock {
            _sessionFlow.value = null
            cargado = true
            context.supabaseAuthDataStore.edit { it.clear() }
        }
    }

    private suspend fun cargarDesdeDisk() {
        val prefs = runCatching { context.supabaseAuthDataStore.data.first() }.getOrNull()
        val access = prefs?.get(KEY_ACCESS_TOKEN).orEmpty()
        val refresh = prefs?.get(KEY_REFRESH_TOKEN).orEmpty()
        val uid = prefs?.get(KEY_USER_ID).orEmpty()
        _sessionFlow.value = if (access.isNotBlank() && uid.isNotBlank()) {
            SupabaseAuthSession(
                accessToken = access,
                refreshToken = refresh,
                userId = uid,
                email = prefs?.get(KEY_EMAIL),
                expiresAtEpochSec = prefs?.get(KEY_EXPIRES_AT) ?: 0L
            )
        } else {
            null
        }
        cargado = true
    }

    private companion object {
        val KEY_ACCESS_TOKEN = stringPreferencesKey("access_token")
        val KEY_REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val KEY_USER_ID = stringPreferencesKey("user_id")
        val KEY_EMAIL = stringPreferencesKey("email")
        val KEY_EXPIRES_AT = longPreferencesKey("expires_at_epoch_sec")
    }
}

class InMemorySupabaseSessionStore(
    initialSession: SupabaseAuthSession? = null
) : SupabaseSessionStore {
    private val _sessionFlow = MutableStateFlow(initialSession)
    override val sessionFlow: StateFlow<SupabaseAuthSession?> = _sessionFlow.asStateFlow()
    override val currentSession: SupabaseAuthSession?
        get() = _sessionFlow.value

    override suspend fun awaitLoaded(): SupabaseAuthSession? = _sessionFlow.value

    override suspend fun saveSession(session: SupabaseAuthSession) {
        _sessionFlow.value = session
    }

    override suspend fun clearSession() {
        _sessionFlow.value = null
    }
}
