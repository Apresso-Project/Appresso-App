package com.appresso.app.ui.menu

import com.appresso.app.data.menu.Disponibilidad
import com.appresso.app.data.menu.MenuCategoria
import com.appresso.app.data.menu.MenuProducto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class BusquedaMenuTest {

    private fun producto(id: Long, nombre: String, descripcion: String? = null) =
        MenuProducto(id, nombre, descripcion, BigDecimal(5000), null, 10, Disponibilidad.DISPONIBLE)

    private val cafes = MenuCategoria(1, "Café", listOf(producto(1, "Café americano"), producto(2, "Capuchino", "Con canela")))
    private val postres = MenuCategoria(2, "Postres", listOf(producto(3, "Brownie")))
    private val menu = listOf(cafes, postres)

    @Test
    fun `sin busqueda devuelve el menu tal cual`() {
        assertSame(menu, filtrarPorBusqueda(menu, "   "))
    }

    @Test
    fun `ignora tildes mayusculas y espacios`() {
        val resultado = filtrarPorBusqueda(menu, "  CAFE ")
        assertEquals(listOf(1L), resultado.flatMap { it.productos }.map { it.id })
    }

    @Test
    fun `tambien busca en la descripcion`() {
        val resultado = filtrarPorBusqueda(menu, "canéla")
        assertEquals(listOf(2L), resultado.flatMap { it.productos }.map { it.id })
    }

    @Test
    fun `las categorias sin coincidencias desaparecen`() {
        assertEquals(listOf(2L), filtrarPorBusqueda(menu, "brown").map { it.id })
        assertTrue(filtrarPorBusqueda(menu, "pizza").isEmpty())
    }
}
