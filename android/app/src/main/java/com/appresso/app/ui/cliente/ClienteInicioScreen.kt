package com.appresso.app.ui.cliente

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Inicio del cliente: adaptación del "Home Page" de referencia a CaffeBar.
 * - Categorías → Café, Fríos, Panadería...
 * - "Favourite" → Promociones (con costo en puntos)
 * - Lista de restaurantes → Menú de hoy (precio + existencias; los agotados se ocultan)
 * - "Order again" → Recompensas para ti
 */
@Composable
fun ClienteInicioScreen(
    nombreCliente: String,
    puntos: Int,
    categorias: List<CategoriaMenu>,
    productos: List<ProductoMenu>,
    promociones: List<PromocionCliente>,
    recompensas: List<RecompensaCliente>,
    onCategoriaClick: (CategoriaMenu) -> Unit,
    modifier: Modifier = Modifier,
    onProductoClick: (ProductoMenu) -> Unit = {},
    onVerPromociones: () -> Unit = {},
    onVerRecompensas: () -> Unit = {},
    onCanjear: (RecompensaCliente) -> Unit = {},
    onNotificaciones: () -> Unit = {},
) {
    var busqueda by rememberSaveable { mutableStateOf("") }
    var filtro by rememberSaveable { mutableStateOf(0) }

    val categoriasPorId = remember(categorias) { categorias.associateBy { it.id } }
    val opcionesFiltro = remember(categorias) { listOf("Todos") + categorias.take(3).map { it.nombre } }
    val visibles = remember(productos, categorias, busqueda, filtro) {
        val categoriaFiltro = categorias.getOrNull(filtro - 1)?.id
        productos
            .filter { it.existencias > 0 } // el menú oculta los agotados
            .filter { busqueda.isBlank() || it.nombre.contains(busqueda.trim(), ignoreCase = true) }
            .filter { categoriaFiltro == null || it.categoriaId == categoriaFiltro }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(AppressoColores.Cream),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            EncabezadoCafe {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "CaffeBar",
                            color = AppressoColores.Cream.copy(alpha = 0.8f),
                            fontSize = 12.sp,
                            fontFamily = AppressoFuentes.Cuerpo,
                        )
                        Text(
                            "Hola, $nombreCliente",
                            color = AppressoColores.Cream,
                            fontSize = 26.sp,
                            fontFamily = AppressoFuentes.Titulo,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    IconButton(onClick = onNotificaciones) {
                        Icon(Icons.Outlined.Notifications, contentDescription = "Notificaciones", tint = AppressoColores.Cream)
                    }
                }
                Spacer(Modifier.height(14.dp))
                BarraBusqueda(valor = busqueda, onCambio = { busqueda = it })
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    categorias.forEach { categoria ->
                        CategoriaCirculo(categoria, seleccionada = false) { onCategoriaClick(categoria) }
                    }
                }
            }
        }

        item {
            TarjetaPuntos(
                puntos = puntos,
                onVerRecompensas = onVerRecompensas,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }

        if (promociones.isNotEmpty()) {
            item {
                EncabezadoSeccion(
                    titulo = "Promociones",
                    accion = "Ver todas",
                    onAccion = onVerPromociones,
                    modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp),
                )
            }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(promociones, key = { it.id }) { promo ->
                        TarjetaPromocion(
                            promocion = promo,
                            icono = categoriasPorId[promo.categoriaId]?.icono ?: Icons.Outlined.LocalOffer,
                            onClick = onVerPromociones,
                        )
                    }
                }
            }
        }

        item {
            EncabezadoSeccion(
                titulo = "Menú de hoy",
                accion = null,
                onAccion = {},
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 12.dp),
            )
        }
        item {
            PestanasFiltro(
                opciones = opcionesFiltro,
                seleccion = filtro,
                onSeleccion = { filtro = it },
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
            )
        }
        if (visibles.isEmpty()) {
            item {
                EstadoVacio(
                    "No hay productos disponibles.",
                    Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        }
        items(visibles, key = { it.id }) { producto ->
            FilaProducto(
                producto = producto,
                categoria = categoriasPorId[producto.categoriaId],
                onClick = { onProductoClick(producto) },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }

        if (recompensas.isNotEmpty()) {
            item {
                EncabezadoSeccion(
                    titulo = "Recompensas para ti",
                    accion = "Ver todas",
                    onAccion = onVerRecompensas,
                    modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 20.dp),
                )
            }
            items(recompensas.chunked(2)) { fila ->
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    fila.forEach { recompensa ->
                        TarjetaRecompensa(
                            recompensa = recompensa,
                            puntosCliente = puntos,
                            onCanjear = { onCanjear(recompensa) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (fila.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Preview(name = "Cliente · Inicio", widthDp = 360, heightDp = 1600, showBackground = true)
@Composable
private fun PreviewClienteInicio() {
    ClienteInicioScreen(
        nombreCliente = DatosDemo.nombreCliente,
        puntos = DatosDemo.puntosCliente,
        categorias = DatosDemo.categorias,
        productos = DatosDemo.productos,
        promociones = DatosDemo.promociones,
        recompensas = DatosDemo.recompensas,
        onCategoriaClick = {},
    )
}
