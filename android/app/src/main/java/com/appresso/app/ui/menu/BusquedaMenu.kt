package com.appresso.app.ui.menu

import com.appresso.app.data.menu.MenuCategoria
import java.text.Normalizer
import java.util.Locale

/** Minúsculas, sin tildes ni espacios extremos: «Café » y «cafe» se buscan igual. */
internal fun normalizarBusqueda(texto: String): String =
    Normalizer.normalize(texto.trim(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase(Locale.ROOT)

/**
 * Deja solo los productos cuyo nombre o descripción contienen [busqueda]. Las categorías que se
 * quedan sin productos desaparecen. Con la búsqueda vacía devuelve [categorias] tal cual.
 * Es solo un filtro de la pantalla: no pide nada al servidor.
 */
internal fun filtrarPorBusqueda(categorias: List<MenuCategoria>, busqueda: String): List<MenuCategoria> {
    val buscado = normalizarBusqueda(busqueda)
    if (buscado.isEmpty()) return categorias
    return categorias.mapNotNull { categoria ->
        val productos = categoria.productos.filter { producto ->
            normalizarBusqueda(producto.nombre).contains(buscado) ||
                producto.descripcion?.let { normalizarBusqueda(it).contains(buscado) } == true
        }
        if (productos.isEmpty()) null else categoria.copy(productos = productos)
    }
}
