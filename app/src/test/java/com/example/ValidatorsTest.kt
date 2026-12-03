package com.example

import com.example.core.Constantes
import com.example.core.ValidationResult
import com.example.core.Validators
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ValidatorsTest {

    @Test
    fun `username valido con minusculas numeros y guion bajo pasa validacion`() {
        val res = Validators.validarUsername("ana_dev_01")
        assertTrue(res is ValidationResult.Valido)
    }

    @Test
    fun `username menor a 3 caracteres es invalido`() {
        val res = Validators.validarUsername("ab")
        assertFalse(res.esValido)
    }

    @Test
    fun `username mayor a 20 caracteres es invalido`() {
        val res = Validators.validarUsername("usuario_demasiado_largo_123")
        assertFalse(res.esValido)
    }

    @Test
    fun `username con mayusculas espacios o arroba es invalido`() {
        assertFalse(Validators.validarUsername("AnaLopez").esValido)
        assertFalse(Validators.validarUsername("ana lopez").esValido)
        assertFalse(Validators.validarUsername("ana@dept").esValido)
    }

    @Test
    fun `construirEmailSintetico genera el dominio interno centralizado`() {
        assertEquals(
            "carlos_99@deptboard.local",
            Constantes.construirEmailSintetico(" Carlos_99 ")
        )
    }

    @Test
    fun `password menor a 6 caracteres falla y mayor o igual pasa`() {
        assertFalse(Validators.validarPassword("12345").esValido)
        assertTrue(Validators.validarPassword("123456").esValido)
    }

    @Test
    fun `url valida requiere esquema http o https`() {
        assertFalse(Validators.validarUrl("intranet.empresa.com").esValido)
        assertTrue(Validators.validarUrl("https://intranet.empresa.com/manual").esValido)
    }
}
