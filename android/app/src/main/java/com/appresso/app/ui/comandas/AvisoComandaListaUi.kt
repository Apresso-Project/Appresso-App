package com.appresso.app.ui.comandas

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.data.comandas.ComandaResumen
import com.appresso.app.ui.theme.AppressoTheme

/**
 * Franja «Comanda lista · Mesa N» del mesero (5.2.1, SCRUM-150). Se queda arriba, encima de cualquier
 * pantalla, **hasta que el mesero toca «Atendida»**; no se quita sola. Una fila por comanda lista, con
 * un máximo de alto para no tapar la pantalla (el resto se desplaza). El texto va siempre escrito (el
 * color solo acompaña, RNF-17) y se anuncia a los lectores de pantalla.
 *
 * Sin avisos no dibuja nada. Respeta la barra de estado del teléfono.
 */
@Composable
fun BannerComandasListas(
    avisos: List<ComandaResumen>,
    desactualizado: Boolean,
    onAtender: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (avisos.isEmpty()) return
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .background(AppressoTheme.colores.listo)
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .heightIn(max = 220.dp)
            .verticalScroll(rememberScrollState())
            .semantics { liveRegion = LiveRegionMode.Assertive },
    ) {
        avisos.forEach { comanda ->
            val descripcion = stringResource(R.string.aviso_lista_atender_desc, comanda.mesaNombre)
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.aviso_lista_texto, comanda.mesaNombre),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = AppressoTheme.colores.sobreColor,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = { onAtender(comanda.id) },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.5.dp, AppressoTheme.colores.sobreColor),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AppressoTheme.colores.sobreColor),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = descripcion },
                ) { Text(stringResource(R.string.aviso_lista_atendida)) }
            }
        }
        if (desactualizado) {
            Text(
                text = stringResource(R.string.aviso_lista_desactualizado),
                style = MaterialTheme.typography.bodyMedium,
                color = AppressoTheme.colores.sobreColor,
            )
        }
    }
}
