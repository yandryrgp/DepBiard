package com.example

import com.example.core.PasswordHasher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordHasherTest {

    @Test
    fun `hash generado verifica la contraseña original y rechaza otra distinta`() {
        val (salt, hash) = PasswordHasher.generarHash("clave_departamento_2026")
        assertTrue(PasswordHasher.verificar("clave_departamento_2026", salt, hash))
        assertFalse(PasswordHasher.verificar("otra_clave", salt, hash))
    }

    @Test
    fun `dos hashes de la misma contraseña usan sales distintas`() {
        val (salt1, hash1) = PasswordHasher.generarHash("misma_clave")
        val (salt2, hash2) = PasswordHasher.generarHash("misma_clave")
        assertNotEquals(salt1, salt2)
        assertNotEquals(hash1, hash2)
    }

    @Test
    fun `salt o hash nulos o malformados devuelven false de forma segura`() {
        assertFalse(PasswordHasher.verificar("123456", null, "abcd"))
        assertFalse(PasswordHasher.verificar("123456", "xyz", "abcd"))
        assertFalse(PasswordHasher.verificar("123456", "0011", null))
    }
}
