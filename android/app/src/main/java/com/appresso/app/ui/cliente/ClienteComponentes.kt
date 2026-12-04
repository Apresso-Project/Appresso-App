package com.appresso.app.ui.cliente

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Stars
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* ---------- Encabezado con onda (igual al de Login/Usuarios) ---------- */

class OndaInferiorShape(private val alturaOnda: Dp = 28.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val h = with(density) { alturaOnda.toPx() }
        val path = Path().apply {
            moveTo(0f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height - h)
            cubicTo(
                size.width * 0.70f, size.height - h * 1.8f,
                size.width * 0.35f, size.height + h * 0.4f,
                0f, size.height - h * 0.4f,
            )
            close()
        }
        return Outline.Generic(path)
    }
}

@Composable
fun EncabezadoCafe(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(OndaInferiorShape())
            .background(AppressoColores.Espresso)
            .drawBehind {
                drawCircle(
                    color = AppressoColores.EspressoSoft.copy(alpha = 0.55f),
                    radius = size.width * 0.32f,
                    center = Offset(size.width * 0.92f, size.height * 0.04f),
                )
            }
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 44.dp),
        content = content,
    )
}

/* ---------- Búsqueda y categorías ---------- */

@Composable
fun BarraBusqueda(
    valor: String,
    onCambio: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Busca un café, postre o bebida",
) {
    BasicTextField(
        value = valor,
        onValueChange = onCambio,
        singleLine = true,
        textStyle = TextStyle(fontFamily = AppressoFuentes.Cuerpo, fontSize = 15.sp, color = AppressoColores.Ink),
        cursorBrush = SolidColor(AppressoColores.Caramel),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { campo ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(AppressoFormas.Boton)
                    .background(AppressoColores.White)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = AppressoColores.Muted)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (valor.isEmpty()) {
                        Text(
                            placeholder,
                            color = AppressoColores.Muted,
                            fontSize = 15.sp,
                            fontFamily = AppressoFuentes.Cuerpo,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    campo()
                }
            }
        },
    )
}

@Composable
fun CategoriaCirculo(categoria: CategoriaMenu, seleccionada: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(68.dp)
            .clip(AppressoFormas.Boton)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(if (seleccionada) AppressoColores.Caramel else AppressoColores.White),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                categoria.icono,
                contentDescription = null,
                tint = if (seleccionada) AppressoColores.White else AppressoColores.Espresso,
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            categoria.nombre,
            color = AppressoColores.Cream,
            fontSize = 12.sp,
            fontFamily = AppressoFuentes.Cuerpo,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/* ---------- Imagen de producto (con respaldo mientras no haya fotos) ---------- */

private fun degradadoCategoria(categoriaId: String): Brush {
    val colores = when (categoriaId) {
        "cafe" -> listOf(Color(0xFF7A5040), AppressoColores.Espresso)
        "frias" -> listOf(Color(0xFFE6BC8C), AppressoColores.Caramel)
        "panaderia" -> listOf(Color(0xFFF2D7AE), Color(0xFFD49A5E))
        "postres" -> listOf(Color(0xFFEBCBB8), Color(0xFFB9785C))
        else -> listOf(Color(0xFFA5BC94), AppressoColores.Leaf)
    }
    return Brush.linearGradient(colores)
}

@Composable
fun ImagenProducto(
    icono: ImageVector,
    categoriaId: String,
    imagenRes: Int?,
    modifier: Modifier = Modifier,
    tamanoIcono: Dp = 32.dp,
    forma: Shape = AppressoFormas.Boton,
) {
    Box(
        modifier = modifier
            .clip(forma)
            .background(degradadoCategoria(categoriaId)),
        contentAlignment = Alignment.Center,
    ) {
        if (imagenRes != null) {
            Image(
                painter = painterResource(imagenRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            Icon(icono, contentDescription = null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(tamanoIcono))
        }
    }
}

/* ---------- Chips y etiquetas ---------- */

@Composable
fun ChipEstado(texto: String, color: Color, colorTexto: Color = color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Text(texto, color = colorTexto, fontSize = 12.sp, fontFamily = AppressoFuentes.Cuerpo, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun EstadoExistencias(producto: ProductoMenu) {
    if (producto.existencias <= producto.stockMinimo) {
        ChipEstado("Quedan ${producto.existencias}", AppressoColores.Warning, AppressoColores.WarningText)
    } else {
        ChipEstado("Disponible", AppressoColores.Success)
    }
}

@Composable
fun EtiquetaCategoria(texto: String, icono: ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .border(1.dp, AppressoColores.Line, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icono, contentDescription = null, tint = AppressoColores.Muted, modifier = Modifier.size(12.dp))
        }
        Spacer(Modifier.width(6.dp))
        Text(texto, color = AppressoColores.Muted, fontSize = 12.sp, fontFamily = AppressoFuentes.Cuerpo)
    }
}

@Composable
fun PuntosChip(puntos: Int) {
    Row(
        modifier = Modifier
            .clip(AppressoFormas.Pildora)
            .background(AppressoColores.CaramelSoft)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Stars, contentDescription = null, tint = AppressoColores.Caramel, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text("$puntos pts", color = AppressoColores.Espresso, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = AppressoFuentes.Cuerpo)
    }
}

/* ---------- Secciones ---------- */

@Composable
fun EncabezadoSeccion(
    titulo: String,
    accion: String?,
    onAccion: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(titulo, color = AppressoColores.Ink, fontSize = 19.sp, fontFamily = AppressoFuentes.Titulo, fontWeight = FontWeight.SemiBold)
        if (accion != null) {
            Text(
                accion,
                color = AppressoColores.Caramel,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = AppressoFuentes.Cuerpo,
                modifier = Modifier
                    .clip(AppressoFormas.Boton)
                    .clickable(onClick = onAccion)
                    .padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
fun EstadoVacio(mensaje: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(AppressoFormas.Tarjeta)
            .background(AppressoColores.White)
            .padding(vertical = 32.dp, horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(mensaje, color = AppressoColores.Ink, fontSize = 14.sp, fontFamily = AppressoFuentes.Cuerpo)
    }
}

/* ---------- Tarjetas ---------- */

@Composable
fun TarjetaPuntos(puntos: Int, onVerRecompensas: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(AppressoFormas.Tarjeta)
            .background(AppressoColores.White)
            .border(1.dp, AppressoColores.Line, AppressoFormas.Tarjeta)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(44.dp).clip(CircleShape).background(AppressoColores.CaramelSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Stars, contentDescription = null, tint = AppressoColores.Caramel)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Tus puntos", color = AppressoColores.Muted, fontSize = 12.sp, fontFamily = AppressoFuentes.Cuerpo)
            Text("$puntos pts", color = AppressoColores.Espresso, fontSize = 24.sp, fontFamily = AppressoFuentes.Titulo, fontWeight = FontWeight.SemiBold)
        }
        Button(
            onClick = onVerRecompensas,
            shape = AppressoFormas.Boton,
            colors = ButtonDefaults.buttonColors(containerColor = AppressoColores.Caramel, contentColor = AppressoColores.White),
        ) {
            Text("Canjear", fontFamily = AppressoFuentes.Cuerpo, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun TarjetaPromocion(
    promocion: PromocionCliente,
    icono: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(176.dp)
            .clip(AppressoFormas.Tarjeta)
            .background(AppressoColores.White)
            .border(1.dp, AppressoColores.Line, AppressoFormas.Tarjeta)
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        Box {
            ImagenProducto(icono, promocion.categoriaId, null, Modifier.fillMaxWidth().height(100.dp), tamanoIcono = 40.dp)
            Text(
                promocion.beneficio,
                color = AppressoColores.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = AppressoFuentes.Cuerpo,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(AppressoFormas.Pildora)
                    .background(AppressoColores.Caramel)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(promocion.titulo, color = AppressoColores.Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = AppressoFuentes.Cuerpo, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(promocion.descripcion, color = AppressoColores.Muted, fontSize = 12.sp, fontFamily = AppressoFuentes.Cuerpo, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            PuntosChip(promocion.costoPuntos)
            Text(promocion.vigencia, color = AppressoColores.Muted, fontSize = 11.sp, fontFamily = AppressoFuentes.Cuerpo)
        }
    }
}

@Composable
fun PestanasFiltro(
    opciones: List<String>,
    seleccion: Int,
    onSeleccion: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(AppressoFormas.Pildora)
            .background(AppressoColores.CaramelSoft)
            .padding(4.dp),
    ) {
        opciones.forEachIndexed { i, opcion ->
            val activa = i == seleccion
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(AppressoFormas.Pildora)
                    .background(if (activa) AppressoColores.White else Color.Transparent)
                    .clickable { onSeleccion(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    opcion,
                    fontSize = 13.sp,
                    fontFamily = AppressoFuentes.Cuerpo,
                    fontWeight = if (activa) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (activa) AppressoColores.Espresso else AppressoColores.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Fila compacta del inicio (equivale a las tarjetas "Burger king" de la referencia). */
@Composable
fun FilaProducto(
    producto: ProductoMenu,
    categoria: CategoriaMenu?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(AppressoFormas.Tarjeta)
            .background(AppressoColores.White)
            .border(1.dp, AppressoColores.Line, AppressoFormas.Tarjeta)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ImagenProducto(
            icono = categoria?.icono ?: Icons.Outlined.LocalCafe,
            categoriaId = producto.categoriaId,
            imagenRes = producto.imagenRes,
            modifier = Modifier.size(76.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(producto.nombre, color = AppressoColores.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = AppressoFuentes.Cuerpo, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            if (categoria != null) EtiquetaCategoria(categoria.nombre, categoria.icono)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(formatoPesos(producto.precio), color = AppressoColores.Caramel, fontSize = 16.sp, fontFamily = AppressoFuentes.Titulo, fontWeight = FontWeight.SemiBold)
                EstadoExistencias(producto)
            }
        }
    }
}

/** Tarjeta grande del menú por categoría (equivale a "Vegitable Burger" de la referencia). */
@Composable
fun TarjetaProductoMenu(
    producto: ProductoMenu,
    categoria: CategoriaMenu?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(AppressoFormas.Tarjeta)
            .background(AppressoColores.White)
            .border(1.dp, AppressoColores.Line, AppressoFormas.Tarjeta)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ImagenProducto(
            icono = categoria?.icono ?: Icons.Outlined.LocalCafe,
            categoriaId = producto.categoriaId,
            imagenRes = producto.imagenRes,
            modifier = Modifier.size(96.dp),
            tamanoIcono = 40.dp,
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(producto.nombre, color = AppressoColores.Ink, fontSize = 17.sp, fontFamily = AppressoFuentes.Titulo, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(producto.descripcion, color = AppressoColores.Muted, fontSize = 12.sp, fontFamily = AppressoFuentes.Cuerpo, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(formatoPesos(producto.precio), color = AppressoColores.Caramel, fontSize = 17.sp, fontFamily = AppressoFuentes.Titulo, fontWeight = FontWeight.SemiBold)
                EstadoExistencias(producto)
            }
        }
    }
}

/** Recompensa en cuadrícula de 2 columnas (equivale a "Order Again" de la referencia). */
@Composable
fun TarjetaRecompensa(
    recompensa: RecompensaCliente,
    puntosCliente: Int,
    onCanjear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val alcanza = puntosCliente >= recompensa.costoPuntos && puntosCliente >= recompensa.puntosMinimos
    val progreso = (puntosCliente.toFloat() / recompensa.costoPuntos).coerceIn(0f, 1f)
    Column(
        modifier = modifier
            .clip(AppressoFormas.Tarjeta)
            .background(AppressoColores.White)
            .border(1.dp, AppressoColores.Line, AppressoFormas.Tarjeta)
            .padding(12.dp),
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(CircleShape).background(AppressoColores.CaramelSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.CardGiftcard, contentDescription = null, tint = AppressoColores.Espresso)
        }
        Spacer(Modifier.height(10.dp))
        Text(recompensa.nombre, color = AppressoColores.Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = AppressoFuentes.Cuerpo, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text("${recompensa.costoPuntos} pts", color = AppressoColores.Muted, fontSize = 12.sp, fontFamily = AppressoFuentes.Cuerpo)
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { progreso },
            color = if (alcanza) AppressoColores.Leaf else AppressoColores.Caramel,
            trackColor = AppressoColores.CaramelSoft,
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(AppressoFormas.Pildora),
        )
        Spacer(Modifier.height(10.dp))
        if (alcanza) {
            Button(
                onClick = onCanjear,
                shape = AppressoFormas.Boton,
                colors = ButtonDefaults.buttonColors(containerColor = AppressoColores.Leaf, contentColor = AppressoColores.White),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Canjear", fontFamily = AppressoFuentes.Cuerpo, fontWeight = FontWeight.SemiBold)
            }
        } else {
            Box(Modifier.heightIn(min = 40.dp), contentAlignment = Alignment.CenterStart) {
                Text("Te faltan ${recompensa.costoPuntos - puntosCliente} pts", color = AppressoColores.Muted, fontSize = 12.sp, fontFamily = AppressoFuentes.Cuerpo)
            }
        }
    }
}

/* ---------- Navegación inferior ---------- */

enum class TabCliente(val etiqueta: String) {
    Inicio("Inicio"), Menu("Menú"), Puntos("Puntos"), Perfil("Perfil");

    val icono: ImageVector
        get() = when (this) {
            Inicio -> Icons.Outlined.Home
            Menu -> Icons.AutoMirrored.Outlined.MenuBook
            Puntos -> Icons.Outlined.Stars
            Perfil -> Icons.Outlined.Person
        }
}

@Composable
fun BarraInferior(seleccion: TabCliente, onSeleccion: (TabCliente) -> Unit) {
    Column {
        HorizontalDivider(color = AppressoColores.Line)
        NavigationBar(containerColor = AppressoColores.White, tonalElevation = 0.dp) {
            TabCliente.values().forEach { tab ->
                NavigationBarItem(
                    selected = tab == seleccion,
                    onClick = { onSeleccion(tab) },
                    icon = { Icon(tab.icono, contentDescription = null) },
                    label = { Text(tab.etiqueta, fontSize = 12.sp, fontFamily = AppressoFuentes.Cuerpo) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AppressoColores.Espresso,
                        selectedTextColor = AppressoColores.Espresso,
                        indicatorColor = AppressoColores.CaramelSoft,
                        unselectedIconColor = AppressoColores.Muted,
                        unselectedTextColor = AppressoColores.Muted,
                    ),
                )
            }
        }
    }
}
