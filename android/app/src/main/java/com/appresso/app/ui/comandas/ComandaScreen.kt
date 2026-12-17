package com.appresso.app.ui.comandas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.data.comandas.CalculadoraComanda
import com.appresso.app.data.comandas.ClienteVinculado
import com.appresso.app.data.comandas.EstadoComanda
import com.appresso.app.data.comandas.LineaComanda
import com.appresso.app.data.menu.MenuProducto
import com.appresso.app.ui.PantallaProvisional
import com.appresso.app.ui.login.CampoTexto
import com.appresso.app.ui.menu.formatoPesos
import com.appresso.app.ui.theme.AppressoTheme
import java.math.BigDecimal

/**
 * Armado, resumen previo y detalle guardado con los importes del servidor. Desde el detalle se
 * agregan o quitan productos de una comanda enviada y se puede cancelar una comanda abierta.
 */
@Composable
fun ComandaScreen(
    estado: ComandaUiState,
    onFiltrar: (Long?) -> Unit,
    onAgregar: (MenuProducto) -> Unit,
    onQuitar: (MenuProducto) -> Unit,
    onObservaciones: (Long, String) -> Unit,
    onVerResumen: () -> Unit,
    onSeguirEditando: () -> Unit,
    onGuardar: () -> Unit,
    onReintentarMenu: () -> Unit,
    onReintentarDetalle: () -> Unit,
    onConfirmarEnvio: () -> Unit,
    onAbrirVinculacion: () -> Unit,
    onVolver: () -> Unit,
    desdeListado: Boolean,
    modifier: Modifier = Modifier,
    onEmpezarAAgregar: () -> Unit = {},
    onDescartarAgregado: () -> Unit = {},
    onPedirQuitarLinea: (LineaComanda) -> Unit = {},
    onPedirCancelar: () -> Unit = {},
    onConfirmarModificacion: (String?) -> Unit = {},
    onDescartarConfirmacion: () -> Unit = {},
) {
    val agregando = estado.agregandoAGuardada && estado.guardada != null
    val titulo = when {
        agregando && estado.paso == PasoComanda.ARMAR ->
            stringResource(R.string.comanda_agregar_titulo, estado.guardada!!.id, estado.mesaNombre)
        estado.paso == PasoComanda.RESUMEN -> stringResource(R.string.comanda_resumen_titulo, estado.mesaNombre)
        else -> stringResource(R.string.comanda_titulo, estado.mesaNombre)
    }
    // Mientras se agregan productos, "volver" regresa al detalle de la comanda, no a las mesas.
    val volver = if (agregando) onDescartarAgregado else onVolver
    PantallaProvisional(titulo = titulo, modifier = modifier) {
        when (estado.paso) {
            PasoComanda.ARMAR -> Armar(
                estado, onFiltrar, onAgregar, onQuitar, onObservaciones, onVerResumen, onReintentarMenu, volver,
            )
            PasoComanda.RESUMEN -> Resumen(estado, onSeguirEditando, onGuardar, onReintentarMenu, volver)
            PasoComanda.DETALLE -> Detalle(
                estado, onReintentarDetalle, onConfirmarEnvio, onAbrirVinculacion, onVolver, desdeListado,
                onEmpezarAAgregar, onPedirQuitarLinea, onPedirCancelar,
            )
        }
    }
    estado.confirmacion?.let {
        DialogoConfirmacion(it, estado.procesando, onConfirmarModificacion, onDescartarConfirmacion)
    }
}

// ------------------------------------------------------------------------------------ armar

@Composable
private fun ColumnScope.Armar(
    estado: ComandaUiState,
    onFiltrar: (Long?) -> Unit,
    onAgregar: (MenuProducto) -> Unit,
    onQuitar: (MenuProducto) -> Unit,
    onObservaciones: (Long, String) -> Unit,
    onVerResumen: () -> Unit,
    onReintentarMenu: () -> Unit,
    onVolverAMesas: () -> Unit,
) {
    BotonSecundario(
        stringResource(if (estado.agregandoAGuardada) R.string.comanda_volver_detalle else R.string.comanda_volver_mesas),
        onVolverAMesas,
    )

    if (estado.categorias.size > 1) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            ChipCategoria(stringResource(R.string.comanda_filtro_todas), estado.filtroCategoriaId == null) { onFiltrar(null) }
            estado.categorias.forEach { c ->
                ChipCategoria(c.nombre, estado.filtroCategoriaId == c.id) { onFiltrar(c.id) }
            }
        }
    }

    when {
        estado.cargandoMenu && estado.categorias.isEmpty() ->
            Centrado { Cargando(stringResource(R.string.comanda_cargando_menu)) }

        estado.errorMenu != null && estado.categorias.isEmpty() -> Centrado {
            MensajeConBorde(textoDe(estado.errorMenu))
            BotonSecundario(stringResource(R.string.cat_reintentar), onReintentarMenu)
        }

        estado.categorias.isEmpty() -> Centrado {
            Text(
                stringResource(R.string.comanda_menu_vacio),
                color = AppressoTheme.colores.texto,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }

        else -> LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f),
        ) {
            estado.visibles.forEach { categoria ->
                item(key = "categoria-${categoria.id}") {
                    Text(
                        categoria.nombre,
                        style = MaterialTheme.typography.titleLarge,
                        color = AppressoTheme.colores.primario,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .semantics { heading() },
                    )
                }
                items(categoria.productos, key = { "producto-${it.id}" }) { producto ->
                    TarjetaProducto(
                        producto = producto,
                        cantidad = estado.cantidadDe(producto.id),
                        editable = estado.editable,
                        observaciones = estado.observaciones[producto.id].orEmpty(),
                        onObservaciones = { onObservaciones(producto.id, it) },
                        onAgregar = { onAgregar(producto) },
                        onQuitar = { onQuitar(producto) },
                    )
                }
            }
        }
    }

    BarraTotal(estado, onVerResumen)
}

@Composable
private fun ChipCategoria(texto: String, seleccionado: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = seleccionado,
        onClick = onClick,
        label = { Text(texto, style = MaterialTheme.typography.labelLarge) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = AppressoTheme.colores.superficie,
            labelColor = AppressoTheme.colores.texto,
            selectedContainerColor = AppressoTheme.colores.primario,
            selectedLabelColor = AppressoTheme.colores.sobrePrimario,
        ),
    )
}

@Composable
private fun TarjetaProducto(
    producto: MenuProducto,
    cantidad: Int,
    editable: Boolean,
    observaciones: String,
    onObservaciones: (String) -> Unit,
    onAgregar: () -> Unit,
    onQuitar: () -> Unit,
) {
    val forma = RoundedCornerShape(16.dp)
    val seleccionado = cantidad > 0
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .shadow(2.dp, forma, ambientColor = AppressoTheme.colores.sombra.copy(alpha = 0.08f), spotColor = AppressoTheme.colores.sombra.copy(alpha = 0.08f))
            .clip(forma)
            .background(AppressoTheme.colores.superficie)
            .border(1.5.dp, if (seleccionado) AppressoTheme.colores.acento else AppressoTheme.colores.superficie, forma)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                Text(producto.nombre, style = MaterialTheme.typography.titleMedium, color = AppressoTheme.colores.texto)
                Text(formatoPesos(producto.precio), style = MaterialTheme.typography.bodyMedium, color = AppressoTheme.colores.textoSecundario)
                if (seleccionado) {
                    Text(
                        formatoPesos(CalculadoraComanda.subtotalLinea(producto.precio, cantidad)),
                        style = MaterialTheme.typography.titleMedium,
                        color = AppressoTheme.colores.primario,
                    )
                }
                if (cantidad >= producto.existencias) {
                    Text(stringResource(R.string.comanda_sin_mas_stock), style = MaterialTheme.typography.labelSmall, color = AppressoTheme.colores.advertencia)
                }
            }
            Selector(
                nombre = producto.nombre,
                cantidad = cantidad,
                puedeQuitar = editable && cantidad > 0,
                puedeAgregar = editable && cantidad < producto.existencias,
                onQuitar = onQuitar,
                onAgregar = onAgregar,
            )
        }
        if (seleccionado) {
            CampoTexto(
                etiqueta = stringResource(R.string.comanda_observaciones),
                placeholder = stringResource(R.string.comanda_observaciones_ayuda, MAX_OBSERVACIONES_COMANDA),
                valor = observaciones,
                onValorChange = onObservaciones,
                teclado = KeyboardOptions.Default,
                soloLectura = !editable,
            )
        }
    }
}

/** − cantidad +, con botones de 48 dp (área táctil mínima de la guía). */
@Composable
private fun Selector(
    nombre: String,
    cantidad: Int,
    puedeQuitar: Boolean,
    puedeAgregar: Boolean,
    onQuitar: () -> Unit,
    onAgregar: () -> Unit,
) {
    val descripcionCantidad = stringResource(R.string.comanda_cantidad, cantidad, nombre)
    Row(verticalAlignment = Alignment.CenterVertically) {
        BotonRedondo("−", stringResource(R.string.comanda_quitar, nombre), puedeQuitar, relleno = false, onQuitar)
        Text(
            cantidad.toString(),
            style = MaterialTheme.typography.titleLarge,
            color = if (cantidad > 0) AppressoTheme.colores.primario else AppressoTheme.colores.textoSecundario,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .widthIn(min = 32.dp)
                .semantics { contentDescription = descripcionCantidad },
        )
        BotonRedondo("+", stringResource(R.string.comanda_agregar, nombre), puedeAgregar, relleno = true, onAgregar)
    }
}

@Composable
private fun BotonRedondo(simbolo: String, descripcion: String, habilitado: Boolean, relleno: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = habilitado,
        modifier = Modifier
            .size(48.dp)
            .semantics { contentDescription = descripcion },
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (relleno) AppressoTheme.colores.primario else AppressoTheme.colores.fondo,
            contentColor = if (relleno) AppressoTheme.colores.sobrePrimario else AppressoTheme.colores.primario,
            disabledContainerColor = if (relleno) AppressoTheme.colores.primario.copy(alpha = 0.25f) else AppressoTheme.colores.fondo,
            disabledContentColor = if (relleno) AppressoTheme.colores.sobrePrimario else AppressoTheme.colores.textoSecundario.copy(alpha = 0.5f),
        ),
    ) {
        Text(simbolo, style = MaterialTheme.typography.titleLarge)
    }
}

/** Abajo, siempre a la vista: cuántos productos lleva, el total y el botón al resumen. */
@Composable
private fun BarraTotal(estado: ComandaUiState, onVerResumen: () -> Unit) {
    val forma = RoundedCornerShape(16.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .shadow(4.dp, forma, ambientColor = AppressoTheme.colores.sombra.copy(alpha = 0.10f), spotColor = AppressoTheme.colores.sombra.copy(alpha = 0.10f))
            .clip(forma)
            .background(AppressoTheme.colores.superficie)
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                pluralStringResource(R.plurals.comanda_unidades, estado.unidades, estado.unidades),
                style = MaterialTheme.typography.labelLarge,
                color = AppressoTheme.colores.textoSecundario,
            )
            Text(formatoPesos(estado.importes.total), style = MaterialTheme.typography.headlineMedium, color = AppressoTheme.colores.primario)
        }
        when {
            estado.error is ErrorComanda.Vacia -> MensajeConBorde(textoDe(estado.error))
            estado.vacia -> Text(
                stringResource(R.string.comanda_vacia_ayuda),
                style = MaterialTheme.typography.bodyMedium,
                color = AppressoTheme.colores.textoSecundario,
            )
        }
        BotonPrimario(
            stringResource(R.string.comanda_ver_resumen),
            onClick = onVerResumen,
            habilitado = !estado.vacia,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ------------------------------------------------------------------------------------ resumen

@Composable
private fun ColumnScope.Resumen(
    estado: ComandaUiState,
    onSeguirEditando: () -> Unit,
    onGuardar: () -> Unit,
    onReintentarMenu: () -> Unit,
    onVolverAMesas: () -> Unit,
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.weight(1f),
    ) {
        item {
            Tarjeta {
                estado.lineas.forEachIndexed { i, linea ->
                    if (i > 0) HorizontalDivider(color = AppressoTheme.colores.primario.copy(alpha = 0.1f))
                    FilaLinea(
                        nombre = linea.producto.nombre,
                        detalle = stringResource(R.string.comanda_linea_cantidad, linea.cantidad, formatoPesos(linea.producto.precio)),
                        subtotal = formatoPesos(linea.subtotal),
                        observaciones = linea.observaciones,
                    )
                }
            }
        }
        item { Importes(estado.importes.subtotal, estado.importes.descuento, estado.importes.total) }
        estado.guardada?.takeIf { estado.agregandoAGuardada }?.let { comanda ->
            item {
                Text(
                    stringResource(R.string.comanda_agregar_nota, comanda.id, formatoPesos(comanda.total)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppressoTheme.colores.textoSecundario,
                )
            }
        }
    }

    estado.error?.let { MensajeConBorde(textoDe(it)) }
    if (estado.cargandoMenu) {
        Cargando(stringResource(R.string.comanda_actualizando_menu))
    } else if (estado.errorMenu != null) {
        MensajeConBorde(textoDe(estado.errorMenu))
        BotonSecundario(stringResource(R.string.cat_reintentar), onReintentarMenu)
    }
    BotonPrimario(
        stringResource(
            when {
                estado.guardando -> R.string.comanda_guardando
                estado.agregandoAGuardada -> R.string.comanda_agregar_confirmar
                else -> R.string.comanda_guardar
            },
        ),
        onClick = onGuardar,
        habilitado = estado.puedeGuardar,
        modifier = Modifier.fillMaxWidth(),
    )
    BotonSecundario(
        stringResource(R.string.comanda_seguir_editando),
        onSeguirEditando,
        Modifier.fillMaxWidth(),
        habilitado = !estado.guardando,
    )
    if (estado.error != null) {
        BotonSecundario(
            stringResource(if (estado.agregandoAGuardada) R.string.comanda_volver_detalle else R.string.comanda_volver_mesas),
            onVolverAMesas,
            habilitado = !estado.guardando,
        )
    }
}

// ------------------------------------------------------------------------------------ detalle

@Composable
private fun ColumnScope.Detalle(
    estado: ComandaUiState,
    onReintentar: () -> Unit,
    onConfirmarEnvio: () -> Unit,
    onAbrirVinculacion: () -> Unit,
    onVolver: () -> Unit,
    desdeListado: Boolean,
    onEmpezarAAgregar: () -> Unit,
    onPedirQuitarLinea: (LineaComanda) -> Unit,
    onPedirCancelar: () -> Unit,
) {
    val guardada = estado.guardada
    if (guardada != null) {
        DetalleGuardado(
            estado, onReintentar, onConfirmarEnvio, onAbrirVinculacion,
            onPedirQuitarLinea.takeIf { estado.puedeQuitarLineas },
        )
        if (estado.procesando) Cargando(stringResource(R.string.comanda_procesando))
        if (guardada.sePuedeAgregar) {
            BotonPrimario(
                stringResource(R.string.comanda_agregar_productos),
                onEmpezarAAgregar,
                Modifier.fillMaxWidth(),
                habilitado = estado.puedeAgregarAGuardada,
            )
        }
        if (guardada.sePuedeCancelar) {
            TextButton(
                onClick = onPedirCancelar,
                enabled = estado.puedeCancelar,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(R.string.comanda_cancelar),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (estado.puedeCancelar) AppressoTheme.colores.error else AppressoTheme.colores.error.copy(alpha = 0.4f),
                )
            }
        }
    } else {
        Centrado {
            if (estado.cargandoDetalle) Cargando(stringResource(R.string.comanda_cargando_detalle))
            estado.error?.let {
                MensajeConBorde(textoDe(it))
                BotonSecundario(stringResource(R.string.cat_reintentar), onReintentar)
            }
        }
    }
    BotonSecundario(
        stringResource(if (desdeListado) R.string.comanda_volver_listado else R.string.comanda_volver_mesas),
        onVolver,
        Modifier.fillMaxWidth(),
        habilitado = !estado.operacionEnCurso,
    )
}

/** Si la comanda se puede modificar, cada línea guardada tiene su botón para quitarla. */
@Composable
private fun ColumnScope.DetalleGuardado(
    estado: ComandaUiState,
    onReintentar: () -> Unit,
    onConfirmarEnvio: () -> Unit,
    onAbrirVinculacion: () -> Unit,
    onQuitar: ((LineaComanda) -> Unit)?,
) {
    val comanda = estado.guardada ?: return
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.weight(1f),
    ) {
        item {
            MensajeConBorde(
                stringResource(R.string.comanda_detalle_estado, comanda.id, textoDe(comanda.estado)),
                color = if (comanda.estado == EstadoComanda.PENDIENTE) AppressoTheme.colores.advertencia else AppressoTheme.colores.exito,
            )
        }
        if (estado.envioSinConfirmar) {
            item {
                val aviso = if (estado.error == ErrorComanda.SinConexion) {
                    R.string.comanda_envio_sin_conexion
                } else {
                    R.string.comanda_envio_sin_confirmar
                }
                MensajeConBorde(stringResource(aviso))
            }
        }
        estado.error?.takeUnless { estado.envioSinConfirmar && it == ErrorComanda.SinConexion }?.let {
            item { MensajeConBorde(textoDe(it)) }
        }
        if (estado.envioSinConfirmar || estado.error != null || estado.cargandoDetalle) {
            item {
                BotonSecundario(
                    stringResource(
                        if (estado.cargandoDetalle) R.string.comanda_cargando_detalle else R.string.comanda_consultar_estado,
                    ),
                    onReintentar,
                    habilitado = !estado.cargandoDetalle && !estado.operacionEnCurso,
                )
            }
        }
        if (comanda.estado == EstadoComanda.PENDIENTE) {
            item {
                BotonPrimario(
                    stringResource(if (estado.enviando) R.string.comanda_enviando else R.string.comanda_confirmar_envio),
                    onConfirmarEnvio,
                    Modifier.fillMaxWidth(),
                    habilitado = estado.puedeConfirmar,
                )
            }
        }
        estado.cliente?.let { ficha -> item { FichaCliente(ficha) } }
        if (estado.cliente == null && comanda.clienteId != null) {
            item { MensajeConBorde(stringResource(R.string.comanda_cliente_vinculado), color = AppressoTheme.colores.exito) }
        }
        if (comanda.estado != EstadoComanda.CERRADA) {
            item {
                val etiqueta = if (comanda.clienteId == null) {
                    R.string.comanda_vincular_cliente
                } else {
                    R.string.comanda_consultar_cliente
                }
                BotonSecundario(stringResource(etiqueta), onAbrirVinculacion, habilitado = estado.puedeVincular)
            }
        }
        if (comanda.lineas.isEmpty()) {
            item { MensajeConBorde(stringResource(R.string.comanda_sin_productos)) }
        } else item {
            Tarjeta {
                comanda.lineas.forEachIndexed { i, linea ->
                    if (i > 0) HorizontalDivider(color = AppressoTheme.colores.primario.copy(alpha = 0.1f))
                    FilaLinea(
                        nombre = linea.productoNombre,
                        detalle = stringResource(R.string.comanda_linea_cantidad, linea.cantidad, formatoPesos(linea.precioUnitario)),
                        subtotal = formatoPesos(linea.subtotal),
                        observaciones = linea.observaciones,
                        marca = stringResource(R.string.comanda_agregado_despues).takeIf { linea.agregadoDespuesDeEnvio },
                        onQuitar = if (onQuitar != null && linea.id != null) ({ onQuitar(linea) }) else null,
                        descripcionQuitar = stringResource(R.string.comanda_quitar_linea_descripcion, linea.productoNombre),
                    )
                }
            }
        }
        item { Importes(comanda.subtotal, comanda.descuento, comanda.total) }
    }
}

/** Confirma antes de quitar un producto o cancelar la comanda; al cancelar se puede dar un motivo. */
@Composable
private fun DialogoConfirmacion(
    confirmacion: Confirmacion,
    procesando: Boolean,
    onConfirmar: (String?) -> Unit,
    onDescartar: () -> Unit,
) {
    var motivo by rememberSaveable { mutableStateOf("") }
    val cancelar = confirmacion is Confirmacion.Cancelar
    AlertDialog(
        onDismissRequest = onDescartar,
        title = {
            Text(stringResource(if (cancelar) R.string.comanda_cancelar_titulo else R.string.comanda_quitar_titulo))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (confirmacion) {
                    is Confirmacion.QuitarLinea -> Text(
                        stringResource(
                            R.string.comanda_quitar_texto,
                            confirmacion.linea.cantidad,
                            confirmacion.linea.productoNombre,
                        ),
                    )
                    Confirmacion.Cancelar -> {
                        Text(stringResource(R.string.comanda_cancelar_texto))
                        CampoTexto(
                            etiqueta = stringResource(R.string.comanda_cancelar_motivo),
                            placeholder = stringResource(R.string.comanda_cancelar_motivo_ayuda, MAX_MOTIVO_CANCELACION),
                            valor = motivo,
                            onValorChange = { motivo = it.take(MAX_MOTIVO_CANCELACION) },
                            teclado = KeyboardOptions.Default,
                            soloLectura = procesando,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirmar(motivo.takeIf { cancelar }) }, enabled = !procesando) {
                Text(
                    stringResource(if (cancelar) R.string.comanda_cancelar_si else R.string.comanda_quitar_si),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDescartar, enabled = !procesando) {
                Text(stringResource(R.string.comanda_confirmar_no), color = AppressoTheme.colores.primario)
            }
        },
    )
}

@Composable
private fun FichaCliente(cliente: ClienteVinculado) {
    Tarjeta {
        Text("${cliente.nombre} ${cliente.apellido}", style = MaterialTheme.typography.titleMedium, color = AppressoTheme.colores.texto)
        Text(
            pluralStringResource(R.plurals.cliente_puntos, cliente.puntos, cliente.puntos),
            style = MaterialTheme.typography.titleMedium,
            color = AppressoTheme.colores.primario,
        )
        Text(stringResource(R.string.comanda_recompensas_disponibles), style = MaterialTheme.typography.labelLarge, color = AppressoTheme.colores.texto)
        if (cliente.recompensas.isEmpty()) {
            Text(stringResource(R.string.comanda_sin_recompensas), color = AppressoTheme.colores.textoSecundario)
        }
        cliente.recompensas.forEach { premio ->
            HorizontalDivider(color = AppressoTheme.colores.primario.copy(alpha = 0.1f))
            Text(premio.nombre, style = MaterialTheme.typography.titleSmall, color = AppressoTheme.colores.texto)
            premio.descripcion?.takeIf(String::isNotBlank)?.let { Text(it, color = AppressoTheme.colores.textoSecundario) }
            Text(pluralStringResource(R.plurals.comanda_costo_recompensa, premio.costoPuntos, premio.costoPuntos), color = AppressoTheme.colores.textoSecundario)
        }
    }
}

// ------------------------------------------------------------------------------------ piezas

@Composable
private fun Tarjeta(contenido: @Composable ColumnScope.() -> Unit) {
    val forma = RoundedCornerShape(16.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .shadow(2.dp, forma, ambientColor = AppressoTheme.colores.sombra.copy(alpha = 0.08f), spotColor = AppressoTheme.colores.sombra.copy(alpha = 0.08f))
            .clip(forma)
            .background(AppressoTheme.colores.superficie)
            .padding(16.dp),
        content = contenido,
    )
}

@Composable
private fun FilaLinea(
    nombre: String,
    detalle: String,
    subtotal: String,
    observaciones: String?,
    marca: String? = null,
    onQuitar: (() -> Unit)? = null,
    descripcionQuitar: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(nombre, style = MaterialTheme.typography.titleMedium, color = AppressoTheme.colores.texto)
            Text(detalle, style = MaterialTheme.typography.bodyMedium, color = AppressoTheme.colores.textoSecundario)
            observaciones?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AppressoTheme.colores.texto) }
            marca?.let { ChipEstado(it, AppressoTheme.colores.acento, Modifier.padding(top = 4.dp)) }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(subtotal, style = MaterialTheme.typography.titleMedium, color = AppressoTheme.colores.primario)
            if (onQuitar != null) {
                TextButton(
                    onClick = onQuitar,
                    modifier = Modifier.semantics { descripcionQuitar?.let { contentDescription = it } },
                ) {
                    Text(stringResource(R.string.comanda_quitar_linea), color = AppressoTheme.colores.error)
                }
            }
        }
    }
}

/** Subtotal, descuento (solo si hay) y total: total = subtotal − descuento. */
@Composable
private fun Importes(subtotal: BigDecimal, descuento: BigDecimal, total: BigDecimal) {
    Tarjeta {
        FilaImporte(stringResource(R.string.comanda_subtotal), formatoPesos(subtotal))
        if (descuento.signum() > 0) {
            FilaImporte(stringResource(R.string.comanda_descuento), "− " + formatoPesos(descuento))
        }
        HorizontalDivider(color = AppressoTheme.colores.primario.copy(alpha = 0.1f))
        FilaImporte(stringResource(R.string.comanda_total), formatoPesos(total), destacado = true)
    }
}
