package com.appresso.app.data.cocina

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Qué cambios entre dos listas de cocina disparan la alerta (5.1.1, SCRUM-132, RF-21). */
class NovedadesCocinaTest {

    private val latte = ItemCocina("Latte", 2, "sin azúcar", agregado = false, id = 1)
    private val croissantAgregado = ItemCocina("Croissant", 1, null, agregado = true, id = 2)
    private val latteEliminado = ItemCocina("Latte", 2, "sin azúcar", agregado = false, eliminado = true, id = 1)

    private fun comanda(id: Long, vararg items: ItemCocina, estado: EstadoCocina = EstadoCocina.PENDIENTE) =
        ComandaCocina(id, "Mesa $id", estado, null, items.toList())

    @Test
    fun `una comanda que no estaba es nueva y sus productos no se anuncian uno a uno`() {
        val novedades = novedadesEntre(
            listOf(comanda(1, latte)),
            listOf(comanda(1, latte), comanda(2, latte, croissantAgregado)),
        )

        assertEquals(listOf(NovedadCocina.ComandaNueva(2, "Mesa 2")), novedades)
    }

    @Test
    fun `un producto agregado a una comanda que ya estaba se anuncia`() {
        val novedades = novedadesEntre(
            listOf(comanda(1, latte)),
            listOf(comanda(1, latte, croissantAgregado)),
        )

        assertEquals(listOf(NovedadCocina.ProductoAgregado(1, "Mesa 1", croissantAgregado)), novedades)
    }

    @Test
    fun `un producto eliminado se anuncia aunque tenga el mismo id que una linea vigente`() {
        // La línea 1 pasa de vigente a eliminada: ids de grupos distintos, no se confunden.
        val novedades = novedadesEntre(
            listOf(comanda(1, latte, croissantAgregado)),
            listOf(comanda(1, croissantAgregado, latteEliminado)),
        )

        assertEquals(listOf(NovedadCocina.ProductoEliminado(1, "Mesa 1", latteEliminado)), novedades)
    }

    @Test
    fun `lo que ya estaba no se vuelve a anunciar`() {
        val lista = listOf(comanda(1, latte, croissantAgregado, latteEliminado))

        assertTrue(novedadesEntre(lista, lista).isEmpty())
    }

    @Test
    fun `un cambio de estado o una comanda que se cierra no alertan`() {
        val novedades = novedadesEntre(
            listOf(comanda(1, latte), comanda(2, latte)),
            listOf(comanda(1, latte, estado = EstadoCocina.LISTA)),
        )

        assertTrue(novedades.isEmpty())
    }

    @Test
    fun `sin ids del servidor compara por contenido`() {
        val sinId = ItemCocina("Té", 1, null, agregado = true)
        val antes = listOf(comanda(1, latte.copy(id = null), sinId))

        assertTrue(novedadesEntre(antes, antes).isEmpty())
        assertEquals(
            listOf(NovedadCocina.ProductoAgregado(1, "Mesa 1", sinId.copy(cantidad = 2))),
            novedadesEntre(antes, listOf(comanda(1, latte.copy(id = null), sinId, sinId.copy(cantidad = 2)))),
        )
    }

    @Test
    fun `varias novedades salen en el orden de la lista nueva`() {
        val novedades = novedadesEntre(
            listOf(comanda(1, latte)),
            listOf(comanda(1, latte, croissantAgregado), comanda(3, latte), comanda(4, latte)),
        )

        assertEquals(listOf(1L, 3L, 4L), novedades.map { it.comandaId })
    }
}
