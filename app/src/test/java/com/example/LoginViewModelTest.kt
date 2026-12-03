package com.example

import app.cash.turbine.test
import com.example.core.DeptBoardException
import com.example.domain.model.RolUsuario
import com.example.domain.model.Usuario
import com.example.domain.usecase.IniciarSesionUseCase
import com.example.ui.viewmodel.LoginViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var iniciarSesionUseCase: IniciarSesionUseCase
    private lateinit var viewModel: LoginViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        iniciarSesionUseCase = mockk()
        viewModel = LoginViewModel(iniciarSesionUseCase)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `login con credenciales invalidas localmente no llama al caso de uso`() = runTest {
        viewModel.onUsernameChange("AB")
        viewModel.onPasswordChange("123")

        viewModel.iniciarSesion()

        val state = viewModel.uiState.value
        assertNotNull(state.errorUsername)
        assertNotNull(state.errorPassword)
        assertFalse(state.cargando)
        coVerify(exactly = 0) { iniciarSesionUseCase(any(), any()) }
    }

    @Test
    fun `login exitoso emite cargando y luego loginExitoso true`() = runTest {
        val usuario = Usuario(uid = "u1", username = "marta_01", rol = RolUsuario.EDITOR, activo = true)
        coEvery { iniciarSesionUseCase("marta_01", "secreto1") } returns Result.success(usuario)

        viewModel.onUsernameChange("marta_01")
        viewModel.onPasswordChange("secreto1")

        viewModel.uiState.test {
            val inicial = awaitItem()
            assertFalse(inicial.loginExitoso)

            viewModel.iniciarSesion()
            val cargando = awaitItem()
            assertTrue(cargando.cargando)

            val exito = awaitItem()
            assertFalse(exito.cargando)
            assertTrue(exito.loginExitoso)
            assertNull(exito.errorGeneral)
        }
    }

    @Test
    fun `login fallido muestra error generico sin revelar que campo fallo`() = runTest {
        coEvery { iniciarSesionUseCase("usuario_x", "clave123") } returns
            Result.failure(Exception("Usuario o contraseña incorrectos"))

        viewModel.onUsernameChange("usuario_x")
        viewModel.onPasswordChange("clave123")
        viewModel.iniciarSesion()
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.loginExitoso)
        assertEquals("Usuario o contraseña incorrectos", state.errorGeneral)
    }

    @Test
    fun `login de usuario desactivado muestra aviso de cuenta desactivada`() = runTest {
        coEvery { iniciarSesionUseCase("luis_dev", "clave123") } returns
            Result.failure(DeptBoardException.CuentaDesactivada())

        viewModel.onUsernameChange("luis_dev")
        viewModel.onPasswordChange("clave123")
        viewModel.iniciarSesion()
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.errorGeneral?.contains("desactivada", ignoreCase = true) == true)
    }

    @Test
    fun `login normaliza mayusculas y espacios del username antes de autenticar`() = runTest {
        val admin = Usuario(uid = "admin_yandry", username = "yandry", rol = RolUsuario.ADMIN, activo = true)
        coEvery { iniciarSesionUseCase("yandry", "clave_valida") } returns Result.success(admin)

        viewModel.onUsernameChange(" Yandry ")
        viewModel.onPasswordChange("clave_valida")
        viewModel.iniciarSesion()
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.uiState.value.loginExitoso)
        coVerify(exactly = 1) { iniciarSesionUseCase("yandry", "clave_valida") }
    }
}
