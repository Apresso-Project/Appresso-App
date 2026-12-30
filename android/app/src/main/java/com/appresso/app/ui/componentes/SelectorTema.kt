package com.appresso.app.ui.componentes

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.data.tema.ModoTema
import com.appresso.app.ui.theme.AppressoTheme

/** Elige entre modo claro, modo oscuro o el del teléfono. */
@Composable
internal fun SelectorTema(modo: ModoTema, onCambiar: (ModoTema) -> Unit, modifier: Modifier = Modifier) {
    val colores = AppressoTheme.colores
    TarjetaSeccion(modifier) {
        Text(stringResource(R.string.tema_titulo), style = MaterialTheme.typography.titleMedium, color = colores.primario)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            ModoTema.entries.forEachIndexed { i, opcion ->
                SegmentedButton(
                    selected = opcion == modo,
                    onClick = { onCambiar(opcion) },
                    shape = SegmentedButtonDefaults.itemShape(i, ModoTema.entries.size),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = colores.primario,
                        activeContentColor = colores.sobrePrimario,
                        activeBorderColor = colores.primario,
                        inactiveContainerColor = colores.superficie,
                        inactiveContentColor = colores.texto,
                        inactiveBorderColor = colores.primario,
                    ),
                    icon = {},
                    label = { Text(stringResource(opcion.nombreVisible()), maxLines = 1) },
                )
            }
        }
    }
}

private fun ModoTema.nombreVisible(): Int = when (this) {
    ModoTema.SISTEMA -> R.string.tema_sistema
    ModoTema.CLARO -> R.string.tema_claro
    ModoTema.OSCURO -> R.string.tema_oscuro
}
