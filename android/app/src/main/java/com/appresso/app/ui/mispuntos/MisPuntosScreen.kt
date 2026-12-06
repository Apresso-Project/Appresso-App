package com.appresso.app.ui.mispuntos

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.appresso.app.R
import com.appresso.app.data.clientes.Cliente
import com.appresso.app.ui.PantallaProvisional
import com.appresso.app.ui.theme.Caramel
import com.appresso.app.ui.theme.Cream
import com.appresso.app.ui.theme.Error
import com.appresso.app.ui.theme.Espresso
import com.appresso.app.ui.theme.Ink
import com.appresso.app.ui.theme.Muted
import com.appresso.app.ui.theme.White

/** "Mis puntos de fidelidad" del cliente (7.2.2). Solo dibuja: el estado es de [MisPuntosViewModel]. */
@Composable
fun MisPuntosScreen(
    estado: MisPuntosUiState,
    error: String?,
    onActualizar: () -> Unit,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PantallaProvisional(titulo = stringResource(R.string.mis_puntos_titulo), modifier = modifier) {
        val cliente = estado.cliente
        when {
            cliente != null -> TarjetaSaldo(cliente, estado.sinPedidosPagados)
            estado.cargando -> {
                val descripcion = stringResource(R.string.mis_puntos_cargando)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(
                        color = Caramel,
                        modifier = Modifier
                            .size(48.dp)
                            .semantics { contentDescription = descripcion },
                    )
                }
            }
        }

        error?.let { Aviso(it) }

        Spacer(Modifier.weight(1f))

        Button(
            onClick = onActualizar,
            enabled = !estado.cargando,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Espresso, contentColor = Cream),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp),
        ) {
            Text(
                stringResource(if (estado.cargando) R.string.mis_puntos_actualizando else R.string.mis_puntos_actualizar),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        OutlinedButton(
            onClick = onVolver,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.5.dp, Espresso),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = White, contentColor = Espresso),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            Text(stringResource(R.string.seccion_volver), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun TarjetaSaldo(cliente: Cliente, sinPedidosPagados: Boolean) {
    val forma = RoundedCornerShape(20.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(Espresso)
            .padding(horizontal = 20.dp, vertical = 28.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(
            stringResource(R.string.mis_puntos_hola, cliente.nombre),
            style = MaterialTheme.typography.titleMedium,
            color = Cream,
        )
        Text(
            text = cliente.puntos.toString(),
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 72.sp),
            color = Caramel,
        )
        Text(
            pluralStringResource(R.plurals.mis_puntos_unidad, cliente.puntos),
            style = MaterialTheme.typography.titleMedium,
            color = Cream,
        )
    }

    // Mensaje motivacional si aún no tiene pedidos pagados (7.2.2); si no, cuántos lleva.
    Text(
        text = if (sinPedidosPagados) {
            stringResource(R.string.mis_puntos_motivacion)
        } else {
            pluralStringResource(R.plurals.mis_puntos_pedidos, cliente.pedidosPagados.toInt(), cliente.pedidosPagados.toInt())
        },
        style = MaterialTheme.typography.bodyLarge,
        color = Ink,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(White)
            .padding(16.dp),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Text(
            stringResource(R.string.mis_puntos_como_funciona),
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Aviso(texto: String) {
    Text(
        text = texto,
        color = Ink,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(White)
            .border(1.5.dp, Error, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}
