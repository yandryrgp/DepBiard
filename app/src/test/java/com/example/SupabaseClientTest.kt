package com.example

import com.example.data.remote.supabase.InMemorySupabaseSessionStore
import com.example.data.remote.supabase.ReclamarInvitacionParams
import com.example.data.remote.supabase.SupabaseAuthSession
import com.example.data.remote.supabase.SupabaseClient
import com.example.data.remote.supabase.SupabaseConfigProvider
import com.example.data.remote.supabase.SupabasePublicacionDto
import com.example.data.remote.supabase.SupabaseUsuarioDto
import com.example.domain.model.RolUsuario
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SupabaseClientTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun buildClient(
        sessionStore: InMemorySupabaseSessionStore = InMemorySupabaseSessionStore(),
        handler: (Request) -> Pair<Int, String>
    ): SupabaseClient {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            val (code, body) = handler(request)
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code in 200..299) "OK" else "Error")
                .body(body.toResponseBody(jsonMedia))
                .build()
        }
        val http = OkHttpClient.Builder()
            .addInterceptor(interceptor)
            .build()
        val config = SupabaseConfigProvider(
            baseUrlOverride = "https://supabase.dept.local",
            anonKeyOverride = "anon_test_key"
        )
        return SupabaseClient(config = config, sessionStore = sessionStore, httpClient = http)
    }

    @Test
    fun `signInWithPassword guarda sesion JWT y userId en sessionStore`() = runTest {
        val store = InMemorySupabaseSessionStore()
        var capturedApikey: String? = null
        val client = buildClient(store) { req ->
            capturedApikey = req.header("apikey")
            assertEquals("https://supabase.dept.local/auth/v1/token?grant_type=password", req.url.toString())
            200 to """
                {
                  "access_token": "jwt_inicial_123",
                  "refresh_token": "refresh_inicial_123",
                  "expires_in": 3600,
                  "user": { "id": "uuid-yandry-1", "email": "yandry@deptboard.local" }
                }
            """.trimIndent()
        }

        val res = client.signInWithPassword("yandry@deptboard.local", "secreto123")
        assertTrue(res.isSuccess)
        assertEquals("anon_test_key", capturedApikey)
        assertEquals("uuid-yandry-1", store.currentSession?.userId)
        assertEquals("jwt_inicial_123", store.currentSession?.accessToken)
        assertEquals("refresh_inicial_123", store.currentSession?.refreshToken)
    }

    @Test
    fun `signUp y rpc reclamar_invitacion decodifican usuario creado`() = runTest {
        val store = InMemorySupabaseSessionStore()
        val seenPaths = mutableListOf<String>()
        val client = buildClient(store) { req ->
            seenPaths += req.url.encodedPath
            when (req.url.encodedPath) {
                "/auth/v1/signup" -> 200 to """
                    {
                      "access_token": "jwt_nuevo_usuario",
                      "refresh_token": "refresh_nuevo",
                      "expires_in": 3600,
                      "user": { "id": "uuid-miembro-2", "email": "ana@deptboard.local" }
                    }
                """.trimIndent()

                "/rest/v1/rpc/reclamar_invitacion" -> {
                    assertEquals("Bearer jwt_nuevo_usuario", req.header("Authorization"))
                    assertEquals("anon_test_key", req.header("apikey"))
                    200 to """
                        {
                          "uid": "uuid-miembro-2",
                          "username": "ana",
                          "rol": "EDITOR",
                          "fecha_alta": 1700000000000,
                          "activo": true,
                          "nombre_visible": "ana"
                        }
                    """.trimIndent()
                }

                else -> 404 to "{}"
            }
        }

        val signup = client.signUp("ana@deptboard.local", "clave_segura")
        assertTrue(signup.isSuccess)

        val usuarioDto = client.rpc<ReclamarInvitacionParams, SupabaseUsuarioDto>(
            functionName = "reclamar_invitacion",
            params = ReclamarInvitacionParams(codigo = "DEPT-123456", username = "ana")
        )
        assertEquals("uuid-miembro-2", usuarioDto.uid)
        assertEquals("ana", usuarioDto.username)
        assertEquals(RolUsuario.EDITOR, usuarioDto.toDomain().rol)
        assertEquals(listOf("/auth/v1/signup", "/rest/v1/rpc/reclamar_invitacion"), seenPaths)
    }

    @Test
    fun `selectList renueva token automaticamente ante HTTP 401 y reintenta`() = runTest {
        val store = InMemorySupabaseSessionStore(
            SupabaseAuthSession(
                accessToken = "jwt_caducado",
                refreshToken = "refresh_valido",
                userId = "uuid-yandry-1",
                email = "yandry@deptboard.local",
                expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + 3600L
            )
        )
        val authHeadersVistos = mutableListOf<String?>()

        val client = buildClient(store) { req ->
            when {
                req.url.encodedPath == "/rest/v1/publicaciones" -> {
                    val auth = req.header("Authorization")
                    authHeadersVistos += auth
                    if (auth == "Bearer jwt_caducado") {
                        401 to """{"message":"JWT expired"}"""
                    } else {
                        200 to """
                            [
                              {
                                "id": "pub_1",
                                "autor_id": "uuid-yandry-1",
                                "titulo": "Circular",
                                "texto": "Reunión a las 10:00",
                                "tipo": "TEXTO",
                                "categoria": "OFICIAL",
                                "fecha_millis": 1700000001000,
                                "destacada": true
                              }
                            ]
                        """.trimIndent()
                    }
                }

                req.url.encodedPath == "/auth/v1/token" &&
                    req.url.queryParameter("grant_type") == "refresh_token" -> {
                    200 to """
                        {
                          "access_token": "jwt_renovado_999",
                          "refresh_token": "refresh_renovado_999",
                          "expires_in": 3600,
                          "user": { "id": "uuid-yandry-1", "email": "yandry@deptboard.local" }
                        }
                    """.trimIndent()
                }

                else -> 404 to "{}"
            }
        }

        val publicaciones = client.selectList<SupabasePublicacionDto>(
            table = "publicaciones",
            query = "select=*"
        )

        assertEquals(1, publicaciones.size)
        assertEquals("Circular", publicaciones.first().titulo)
        assertEquals(listOf("Bearer jwt_caducado", "Bearer jwt_renovado_999"), authHeadersVistos)
        assertEquals("jwt_renovado_999", store.currentSession?.accessToken)
        assertEquals("refresh_renovado_999", store.currentSession?.refreshToken)
    }

    @Test
    fun `login usa expires_in cuando expires_at llega vencido y no renueva inmediatamente`() = runTest {
        val store = InMemorySupabaseSessionStore()
        val refreshCalls = java.util.concurrent.atomic.AtomicInteger(0)
        val client = buildClient(store) { req ->
            when {
                req.url.queryParameter("grant_type") == "password" -> 200 to """
                    {
                      "access_token": "jwt_login",
                      "refresh_token": "refresh_login",
                      "expires_in": 3600,
                      "expires_at": 1,
                      "user": { "id": "uuid-yandry-1", "email": "yandry@deptboard.local" }
                    }
                """.trimIndent()
                req.url.queryParameter("grant_type") == "refresh_token" -> {
                    refreshCalls.incrementAndGet()
                    200 to """
                        {
                          "access_token": "jwt_refresh",
                          "refresh_token": "refresh_refresh",
                          "expires_in": 3600,
                          "user": { "id": "uuid-yandry-1", "email": "yandry@deptboard.local" }
                        }
                    """.trimIndent()
                }
                req.url.encodedPath == "/rest/v1/publicaciones" -> 200 to "[]"
                else -> 404 to "{}"
            }
        }

        assertTrue(client.signInWithPassword("yandry@deptboard.local", "secreto123").isSuccess)
        client.selectList<SupabasePublicacionDto>("publicaciones", "select=*")

        assertEquals(0, refreshCalls.get())
        assertEquals("jwt_login", store.currentSession?.accessToken)
    }

    @Test
    fun `upsertUnit y uploadFile envian cabeceras correctas y devuelven URL publica`() = runTest {
        val store = InMemorySupabaseSessionStore(
            SupabaseAuthSession(
                accessToken = "jwt_activo",
                refreshToken = "refresh_activo",
                userId = "uuid-yandry-1",
                expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + 3600L
            )
        )
        var preferHeader: String? = null
        var upsertHeader: String? = null
        var storageUrlVisto: String? = null

        val client = buildClient(store) { req ->
            when {
                req.url.encodedPath == "/rest/v1/publicaciones" -> {
                    preferHeader = req.header("Prefer")
                    assertEquals("Bearer jwt_activo", req.header("Authorization"))
                    assertEquals("anon_test_key", req.header("apikey"))
                    201 to ""
                }

                req.url.encodedPath.startsWith("/storage/v1/object/deptboard/") -> {
                    upsertHeader = req.header("x-upsert")
                    storageUrlVisto = req.url.toString()
                    assertEquals("Bearer jwt_activo", req.header("Authorization"))
                    200 to """{"Key":"deptboard/publicaciones/pub_1.jpg"}"""
                }

                else -> 404 to "{}"
            }
        }

        client.upsertUnit(
            table = "publicaciones",
            body = SupabasePublicacionDto(
                id = "pub_1",
                autorId = "uuid-yandry-1",
                titulo = "Aviso",
                texto = "Adjunto",
                fechaMillis = 1234L
            ),
            onConflict = "id"
        )
        assertEquals("resolution=merge-duplicates,return=minimal", preferHeader)

        val archivo = tempFolder.newFile("foto.jpg").apply { writeText("fake-jpg-bytes") }
        val urlPublica = client.uploadFile(
            storagePath = "publicaciones/pub_1.jpg",
            file = archivo,
            contentType = "image/jpeg"
        )
        assertNotNull(storageUrlVisto)
        assertEquals("true", upsertHeader)
        assertEquals(
            "https://supabase.dept.local/storage/v1/object/deptboard/publicaciones/pub_1.jpg",
            storageUrlVisto
        )
        assertEquals(
            "https://supabase.dept.local/storage/v1/object/public/deptboard/publicaciones/pub_1.jpg",
            urlPublica
        )
    }

    @Test
    fun `varias operaciones concurrentes comparten el cooldown cuando Auth responde 429`() = runTest {
        val store = InMemorySupabaseSessionStore(
            SupabaseAuthSession(
                accessToken = "jwt_expirado",
                refreshToken = "refresh_limitado",
                userId = "uuid-yandry-1",
                expiresAtEpochSec = (System.currentTimeMillis() / 1000L) - 10L
            )
        )
        val refreshCalls = java.util.concurrent.atomic.AtomicInteger(0)
        val client = buildClient(store) { req ->
            if (req.url.encodedPath == "/auth/v1/token") {
                refreshCalls.incrementAndGet()
                429 to """{"error":"Request rate limit reached"}"""
            } else {
                200 to "[]"
            }
        }

        (1..4).map {
            async {
                runCatching {
                    client.selectList<SupabasePublicacionDto>("publicaciones", "select=*")
                }
            }
        }.awaitAll()

        assertEquals(
            "Las operaciones que esperaban el Mutex no deben repetir el refresh tras un 429.",
            1,
            refreshCalls.get()
        )
    }
}
