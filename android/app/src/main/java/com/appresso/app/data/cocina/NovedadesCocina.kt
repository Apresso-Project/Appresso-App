package com.appresso.app.data.cocina

/**
 * Algo que cocina debe notar al instante (5.1.1, RF-21): una comanda que acaba de llegar, o un producto
 * agregado o eliminado de una comanda que ya estaba en preparación. Es lo que dispara la alerta.
 */
sealed interface NovedadCocina {
    val comandaId: Long
    val mesa: String

    data class ComandaNueva(override val comandaId: Long, override val mesa: String) : NovedadCocina

    data class ProductoAgregado(override val comandaId: Long, override val mesa: String, val item: ItemCocina) :
        NovedadCocina

    data class ProductoEliminado(override val comandaId: Long, override val mesa: String, val item: ItemCocina) :
        NovedadCocina
}

/**
 * Lo que cambió entre dos listas de cocina y merece una alerta, en el orden de la lista nueva:
 *
 * - una comanda que no estaba → [NovedadCocina.ComandaNueva] (sus productos no se anuncian uno a uno);
 * - en una comanda que ya estaba, un producto marcado «Agregado» que antes no estaba →
 *   [NovedadCocina.ProductoAgregado];
 * - en una comanda que ya estaba, un producto marcado «Eliminado» que antes no estaba →
 *   [NovedadCocina.ProductoEliminado].
 *
 * Los cambios de estado no generan alerta: los provoca el propio cocinero. Una comanda que desaparece
 * (cerrada) tampoco. Funciona igual tras una reconexión: lo que cambió mientras no había conexión se
 * anuncia al releer la lista.
 */
fun novedadesEntre(anterior: List<ComandaCocina>, nueva: List<ComandaCocina>): List<NovedadCocina> {
    val antes = anterior.associateBy { it.id }
    val novedades = ArrayList<NovedadCocina>()
    for (comanda in nueva) {
        val previa = antes[comanda.id]
        if (previa == null) {
            novedades += NovedadCocina.ComandaNueva(comanda.id, comanda.mesa)
            continue
        }
        val vistos = previa.items.map { it.clave() }.toSet()
        for (item in comanda.items) {
            if (item.clave() in vistos) continue
            when {
                item.eliminado -> novedades += NovedadCocina.ProductoEliminado(comanda.id, comanda.mesa, item)
                item.agregado -> novedades += NovedadCocina.ProductoAgregado(comanda.id, comanda.mesa, item)
            }
        }
    }
    return novedades
}

/**
 * Identidad de un producto entre consultas. Con el id del servidor es exacta; sin él (servidor antiguo)
 * se usa su contenido, suficiente para no repetir la alerta de algo que ya estaba.
 */
private fun ItemCocina.clave(): Any =
    if (id != null) Pair(eliminado, id) else listOf(producto, cantidad, observaciones, agregado, eliminado)
