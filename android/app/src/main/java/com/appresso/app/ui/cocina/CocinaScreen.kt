package com.appresso.app.ui.cocina

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.appresso.app.R
import com.appresso.app.data.cocina.ComandaCocina
import com.appresso.app.data.cocina.EstadoCocina
import com.appresso.app.data.cocina.ItemCocina
import com.appresso.app.data.cocina.NovedadCocina
import com.appresso.app.tiemporeal.EstadoConexion
import com.appresso.app.tiemporeal.InfoConexion
import com.appresso.app.ui.PantallaProvisional
import com.appresso.app.ui.theme.AppressoTheme
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Pantalla de cocina (3.3.1 y 5.1.1): las comandas activas en tarjetas grandes, **en orden de llegada**
 * (la más antigua primero, con su turno «#1», «#2»…), con mesa, estado, hora de llegada y minutos de
 * espera, y cada producto con su cantidad y observaciones completas.
 *
 * Pensada para leerse **desde la distancia típica de una cocina** (1,5 a 2 m de una tableta): mesa en
 * 34 sp, productos en 26 sp y observaciones en 20 sp; el estado y las marcas siempre en texto, el color
 * solo acompaña (RNF-17).
 *
 * Cocinero y administrador (RF-25) ven en cada tarjeta el botón del siguiente paso: «Iniciar preparación»
 * (pendiente → en preparación) o «Marcar como lista» (en preparación → lista, con confirmación porque avisa
 * al mesero y no se deshace). Los demás roles no ven botones. Las alertas de comanda
 * nueva y de productos agregados o eliminados (RF-21) aparecen arriba y resaltan la tarjeta; se quitan
 * solas. Una rejilla adaptable pone varias columnas en una tableta y una sola en el teléfono, sin
 * desplazamiento horizontal. Solo dibuja: el estado viene de [CocinaViewModel] y la conexión de
 * `ConexionTiempoReal`.
 *
 * @param ahora hora actual, para los minutos de espera; la ruta la actualiza cada 30 s.
 */
@Composable
fun CocinaScreen(
    estado: CocinaUiState,
    conexion: InfoConexion,
    onReintentar: () -> Unit,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
    ahora: Instant = Instant.now(),
    onDescartarAviso: (Long) -> Unit = {},
    onAvanzar: (Long, EstadoCocina) -> Unit = { _, _ -> },
    onDescartarErrorAvance: () -> Unit = {},
) {
    // Terminar una comanda avisa al mesero y no se deshace: se pide confirmar. Sobrevive a girar la pantalla.
    var porTerminar by rememberSaveable { mutableStateOf<Long?>(null) }
    val comandaPorTerminar = estado.comandas.firstOrNull {
        it.id == porTerminar && it.estado == EstadoCocina.EN_PREPARACION
    }
    if (comandaPorTerminar != null) {
        AlertDialog(
            onDismissRequest = { porTerminar = null },
            title = { Text(stringResource(R.string.cocina_confirmar_lista_titulo)) },
            text = { Text(stringResource(R.string.cocina_confirmar_lista_texto, comandaPorTerminar.mesa)) },
            confirmButton = {
                TextButton(onClick = {
                    porTerminar = null
                    onAvanzar(comandaPorTerminar.id, EstadoCocina.LISTA)
                }) { Text(stringResource(R.string.cocina_confirmar_lista_si)) }
            },
            dismissButton = {
                TextButton(onClick = { porTerminar = null }) { Text(stringResource(R.string.cocina_confirmar_lista_no)) }
            },
        )
    }
    PantallaProvisional(titulo = stringResource(R.string.cocina_titulo), modifier = modifier) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedButton(
                onClick = onVolver,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, AppressoTheme.colores.primario),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = AppressoTheme.colores.superficie, contentColor = AppressoTheme.colores.primario),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.cocina_volver), style = MaterialTheme.typography.titleMedium) }
            if (estado.comandas.isNotEmpty()) {
                Text(
                    text = pluralStringResource(
                        R.plurals.cocina_comandas_activas,
                        estado.comandas.size,
                        estado.comandas.size,
                    ),
                    style = EstilosCocina.encabezado,
                    color = AppressoTheme.colores.texto,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        IndicadorConexion(conexion)
        if (estado.desactualizada) {
            // La conexión puede figurar como activa y aun así la última actualización haber fallado.
            MensajeConBorde(stringResource(R.string.cocina_desactualizada))
        }
        PanelAvisos(estado.avisos, onDescartarAviso)
        estado.errorAvance?.let { error ->
            val ocultar = stringResource(R.string.cocina_aviso_ocultar)
            Box(
                Modifier
                    .semantics { liveRegion = LiveRegionMode.Assertive }
                    .clickable(onClickLabel = ocultar, onClick = onDescartarErrorAvance),
            ) { MensajeConBorde(textoDe(error)) }
        }

        when {
            estado.cargando && estado.comandas.isEmpty() -> Centrado {
                val descripcion = stringResource(R.string.cocina_cargando)
                CircularProgressIndicator(
                    color = AppressoTheme.colores.acento,
                    strokeWidth = 4.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = descripcion },
                )
            }

            estado.error != null && estado.comandas.isEmpty() -> Centrado {
                MensajeConBorde(textoDe(estado.error))
                OutlinedButton(
                    onClick = onReintentar,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, AppressoTheme.colores.primario),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = AppressoTheme.colores.superficie, contentColor = AppressoTheme.colores.primario),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.cat_reintentar), style = MaterialTheme.typography.titleMedium) }
            }

            estado.comandas.isEmpty() -> Centrado {
                Text(
                    stringResource(R.string.cocina_vacio),
                    color = AppressoTheme.colores.texto,
                    style = EstilosCocina.encabezado,
                    textAlign = TextAlign.Center,
                )
            }

            else -> {
                val resaltadas = estado.resaltadas
                val nuevas = estado.avisos
                    .filter { it.novedad is NovedadCocina.ComandaNueva }
                    .mapTo(HashSet()) { it.novedad.comandaId }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 360.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    itemsIndexed(estado.comandas, key = { _, c -> c.id }) { indice, comanda ->
                        TarjetaComanda(
                            comanda = comanda,
                            turno = indice + 1,
                            ahora = ahora,
                            resaltada = comanda.id in resaltadas,
                            nueva = comanda.id in nuevas,
                            puedeAvanzar = estado.puedeCambiarEstado,
                            avanzando = comanda.id in estado.avanzando,
                            onAvanzar = {
                                // «Lista» pide confirmar; iniciar la preparación es inmediato y se corrige a tiempo.
                                if (comanda.estado == EstadoCocina.EN_PREPARACION) porTerminar = comanda.id
                                else onAvanzar(comanda.id, EstadoCocina.EN_PREPARACION)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Tamaños pensados para leerse a 1,5–2 m (5.1.1). Parten de la tipografía de la app. */
private object EstilosCocina {
    val encabezado: TextStyle
        @Composable get() = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp)
    val mesa: TextStyle
        @Composable get() = MaterialTheme.typography.headlineMedium.copy(fontSize = 34.sp, lineHeight = 40.sp)
    val turno: TextStyle
        @Composable get() = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp, lineHeight = 28.sp)
    val estado: TextStyle
        @Composable get() = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, lineHeight = 26.sp)
    val hora: TextStyle
        @Composable get() = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp)
    val item: TextStyle
        @Composable get() = MaterialTheme.typography.titleLarge.copy(fontSize = 26.sp, lineHeight = 32.sp)
    val observaciones: TextStyle
        @Composable get() = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp, lineHeight = 28.sp)
    val marca: TextStyle
        @Composable get() = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold)
    val aviso: TextStyle
        @Composable get() = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp)
}

/**
 * Dice si lo que se ve puede estar atrasado (RNF-21): mientras no haya conexión en vivo la lista
 * puede no reflejar los últimos cambios. Con la conexión activa no muestra nada.
 */
@Composable
private fun IndicadorConexion(conexion: InfoConexion) {
    val texto = when (conexion.estado) {
        EstadoConexion.CONECTADO -> return
        EstadoConexion.DESCONECTADO, EstadoConexion.CONECTANDO -> stringResource(R.string.cocina_conectando)
        EstadoConexion.ESPERANDO_REINTENTO -> {
            val segundos = conexion.esperaMs?.let { ((it + 999) / 1000).toInt() }
            if (segundos != null && segundos > 0) {
                stringResource(R.string.cocina_sin_conexion_reintento, segundos)
            } else {
                stringResource(R.string.cocina_sin_conexion)
            }
        }
    }
    val sinConexion = conexion.estado == EstadoConexion.ESPERANDO_REINTENTO
    Text(
        text = texto,
        color = AppressoTheme.colores.texto,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AppressoTheme.colores.superficie)
            .border(1.5.dp, if (sinConexion) AppressoTheme.colores.error else AppressoTheme.colores.acento, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

/**
 * Alertas de comanda nueva y de productos agregados o eliminados (RF-21). Se anuncian a los lectores de
 * pantalla, se quitan solas y tocarlas las oculta antes de tiempo.
 */
@Composable
private fun PanelAvisos(avisos: List<AvisoCocina>, onDescartar: (Long) -> Unit) {
    if (avisos.isEmpty()) return
    val desplazamiento = rememberScrollState()
    LaunchedEffect(avisos.first().id) {
        desplazamiento.scrollTo(0)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                // Reserva espacio para las comandas aunque lleguen varios avisos a la vez.
                .heightIn(max = maxHeight / 2)
                .verticalScroll(desplazamiento)
                .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            avisos.forEach { aviso ->
                val (fondo, texto) = when (val n = aviso.novedad) {
                    is NovedadCocina.ComandaNueva -> AppressoTheme.colores.acento to stringResource(R.string.cocina_aviso_nueva, n.mesa)
                    is NovedadCocina.ProductoAgregado -> AppressoTheme.colores.primario to
                        stringResource(R.string.cocina_aviso_agregado, n.mesa, n.item.cantidad, n.item.producto)
                    is NovedadCocina.ProductoEliminado -> AppressoTheme.colores.error to
                        stringResource(R.string.cocina_aviso_eliminado, n.mesa, n.item.cantidad, n.item.producto)
                }
                val ocultar = stringResource(R.string.cocina_aviso_ocultar)
                Text(
                    text = texto,
                    style = EstilosCocina.aviso,
                    fontWeight = FontWeight.Bold,
                    color = AppressoTheme.colores.sobreColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(fondo)
                        .clickable(onClickLabel = ocultar) { onDescartar(aviso.id) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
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
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AppressoTheme.colores.superficie)
            .border(1.5.dp, AppressoTheme.colores.error, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@Composable
private fun TarjetaComanda(
    comanda: ComandaCocina,
    turno: Int,
    ahora: Instant,
    resaltada: Boolean,
    nueva: Boolean,
    puedeAvanzar: Boolean,
    avanzando: Boolean,
    onAvanzar: () -> Unit,
) {
    val forma = RoundedCornerShape(16.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .shadow(2.dp, forma, ambientColor = AppressoTheme.colores.sombra.copy(alpha = 0.08f), spotColor = AppressoTheme.colores.sombra.copy(alpha = 0.08f))
            .clip(forma)
            .background(AppressoTheme.colores.superficie)
            .border(if (resaltada) 5.dp else 2.dp, if (resaltada) AppressoTheme.colores.acento else colorDe(comanda.estado), forma)
            .padding(18.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            val descripcionTurno = stringResource(R.string.cocina_turno_desc, turno)
            Text(
                text = stringResource(R.string.cocina_turno, turno),
                style = EstilosCocina.turno,
                color = AppressoTheme.colores.sobrePrimario,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(AppressoTheme.colores.primario)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .clearAndSetSemantics { contentDescription = descripcionTurno },
            )
            Text(
                text = comanda.mesa,
                style = EstilosCocina.mesa,
                fontWeight = FontWeight.Bold,
                color = AppressoTheme.colores.texto,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            EtiquetaEstado(comanda.estado)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            comanda.fechaEnvio?.let {
                Text(
                    text = stringResource(R.string.cocina_llego_a_las, horaLocal(it)) + " · " + textoEspera(it, ahora),
                    style = EstilosCocina.hora,
                    color = AppressoTheme.colores.texto,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            if (resaltada) {
                Marca(
                    texto = stringResource(if (nueva) R.string.cocina_nueva else R.string.cocina_con_cambios),
                    fondo = AppressoTheme.colores.acento,
                )
            }
        }
        comanda.items.forEach { ItemDeComanda(it) }
        val textoBoton = when (comanda.estado) {
            EstadoCocina.PENDIENTE -> R.string.cocina_iniciar_preparacion
            EstadoCocina.EN_PREPARACION -> R.string.cocina_marcar_lista
            EstadoCocina.LISTA -> null
        }
        // Solo cocinero y administrador (RF-25): para los demás roles el botón ni existe.
        if (puedeAvanzar && textoBoton != null) {
            Button(
                onClick = onAvanzar,
                enabled = !avanzando,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AppressoTheme.colores.primario, contentColor = AppressoTheme.colores.sobreColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
            ) {
                Text(
                    text = stringResource(if (avanzando) R.string.cocina_avanzando else textoBoton),
                    style = EstilosCocina.estado,
                )
            }
        }
    }
}

@Composable
private fun textoEspera(llegada: Instant, ahora: Instant): String {
    val minutos = minutosDeEspera(llegada, ahora)
    return if (minutos < 1) stringResource(R.string.cocina_recien_llegada)
    else stringResource(R.string.cocina_hace_minutos, minutos)
}

@Composable
private fun colorDe(estado: EstadoCocina) = when (estado) {
    EstadoCocina.PENDIENTE -> AppressoTheme.colores.acento
    EstadoCocina.EN_PREPARACION -> AppressoTheme.colores.primario
    EstadoCocina.LISTA -> AppressoTheme.colores.listo
}

/** El estado va siempre en texto; el color solo acompaña (RNF-17). */
@Composable
private fun EtiquetaEstado(estado: EstadoCocina) {
    val (fondo, texto) = when (estado) {
        EstadoCocina.PENDIENTE -> AppressoTheme.colores.cocinaPendiente to R.string.cocina_estado_pendiente
        EstadoCocina.EN_PREPARACION -> AppressoTheme.colores.cocinaEnPreparacion to R.string.cocina_estado_en_preparacion
        EstadoCocina.LISTA -> AppressoTheme.colores.cocinaLista to R.string.cocina_estado_lista
    }
    Text(
        text = stringResource(texto),
        style = EstilosCocina.estado,
        color = AppressoTheme.colores.texto,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(fondo)
            .border(2.dp, colorDe(estado), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

/**
 * Cantidad y producto grandes; las observaciones y las marcas «Agregado» y «Eliminado» destacadas y sin
 * recortar. Un producto eliminado va tachado y atenuado: ya no se prepara (5.1.1).
 */
@Composable
private fun ItemDeComanda(item: ItemCocina) {
    val descripcionEliminado = if (item.eliminado) {
        stringResource(R.string.cocina_item_eliminado_desc, item.cantidad, item.producto)
    } else {
        null
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (descripcionEliminado != null) {
                    Modifier.clearAndSetSemantics { contentDescription = descripcionEliminado }
                } else {
                    Modifier
                },
            ),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.cocina_item, item.cantidad, item.producto),
                style = EstilosCocina.item,
                fontWeight = FontWeight.SemiBold,
                color = if (item.eliminado) AppressoTheme.colores.textoSecundario else AppressoTheme.colores.texto,
                textDecoration = if (item.eliminado) TextDecoration.LineThrough else null,
                modifier = Modifier.weight(1f, fill = false),
            )
            when {
                item.eliminado -> Marca(stringResource(R.string.cocina_eliminado), fondo = AppressoTheme.colores.error)
                item.agregado -> Marca(stringResource(R.string.cocina_agregado), fondo = AppressoTheme.colores.primario)
            }
        }
        item.observaciones?.let {
            Text(
                text = stringResource(R.string.cocina_observaciones, it),
                style = EstilosCocina.observaciones,
                color = if (item.eliminado) AppressoTheme.colores.textoSecundario else AppressoTheme.colores.texto,
                textDecoration = if (item.eliminado) TextDecoration.LineThrough else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(AppressoTheme.colores.fondo)
                    .border(1.5.dp, if (item.eliminado) AppressoTheme.colores.textoSecundario else AppressoTheme.colores.acento, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun Marca(texto: String, fondo: Color) {
    Text(
        text = texto,
        style = EstilosCocina.marca,
        color = AppressoTheme.colores.sobreColor,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(fondo)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun textoDe(error: ErrorAvance): String = when (error) {
    ErrorAvance.SinConexion -> stringResource(R.string.cocina_avance_sin_conexion)
    ErrorAvance.ErrorDelServidor -> stringResource(R.string.cat_error_servidor)
    ErrorAvance.YaCambio -> stringResource(R.string.cocina_avance_ya_cambio)
    ErrorAvance.NoExiste -> stringResource(R.string.cocina_avance_no_existe)
    is ErrorAvance.SinPermiso -> error.mensajeServidor ?: stringResource(R.string.error_prohibido)
}

@Composable
private fun textoDe(error: ErrorCocina): String = when (error) {
    ErrorCocina.SinConexion -> stringResource(R.string.error_sin_conexion)
    ErrorCocina.ErrorDelServidor -> stringResource(R.string.cat_error_servidor)
    is ErrorCocina.SinPermiso -> error.mensajeServidor ?: stringResource(R.string.error_prohibido)
}

private val FORMATO_HORA: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** La hora de envío en la zona del dispositivo, p. ej. «20:15». */
internal fun horaLocal(instante: Instant, zona: ZoneId = ZoneId.systemDefault()): String =
    FORMATO_HORA.format(instante.atZone(zona))

/** Minutos completos que lleva esperando una comanda; nunca negativo (relojes desfasados). */
internal fun minutosDeEspera(llegada: Instant, ahora: Instant): Long =
    Duration.between(llegada, ahora).toMinutes().coerceAtLeast(0)
