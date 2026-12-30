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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.data.menu.MenuCategoria
import com.appresso.app.ui.catalogo.ImagenProducto
import com.appresso.app.ui.componentes.BarraBusqueda
import com.appresso.app.ui.componentes.EncabezadoOnda
import com.appresso.app.ui.componentes.TarjetaSeccion
import com.appresso.app.ui.componentes.TituloEnCabecera
import com.appresso.app.ui.menu.MensajeConBorde
import com.appresso.app.ui.menu.MenuUiState
import com.appresso.app.ui.menu.TarjetaMenuProducto
import com.appresso.app.ui.menu.filtrarPorBusqueda
import com.appresso.app.ui.menu.textoDe
import com.appresso.app.ui.mispuntos.MisPuntosUiState
import com.appresso.app.ui.theme.AppressoTheme

@Composable
internal fun ClienteInicioScreen(
    nombre: String,
    estadoMenu: MenuUiState,
    estadoPuntos: MisPuntosUiState,
    onAbrirMenu: (Long?) -> Unit,
    onAbrirPuntos: () -> Unit,
    onReintentarMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var busqueda by rememberSaveable { mutableStateOf("") }
    val categorias = estadoMenu.categorias
    val visibles = remember(categorias, busqueda) { filtrarPorBusqueda(categorias, busqueda) }
    val margen = Modifier.padding(horizontal = 20.dp)

    LazyColumn(
        modifier = modifier.fillMaxSize().background(AppressoTheme.colores.fondo),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "encabezado") {
            EncabezadoOnda {
                TituloEnCabecera(
                    if (nombre.isBlank()) stringResource(R.string.cliente_tab_inicio)
                    else stringResource(R.string.cliente_saludo, nombre),
                )
                if (categorias.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    BarraBusqueda(
                        valor = busqueda,
                        onCambio = { busqueda = it },
                        placeholder = stringResource(R.string.menu_buscar),
                        descripcionBorrar = stringResource(R.string.menu_buscar_borrar),
                    )
                    Spacer(Modifier.height(16.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(categorias, key = { it.id }) { categoria ->
                            CategoriaCirculo(categoria, onClick = { onAbrirMenu(categoria.id) })
                        }
                    }
                }
            }
        }
        item(key = "puntos") {
            TarjetaSeccion(margen, color = AppressoTheme.colores.superficieSuave) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.opcion_mis_puntos),
                            style = MaterialTheme.typography.labelLarge,
                            color = AppressoTheme.colores.primario,
                        )
                        estadoPuntos.cliente?.takeIf { estadoPuntos.error == null }?.let {
                            Text(
                                stringResource(R.string.cliente_saldo_puntos, it.puntos),
                                style = MaterialTheme.typography.headlineSmall,
                                color = AppressoTheme.colores.primario,
                            )
                        }
                    }
                    TextButton(onClick = onAbrirPuntos) {
                        Text(stringResource(R.string.cliente_ver_puntos), color = AppressoTheme.colores.primario)
                    }
                }
            }
        }
        item(key = "titulo-menu") {
            Row(margen.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.cliente_menu_de_hoy),
                    style = MaterialTheme.typography.titleLarge,
                    color = AppressoTheme.colores.primario,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                if (categorias.isNotEmpty()) {
                    TextButton(onClick = { onAbrirMenu(null) }) {
                        Text(stringResource(R.string.cliente_ver_menu), color = AppressoTheme.colores.primario)
                    }
                }
            }
        }
        if (estadoMenu.desactualizado) {
            item(key = "menu-desactualizado") {
                MensajeConBorde(stringResource(R.string.menu_desactualizado), margen)
            }
        }
        when {
            estadoMenu.cargando && categorias.isEmpty() -> item(key = "cargando") {
                Row(margen, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = AppressoTheme.colores.acento, strokeWidth = 3.dp)
                    Text(stringResource(R.string.menu_cargando), color = AppressoTheme.colores.textoSecundario)
                }
            }

            estadoMenu.error != null && categorias.isEmpty() -> item(key = "error") {
                TarjetaSeccion(margen) {
                    Text(textoDe(estadoMenu.error), color = AppressoTheme.colores.texto)
                    TextButton(onClick = onReintentarMenu) {
                        Text(stringResource(R.string.cat_reintentar), color = AppressoTheme.colores.primario)
                    }
                }
            }

            visibles.isEmpty() -> item(key = "vacio") {
                TarjetaSeccion(margen) {
                    Text(
                        text = if (categorias.isEmpty()) stringResource(R.string.menu_vacio)
                        else stringResource(R.string.menu_buscar_sin_resultados, busqueda.trim()),
                        color = AppressoTheme.colores.textoSecundario,
                    )
                }
            }

            else -> visibles.forEach { categoria ->
                items(categoria.productos, key = { "producto-${it.id}" }) { producto ->
                    TarjetaMenuProducto(producto, margen, mostrarExistencias = false)
                }
            }
        }
    }
}

@Composable
private fun CategoriaCirculo(categoria: MenuCategoria, onClick: () -> Unit) {
    val foto = categoria.productos.firstOrNull { !it.imagenUrl.isNullOrBlank() }
    Column(
        modifier = Modifier
            .width(84.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier.size(50.dp).clip(CircleShape).background(AppressoTheme.colores.superficieSuave),
            contentAlignment = Alignment.Center,
        ) {
            if (foto?.imagenUrl != null) {
                ImagenProducto(foto.imagenUrl, categoria.nombre, 50.dp)
            } else {
                IconoCliente(TabCliente.Menu, AppressoTheme.colores.primario)
            }
        }
        Text(
            categoria.nombre,
            style = MaterialTheme.typography.labelMedium,
            color = AppressoTheme.colores.sobreCabecera,
            textAlign = TextAlign.Center,
        )
    }
}
