package com.appresso.app.ui.cliente

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.Stars
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Menú por categoría: adaptación de la pantalla de detalle ("Burger king") de la referencia.
 * Es de solo lectura para el cliente (sin carrito, porque las comandas las crea el mesero).
 * categoriaInicialId = null muestra la pestaña "Para ti" (productos populares).
 */
@Composable
fun MenuCategoriaScreen(
    categoriaInicialId: String?,
    categorias: List<CategoriaMenu>,
    productos: List<ProductoMenu>,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
    onProductoClick: (ProductoMenu) -> Unit = {},
) {
    var seleccion by rememberSaveable(categoriaInicialId) { mutableStateOf(categoriaInicialId) }
    val categoriasPorId = remember(categorias) { categorias.associateBy { it.id } }
    val categoriaActual = seleccion?.let { categoriasPorId[it] }
    val disponibles = remember(productos) { productos.filter { it.existencias > 0 } }
    val visibles = if (seleccion == null) disponibles.filter { it.popular } else disponibles.filter { it.categoriaId == seleccion }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(AppressoColores.Cream),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        // Imagen principal
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(250.dp)
            ) {
                ImagenProducto(
                    icono = categoriaActual?.icono ?: Icons.Outlined.LocalCafe,
                    categoriaId = seleccion ?: "cafe",
                    imagenRes = null,
                    modifier = Modifier.matchParentSize(),
                    tamanoIcono = 96.dp,
                    forma = RectangleShape,
                )
                IconButton(
                    onClick = onVolver,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(AppressoColores.White.copy(alpha = 0.92f)),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = AppressoColores.Espresso)
                }
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(24.dp)
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(AppressoColores.Cream)
                )
            }
        }

        // Título y datos
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text(
                    categoriaActual?.nombre ?: "Para ti",
                    color = AppressoColores.Ink,
                    fontSize = 26.sp,
                    fontFamily = AppressoFuentes.Titulo,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    EtiquetaCategoria("CaffeBar", Icons.Outlined.Storefront)
                    EtiquetaCategoria("${visibles.size} disponibles", Icons.Outlined.Inventory2)
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = AppressoColores.Line)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Stars, contentDescription = null, tint = AppressoColores.Caramel, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Ganas 1 punto por cada pedido pagado",
                        color = AppressoColores.Muted,
                        fontSize = 12.sp,
                        fontFamily = AppressoFuentes.Cuerpo,
                    )
                }
            }
        }

        // Pestañas
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                item { PestanaTexto("Para ti", seleccion == null) { seleccion = null } }
                items(categorias, key = { it.id }) { c ->
                    PestanaTexto(c.nombre, seleccion == c.id) { seleccion = c.id }
                }
            }
        }

        if (visibles.isEmpty()) {
            item {
                EstadoVacio(
                    "No hay productos disponibles en esta categoría.",
                    Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        }
        items(visibles, key = { it.id }) { producto ->
            TarjetaProductoMenu(
                producto = producto,
                categoria = categoriasPorId[producto.categoriaId],
                onClick = { onProductoClick(producto) },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun PestanaTexto(texto: String, activa: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp),
    ) {
        Text(
            texto,
            fontSize = 14.sp,
            fontFamily = AppressoFuentes.Cuerpo,
            fontWeight = if (activa) FontWeight.SemiBold else FontWeight.Medium,
            color = if (activa) AppressoColores.Caramel else AppressoColores.Ink,
        )
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .width(22.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(if (activa) AppressoColores.Caramel else Color.Transparent)
        )
    }
}

@Preview(name = "Cliente · Menú por categoría", widthDp = 360, heightDp = 1000, showBackground = true)
@Composable
private fun PreviewMenuCategoria() {
    MenuCategoriaScreen(
        categoriaInicialId = "cafe",
        categorias = DatosDemo.categorias,
        productos = DatosDemo.productos,
        onVolver = {},
    )
}
