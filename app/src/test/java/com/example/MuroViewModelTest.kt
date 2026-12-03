package com.example

import app.cash.turbine.test
import com.example.domain.model.CategoriaPublicacion
import com.example.domain.model.Publicacion
import com.example.domain.model.TipoPublicacion
import com.example.domain.repository.MuroRepository
import com.example.domain.repository.UsuarioRepository
import com.example.domain.usecase.ObservarMuroUseCase
import com.example.ui.viewmodel.MuroUiState
import com.example.ui.viewmodel.MuroViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MuroViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var muroRepository: MuroRepository
    private lateinit var usuarioRepository: UsuarioRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        muroRepository = mockk()
        usuarioRepository = mockk()
        every { usuarioRepository.observarPerfilesPublicos() } returns flowOf(emptyMap())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `muro emite Cargando y luego Exito con destacadas primero y luego fecha descendente`() = runTest {
        val pubNormalReciente = Publicacion(
            id = "p1",
            autorId = "u1",
            titulo = "Aviso general",
            texto = "Detalle",
            tipo = TipoPublicacion.TEXTO,
            categoria = CategoriaPublicacion.AVISO,
            fechaMillis = 2000L,
            destacada = false
        )
        val pubDestacadaAntigua = Publicacion(
            id = "p2",
            autorId = "u1",
            titulo = "Normativa oficial",
            texto = "Obligatoria",
            tipo = TipoPublicacion.TEXTO,
            categoria = CategoriaPublicacion.OFICIAL,
            fechaMillis = 1000L,
            destacada = true
        )
        every { muroRepository.observarPublicaciones(null) } returns
            flowOf(listOf(pubNormalReciente, pubDestacadaAntigua))

        val viewModel = MuroViewModel(ObservarMuroUseCase(muroRepository), usuarioRepository)

        viewModel.uiState.test {
            assertEquals(MuroUiState.Cargando, awaitItem())
            val exito = awaitItem() as MuroUiState.Exito
            assertEquals(2, exito.publicaciones.size)
            assertEquals("p2", exito.publicaciones[0].id)
            assertEquals("p1", exito.publicaciones[1].id)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `muro emite Vacio cuando no hay publicaciones`() = runTest {
        every { muroRepository.observarPublicaciones(null) } returns flowOf(emptyList())

        val viewModel = MuroViewModel(ObservarMuroUseCase(muroRepository), usuarioRepository)

        viewModel.uiState.test {
            assertEquals(MuroUiState.Cargando, awaitItem())
            assertEquals(MuroUiState.Vacio, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `muro emite Error cuando falla el repositorio`() = runTest {
        every { muroRepository.observarPublicaciones(null) } returns flow {
            throw IllegalStateException("Error de red")
        }

        val viewModel = MuroViewModel(ObservarMuroUseCase(muroRepository), usuarioRepository)

        viewModel.uiState.test {
            assertEquals(MuroUiState.Cargando, awaitItem())
            val estado = awaitItem()
            assertTrue(estado is MuroUiState.Error)
            assertEquals("Error de red", (estado as MuroUiState.Error).mensaje)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
