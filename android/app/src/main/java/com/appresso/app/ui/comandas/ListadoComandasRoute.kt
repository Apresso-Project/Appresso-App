package com.appresso.app.ui.comandas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.appresso.app.R
import com.appresso.app.data.comandas.ComandaResumen
import com.appresso.app.data.comandas.EstadoComanda
import com.appresso.app.ui.PantallaProvisional
import com.appresso.app.ui.menu.formatoPesos
import com.appresso.app.ui.theme.AppressoTheme

@Composable
fun ListadoComandasRoute(
    viewModel: ListadoComandasViewModel,
    onAbrir: (ComandaResumen) -> Unit,
    onVolver: () -> Unit,
) {
    val estado by viewModel.estado.collectAsStateWithLifecycle()
    PantallaProvisional(titulo = stringResource(R.string.comandas_del_dia)) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "filtros") {
                Filtros(estado, viewModel::filtrarPorEstado, viewModel::filtrarPorMesa)
            }
            val hayFiltros = estado.filtroEstado != null || estado.filtroMesaId != null
            if (hayFiltros || estado.comandas.isNotEmpty()) {
                item(key = "resumen") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val cantidad = estado.comandas.size
                        if (cantidad > 0) {
                            Text(
                                pluralStringResource(R.plurals.comandas_resultados, cantidad, cantidad),
                                color = AppressoTheme.colores.textoSecundario,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        if (hayFiltros) {
                            TextButton(onClick = viewModel::quitarFiltros) {
                                Text(stringResource(R.string.comandas_quitar_filtros), color = AppressoTheme.colores.primario)
                            }
                        }
                    }
                }
            }
            estado.errorMesas?.takeUnless { it == estado.error }?.let {
                item(key = "error-mesas") { MensajeConBorde(stringResource(R.string.comandas_error_mesas, textoDe(it))) }
            }
            estado.error?.let { item(key = "error") { MensajeConBorde(textoDe(it)) } }
            if (estado.comandas.isEmpty() && (estado.cargando || estado.error == null)) {
                item(key = "estado") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (estado.cargando) {
                            Cargando(stringResource(R.string.comandas_cargando))
                        } else {
                            Text(stringResource(R.string.comandas_sin_resultados), color = AppressoTheme.colores.textoSecundario)
                        }
                    }
                }
            }
            items(estado.comandas, key = { it.id }) { comanda ->
                FilaComanda(comanda) { onAbrir(comanda) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            BotonSecundario(stringResource(R.string.mesas_titulo), onVolver, Modifier.weight(1f))
            BotonSecundario(
                stringResource(R.string.mesas_actualizar),
                viewModel::actualizar,
                Modifier.weight(1f),
                habilitado = !estado.cargando && !estado.cargandoMesas,
            )
        }
    }
}

@Composable
private fun Filtros(
    estado: ListadoComandasUiState,
    onEstado: (EstadoComanda?) -> Unit,
    onMesa: (Long?) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        val estados = listOf(null to stringResource(R.string.comandas_todos_estados)) +
            EstadoComanda.entries.map { it to textoDe(it) }
        val mesas = listOf(null to stringResource(R.string.comandas_todas_mesas)) +
            estado.mesas.map { it.id to it.nombre }
        Selector(
            etiqueta = stringResource(R.string.comandas_filtro_estado),
            opciones = estados,
            seleccionado = estado.filtroEstado,
            onSeleccionar = onEstado,
            modifier = Modifier.weight(1f),
        )
        Selector(
            etiqueta = stringResource(R.string.comandas_filtro_mesa),
            opciones = mesas,
            seleccionado = estado.filtroMesaId,
            onSeleccionar = onMesa,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun <T> Selector(
    etiqueta: String,
    opciones: List<Pair<T?, String>>,
    seleccionado: T?,
    onSeleccionar: (T?) -> Unit,
    modifier: Modifier,
) {
    var abierto by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(etiqueta, style = MaterialTheme.typography.labelLarge, color = AppressoTheme.colores.texto)
        Box {
            OutlinedButton(
                onClick = { abierto = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    opciones.firstOrNull { it.first == seleccionado }?.second ?: opciones.first().second,
                    color = AppressoTheme.colores.primario, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
                opciones.forEach { (valor, texto) ->
                    DropdownMenuItem(
                        text = { Text(texto) },
                        onClick = {
                            abierto = false
                            onSeleccionar(valor)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FilaComanda(comanda: ComandaResumen, onAbrir: () -> Unit) {
    Card(
        onClick = onAbrir,
        colors = CardDefaults.cardColors(containerColor = AppressoTheme.colores.superficie),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.comandas_fila, comanda.id, comanda.mesaNombre),
                style = MaterialTheme.typography.titleMedium,
                color = AppressoTheme.colores.texto,
            )
            FilaImporte(textoDe(comanda.estado), formatoPesos(comanda.total))
        }
    }
}
