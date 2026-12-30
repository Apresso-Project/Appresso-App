package com.appresso.app.ui.menu

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.data.menu.Disponibilidad
import com.appresso.app.data.menu.MenuCategoria
import com.appresso.app.data.menu.MenuProducto
import com.appresso.app.ui.catalogo.ImagenProducto
import com.appresso.app.ui.componentes.BarraBusqueda
import com.appresso.app.ui.componentes.BotonAtras
import com.appresso.app.ui.componentes.EncabezadoOnda
import com.appresso.app.ui.componentes.PestanaTexto
import com.appresso.app.ui.theme.AppressoTheme
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

/**
 * Menú de solo lectura (SCRUM-91): encabezado espresso con buscador, pestañas por categoría y una
 * lista vertical de productos agrupados por categoría, cada uno con imagen, descripción, precio y
 * existencias. No tiene botones de edición: solo dibuja lo que entrega [MenuViewModel].
 *
 * La búsqueda por nombre es solo de la pantalla ([filtrarPorBusqueda]); no pide nada al servidor.
 */
@Composable
fun MenuScreen(
    estado: MenuUiState,
    onFiltrar: (Long?) -> Unit,
    onReintentar: () -> Unit,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
    mostrarExistencias: Boolean = true,
) {
    var busqueda by rememberSaveable { mutableStateOf("") }
    val visibles = remember(estado.visibles, busqueda) { filtrarPorBusqueda(estado.visibles, busqueda) }
    val hayMenu = estado.categorias.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppressoTheme.colores.fondo),
    ) {
        EncabezadoOnda {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BotonAtras(descripcion = stringResource(R.string.menu_volver), onClick = onVolver)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.labelLarge,
                        color = AppressoTheme.colores.sobreCabecera.copy(alpha = 0.75f),
                    )
                    Text(
                        text = stringResource(R.string.menu_titulo),
                        style = MaterialTheme.typography.headlineMedium,
                        color = AppressoTheme.colores.sobreCabecera,
                        modifier = Modifier.semantics { heading() },
                    )
                }
            }
            if (hayMenu) {
                Spacer(Modifier.padding(top = 16.dp))
                BarraBusqueda(
                    valor = busqueda,
                    onCambio = { busqueda = it },
                    placeholder = stringResource(R.string.menu_buscar),
                    descripcionBorrar = stringResource(R.string.menu_buscar_borrar),
                )
            }
        }

        // Con una sola categoría el filtro no aporta nada.
        if (estado.categorias.size > 1) PestanasCategorias(estado, onFiltrar)

        if (estado.desactualizado) {
            MensajeConBorde(
                stringResource(R.string.menu_desactualizado),
                Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }

        when {
            estado.cargando && !hayMenu -> Centrado {
                val descripcion = stringResource(R.string.menu_cargando)
                CircularProgressIndicator(
                    color = AppressoTheme.colores.acento,
                    strokeWidth = 4.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = descripcion },
                )
            }

            estado.error != null && !hayMenu -> Centrado {
                MensajeConBorde(textoDe(estado.error))
                OutlinedButton(
                    onClick = onReintentar,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, AppressoTheme.colores.primario),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = AppressoTheme.colores.superficie, contentColor = AppressoTheme.colores.primario),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.cat_reintentar), style = MaterialTheme.typography.titleMedium) }
            }

            !hayMenu -> Centrado { TextoCentrado(stringResource(R.string.menu_vacio)) }

            visibles.isEmpty() -> Centrado {
                TextoCentrado(stringResource(R.string.menu_buscar_sin_resultados, busqueda.trim()))
            }

            else -> ListaProductos(
                categorias = visibles,
                // Con una sola categoría filtrada, la pestaña ya dice cuál es.
                conTitulos = estado.filtroCategoriaId == null,
                mostrarExistencias = mostrarExistencias,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ListaProductos(
    categorias: List<MenuCategoria>,
    conTitulos: Boolean,
    mostrarExistencias: Boolean,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
    ) {
        categorias.forEach { categoria ->
            if (conTitulos) {
                item(key = "categoria-${categoria.id}") {
                    Text(
                        text = categoria.nombre,
                        style = MaterialTheme.typography.titleLarge,
                        color = AppressoTheme.colores.primario,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .semantics { heading() },
                    )
                }
            }
            items(categoria.productos, key = { "producto-${it.id}" }) {
                TarjetaMenuProducto(it, mostrarExistencias = mostrarExistencias)
            }
        }
    }
}

@Composable
private fun PestanasCategorias(estado: MenuUiState, onFiltrar: (Long?) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "todas") {
            PestanaTexto(
                texto = stringResource(R.string.menu_filtro_todas),
                activa = estado.filtroCategoriaId == null,
                onClick = { onFiltrar(null) },
            )
        }
        items(estado.categorias, key = { it.id }) { categoria ->
            PestanaTexto(
                texto = categoria.nombre,
                activa = estado.filtroCategoriaId == categoria.id,
                onClick = { onFiltrar(categoria.id) },
            )
        }
    }
}

@Composable
private fun ColumnScope.Centrado(contenido: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = contenido,
    )
}

@Composable
private fun TextoCentrado(texto: String) {
    Text(
        texto,
        color = AppressoTheme.colores.texto,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppressoTheme.colores.superficie)
            .padding(vertical = 32.dp, horizontal = 16.dp),
    )
}

@Composable
internal fun MensajeConBorde(texto: String, modifier: Modifier = Modifier) {
    Text(
        text = texto,
        color = AppressoTheme.colores.texto,
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AppressoTheme.colores.superficie)
            .border(1.5.dp, AppressoTheme.colores.error, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@Composable
internal fun TarjetaMenuProducto(
    producto: MenuProducto,
    modifier: Modifier = Modifier,
    mostrarExistencias: Boolean = true,
) {
    val forma = RoundedCornerShape(16.dp)
    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(forma)
            .background(AppressoTheme.colores.superficie)
            .border(1.dp, AppressoTheme.colores.linea, forma)
            .padding(10.dp),
    ) {
        ImagenProducto(url = producto.imagenUrl, nombre = producto.nombre, lado = 96.dp)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
            Text(
                producto.nombre,
                style = MaterialTheme.typography.titleMedium,
                color = AppressoTheme.colores.texto,
            )
            producto.descripcion?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppressoTheme.colores.textoSecundario,
                )
            }
            Spacer(Modifier.padding(top = 2.dp))
            Text(formatoPesos(producto.precio), style = MaterialTheme.typography.titleLarge, color = AppressoTheme.colores.primario)
            if (mostrarExistencias) IndicadorExistencias(producto)
        }
    }
}

/** La cantidad y el estado van en texto (RNF-17); el color solo acompaña. */
@Composable
private fun IndicadorExistencias(producto: MenuProducto) {
    val pocas = producto.disponibilidad == Disponibilidad.POCAS_UNIDADES
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (pocas) AppressoTheme.colores.superficieSuave else AppressoTheme.colores.exito.copy(alpha = 0.10f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (pocas) AppressoTheme.colores.advertencia else AppressoTheme.colores.exito),
        )
        Text(
            text = stringResource(
                if (pocas) R.string.menu_stock_pocas else R.string.menu_stock_disponible,
                producto.existencias,
            ),
            style = MaterialTheme.typography.labelLarge,
            color = if (pocas) AppressoTheme.colores.textoAdvertencia else AppressoTheme.colores.exito,
        )
    }
}

@Composable
internal fun textoDe(error: ErrorMenu): String = when (error) {
    ErrorMenu.SinConexion -> stringResource(R.string.error_sin_conexion)
    ErrorMenu.ErrorDelServidor -> stringResource(R.string.cat_error_servidor)
    is ErrorMenu.SinPermiso -> error.mensajeServidor ?: stringResource(R.string.error_prohibido)
}

/** «$ 6.500» (pesos colombianos, sin decimales si no los tiene). */
internal fun formatoPesos(valor: BigDecimal): String {
    val formato = NumberFormat.getNumberInstance(Locale.forLanguageTag("es-CO")).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 2
    }
    return "$ " + formato.format(valor)
}

private val menuDemo = listOf(
    MenuCategoria(
        1, "Café",
        listOf(
            MenuProducto(1, "Capuchino", "Espresso doble con leche texturizada y canela.", BigDecimal(7500), null, 30, Disponibilidad.DISPONIBLE),
            MenuProducto(2, "Latte de vainilla", "Espresso, leche y jarabe de vainilla de la casa.", BigDecimal(8500), null, 4, Disponibilidad.POCAS_UNIDADES),
        ),
    ),
    MenuCategoria(
        2, "Panadería",
        listOf(MenuProducto(3, "Pandebono", "Recién horneado, con queso costeño.", BigDecimal(2500), null, 25, Disponibilidad.DISPONIBLE)),
    ),
)

@Preview(name = "Menú", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun MenuPreview() {
    AppressoTheme {
        MenuScreen(estado = MenuUiState(categorias = menuDemo), onFiltrar = {}, onReintentar = {}, onVolver = {})
    }
}

@Preview(name = "Menú · error", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun MenuErrorPreview() {
    AppressoTheme {
        MenuScreen(estado = MenuUiState(error = ErrorMenu.SinConexion), onFiltrar = {}, onReintentar = {}, onVolver = {})
    }
}
