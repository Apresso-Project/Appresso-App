package com.appresso.app.ui.recompensas

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.data.recompensas.Nivel
import com.appresso.app.data.recompensas.TipoRecompensa
import com.appresso.app.ui.PantallaProvisional
import com.appresso.app.ui.theme.AppressoTheme

/**
 * Niveles de recompensa del administrador (SCRUM-159): lista del umbral más bajo al más alto, con
 * los desactivados, y el formulario "Guardar nivel". El estado viene de [NivelesViewModel].
 */
@Composable
fun NivelesScreen(
    estado: NivelesUiState,
    onNuevo: () -> Unit,
    onEditar: (Nivel) -> Unit,
    onDesactivar: (Nivel) -> Unit,
    onActivar: (Nivel) -> Unit,
    onReintentar: () -> Unit,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PantallaProvisional(titulo = stringResource(R.string.niv_titulo), modifier = modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onNuevo,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AppressoTheme.colores.primario, contentColor = AppressoTheme.colores.fondo),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.niv_nuevo), style = MaterialTheme.typography.titleMedium) }
            OutlinedButton(
                onClick = onVolver,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, AppressoTheme.colores.primario),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = AppressoTheme.colores.superficie, contentColor = AppressoTheme.colores.primario),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.niv_volver), style = MaterialTheme.typography.titleMedium) }
        }

        Text(stringResource(R.string.niv_explicacion), style = MaterialTheme.typography.bodyMedium, color = AppressoTheme.colores.textoSecundario)

        estado.errorAccion?.let { MensajeConBorde(textoDe(it)) }

        when {
            estado.cargando && estado.niveles.isEmpty() -> Centrado {
                val descripcion = stringResource(R.string.niv_cargando)
                CircularProgressIndicator(
                    color = AppressoTheme.colores.acento,
                    strokeWidth = 4.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = descripcion },
                )
            }

            estado.errorLista != null && estado.niveles.isEmpty() -> Centrado {
                MensajeConBorde(textoDe(estado.errorLista))
                OutlinedButton(
                    onClick = onReintentar,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, AppressoTheme.colores.primario),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = AppressoTheme.colores.superficie, contentColor = AppressoTheme.colores.primario),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.cat_reintentar), style = MaterialTheme.typography.titleMedium) }
            }

            estado.niveles.isEmpty() -> Centrado {
                Text(
                    stringResource(R.string.niv_vacio),
                    color = AppressoTheme.colores.texto,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
            }

            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                items(estado.niveles, key = { it.id }) { nivel ->
                    TarjetaNivel(
                        nivel = nivel,
                        ocupada = estado.procesandoId == nivel.id,
                        onEditar = { onEditar(nivel) },
                        onDesactivar = { onDesactivar(nivel) },
                        onActivar = { onActivar(nivel) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TarjetaNivel(
    nivel: Nivel,
    ocupada: Boolean,
    onEditar: () -> Unit,
    onDesactivar: () -> Unit,
    onActivar: () -> Unit,
) {
    val forma = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(2.dp, forma, ambientColor = AppressoTheme.colores.sombra.copy(alpha = 0.08f), spotColor = AppressoTheme.colores.sombra.copy(alpha = 0.08f))
            .clip(forma)
            .background(AppressoTheme.colores.superficie),
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(nivel.nombre, style = MaterialTheme.typography.titleMedium, color = AppressoTheme.colores.texto)
            Text(textoRecompensa(nivel), style = MaterialTheme.typography.bodyMedium, color = AppressoTheme.colores.primario)
            nivel.descripcion?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AppressoTheme.colores.textoSecundario) }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 6.dp),
            ) {
                Etiqueta(stringResource(R.string.niv_desde_puntos, nivel.puntosMinimos))
                Etiqueta(stringResource(R.string.niv_cuesta_puntos, nivel.costoPuntos))
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 4.dp),
            ) {
                // El estado va también en texto, no solo en color.
                val color = if (nivel.activa) AppressoTheme.colores.exito else AppressoTheme.colores.error
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(color),
                    )
                    Text(
                        stringResource(if (nivel.activa) R.string.niv_estado_activo else R.string.niv_estado_inactivo),
                        style = MaterialTheme.typography.labelLarge,
                        color = color,
                    )
                }
                if (nivel.usoUnico) {
                    Text(stringResource(R.string.niv_uso_unico), style = MaterialTheme.typography.labelLarge, color = AppressoTheme.colores.textoSecundario)
                }
            }
            textoVigencia(nivel)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AppressoTheme.colores.textoSecundario) }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(AppressoTheme.colores.fondo),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 8.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
        ) {
            AccionTexto(R.string.niv_editar, AppressoTheme.colores.primario, !ocupada, onEditar)
            if (nivel.activa) {
                AccionTexto(R.string.niv_desactivar, AppressoTheme.colores.error, !ocupada, onDesactivar)
            } else {
                AccionTexto(R.string.niv_activar, AppressoTheme.colores.exito, !ocupada, onActivar)
            }
            if (ocupada) {
                CircularProgressIndicator(
                    color = AppressoTheme.colores.acento,
                    strokeWidth = 3.dp,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .size(24.dp),
                )
            }
        }
    }
}

/** Formulario de crear o editar un nivel ("Guardar nivel", RF-54). */
@Composable
fun FormularioNivelDialog(
    estado: NivelesUiState,
    f: FormularioNivelUiState,
    vm: NivelesViewModel,
) {
    val editando = f.editando != null
    AlertDialog(
        onDismissRequest = vm::cerrarFormulario,
        title = { Text(stringResource(if (editando) R.string.niv_form_titulo_editar else R.string.niv_form_titulo_nuevo)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Campo(R.string.niv_form_nombre, f.nombre, vm::onNombreChange, f, CampoNivel.NOMBRE, capitalizar = true)
                Campo(
                    R.string.niv_form_descripcion, f.descripcion, vm::onDescripcionChange, f, CampoNivel.DESCRIPCION,
                    capitalizar = true, unaLinea = false,
                )

                Text(stringResource(R.string.niv_form_tipo), style = MaterialTheme.typography.labelLarge, color = AppressoTheme.colores.texto)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TipoRecompensa.entries.forEach { tipo ->
                        FilterChip(
                            selected = f.tipo == tipo,
                            onClick = { vm.onTipoChange(tipo) },
                            enabled = !f.guardando,
                            label = { Text(textoTipo(tipo)) },
                        )
                    }
                }
                when (f.tipo) {
                    TipoRecompensa.DESCUENTO_PORCENTAJE ->
                        Campo(R.string.niv_form_porcentaje, f.valor, vm::onValorChange, f, CampoNivel.VALOR, teclado = KeyboardType.Decimal)
                    TipoRecompensa.DESCUENTO_VALOR ->
                        Campo(R.string.niv_form_valor_pesos, f.valor, vm::onValorChange, f, CampoNivel.VALOR, teclado = KeyboardType.Decimal)
                    TipoRecompensa.PRODUCTO_GRATIS -> SelectorProducto(estado, f, vm)
                }

                Campo(
                    R.string.niv_form_puntos_minimos, f.puntosMinimos, vm::onPuntosMinimosChange, f, CampoNivel.PUNTOS_MINIMOS,
                    teclado = KeyboardType.Number,
                )
                Campo(
                    R.string.niv_form_costo, f.costoPuntos, vm::onCostoPuntosChange, f, CampoNivel.COSTO_PUNTOS,
                    teclado = KeyboardType.Number, ayuda = stringResource(R.string.niv_form_costo_ayuda),
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = f.usoUnico, onCheckedChange = vm::onUsoUnicoChange, enabled = !f.guardando)
                    Text(stringResource(R.string.niv_form_uso_unico), style = MaterialTheme.typography.bodyMedium, color = AppressoTheme.colores.texto)
                }

                Text(stringResource(R.string.niv_form_vigencia), style = MaterialTheme.typography.labelLarge, color = AppressoTheme.colores.texto)
                Campo(R.string.niv_form_desde, f.vigenteDesde, vm::onVigenteDesdeChange, f, CampoNivel.VIGENTE_DESDE, teclado = KeyboardType.Number)
                Campo(R.string.niv_form_hasta, f.vigenteHasta, vm::onVigenteHastaChange, f, CampoNivel.VIGENTE_HASTA, teclado = KeyboardType.Number)

                f.error?.let { Text(textoDe(it), color = AppressoTheme.colores.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = vm::guardar, enabled = !f.guardando) {
                Text(stringResource(if (f.guardando) R.string.niv_form_guardando else R.string.niv_form_guardar))
            }
        },
        dismissButton = {
            TextButton(onClick = vm::cerrarFormulario, enabled = !f.guardando) {
                Text(stringResource(R.string.cat_form_cancelar))
            }
        },
    )
}

@Composable
private fun Campo(
    etiqueta: Int,
    valor: String,
    onCambio: (String) -> Unit,
    f: FormularioNivelUiState,
    campo: CampoNivel,
    teclado: KeyboardType = KeyboardType.Text,
    capitalizar: Boolean = false,
    unaLinea: Boolean = true,
    ayuda: String? = null,
) {
    val error = f.errores[campo]
    OutlinedTextField(
        value = valor,
        onValueChange = onCambio,
        label = { Text(stringResource(etiqueta)) },
        singleLine = unaLinea,
        enabled = !f.guardando,
        isError = error != null,
        supportingText = (error?.let { textoDe(it) } ?: ayuda)?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(
            keyboardType = teclado,
            capitalization = if (capitalizar) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Productos activos que se pueden regalar; al editar se conserva el actual aunque ya no esté. */
@Composable
private fun SelectorProducto(estado: NivelesUiState, f: FormularioNivelUiState, vm: NivelesViewModel) {
    var abierto by remember { mutableStateOf(false) }
    val opciones = estado.productos.map { it.id to it.nombre } +
        listOfNotNull(
            f.editando?.takeIf { e -> e.productoGratisId != null && estado.productos.none { it.id == e.productoGratisId } }
                ?.let { it.productoGratisId!! to (it.productoGratisNombre ?: "#${it.productoGratisId}") },
        )
    val elegido = opciones.firstOrNull { it.first == f.productoId }?.second
    val error = f.errores[CampoNivel.PRODUCTO]

    Column {
        OutlinedButton(
            onClick = { abierto = true },
            enabled = !f.guardando && opciones.isNotEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(elegido ?: stringResource(R.string.niv_form_producto_elegir))
                Text("▾")
            }
        }
        DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            opciones.forEach { (id, nombre) ->
                DropdownMenuItem(
                    text = { Text(nombre) },
                    onClick = {
                        vm.onProductoChange(id)
                        abierto = false
                    },
                )
            }
        }
        when {
            error != null -> Text(textoDe(error), color = AppressoTheme.colores.error, style = MaterialTheme.typography.bodySmall)
            estado.cargandoProductos -> Text(stringResource(R.string.niv_form_productos_cargando), style = MaterialTheme.typography.bodySmall, color = AppressoTheme.colores.texto)
            estado.errorProductos -> TextButton(onClick = vm::reintentarProductos) {
                Text(stringResource(R.string.niv_form_productos_error), color = AppressoTheme.colores.error)
            }
            opciones.isEmpty() -> Text(stringResource(R.string.niv_form_sin_productos), style = MaterialTheme.typography.bodySmall, color = AppressoTheme.colores.texto)
        }
    }
}

@Composable
private fun Etiqueta(texto: String) {
    Text(
        text = texto,
        style = MaterialTheme.typography.labelSmall,
        color = AppressoTheme.colores.primario,
        modifier = Modifier
            .clip(CircleShape)
            .background(AppressoTheme.colores.fondo)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun ColumnScope.Centrado(contenido: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = contenido,
    )
}

@Composable
private fun MensajeConBorde(texto: String) {
    Text(
        text = texto,
        color = AppressoTheme.colores.texto,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AppressoTheme.colores.superficie)
            .border(1.5.dp, AppressoTheme.colores.error, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@Composable
private fun AccionTexto(texto: Int, color: Color, habilitado: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = habilitado,
        colors = ButtonDefaults.textButtonColors(contentColor = color, disabledContentColor = color.copy(alpha = 0.4f)),
        modifier = Modifier.heightIn(min = 44.dp),
    ) { Text(stringResource(texto), style = MaterialTheme.typography.titleMedium) }
}
