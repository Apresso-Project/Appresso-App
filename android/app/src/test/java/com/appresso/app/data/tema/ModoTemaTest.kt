package com.appresso.app.data.tema

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModoTemaTest {
    @Test
    fun `sin preferencia o con un valor desconocido sigue al sistema`() {
        assertEquals(ModoTema.SISTEMA, ModoTema.desde(null))
        assertEquals(ModoTema.SISTEMA, ModoTema.desde("SEPIA"))
    }

    @Test
    fun `recupera cada modo guardado`() {
        ModoTema.entries.forEach { assertEquals(it, ModoTema.desde(it.name)) }
    }

    @Test
    fun `solo el modo sistema depende del telefono`() {
        assertTrue(ModoTema.SISTEMA.esOscuro(sistemaOscuro = true))
        assertFalse(ModoTema.SISTEMA.esOscuro(sistemaOscuro = false))
        assertFalse(ModoTema.CLARO.esOscuro(sistemaOscuro = true))
        assertTrue(ModoTema.OSCURO.esOscuro(sistemaOscuro = false))
    }
}
