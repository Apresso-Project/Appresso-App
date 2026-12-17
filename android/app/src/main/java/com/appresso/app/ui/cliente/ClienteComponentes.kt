package com.appresso.app.ui.cliente

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.ui.theme.AppressoTheme

internal enum class TabCliente(@StringRes val etiqueta: Int) {
    Inicio(R.string.cliente_tab_inicio),
    Menu(R.string.menu_titulo),
    Puntos(R.string.cliente_tab_puntos),
    Perfil(R.string.cliente_tab_perfil),
}
@Composable
internal fun BarraInferior(seleccion: TabCliente, onSeleccion: (TabCliente) -> Unit) {
    NavigationBar(containerColor = AppressoTheme.colores.superficie, tonalElevation = 0.dp) {
        TabCliente.entries.forEach { tab ->
            NavigationBarItem(
                selected = seleccion == tab,
                onClick = { onSeleccion(tab) },
                icon = { IconoCliente(tab, if (seleccion == tab) AppressoTheme.colores.primario else AppressoTheme.colores.textoSecundario) },
                label = { Text(stringResource(tab.etiqueta)) },
                colors = NavigationBarItemDefaults.colors(
                    selectedTextColor = AppressoTheme.colores.primario,
                    indicatorColor = AppressoTheme.colores.superficieSuave,
                    unselectedTextColor = AppressoTheme.colores.textoSecundario,
                ),
            )
        }
    }
}

/** Los nombres visibles de la barra proporcionan la descripción de cada icono. */
@Composable
internal fun IconoCliente(tab: TabCliente, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(24.dp)) {
        val trazo = Stroke(width = 1.7f, cap = StrokeCap.Round)
        fun linea(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(color, Offset(x1, y1), Offset(x2, y2), trazo.width, trazo.cap)
        withTransform({ scale(size.width / 24f, size.height / 24f, Offset.Zero) }) {
            when (tab) {
                TabCliente.Inicio -> {
                    linea(3f, 11f, 12f, 3f)
                    linea(12f, 3f, 21f, 11f)
                    linea(5f, 10f, 5f, 21f)
                    linea(19f, 10f, 19f, 21f)
                    linea(5f, 21f, 19f, 21f)
                    linea(10f, 21f, 10f, 15f)
                    linea(10f, 15f, 14f, 15f)
                    linea(14f, 15f, 14f, 21f)
                }

                TabCliente.Menu -> {
                    drawRoundRect(color, Offset(5f, 3f), Size(14f, 18f), style = trazo)
                    linea(9f, 8f, 15f, 8f)
                    linea(9f, 12f, 15f, 12f)
                    linea(9f, 16f, 13f, 16f)
                }

                TabCliente.Puntos -> {
                    drawCircle(color, 9f, Offset(12f, 12f), style = trazo)
                    linea(9f, 12f, 15f, 12f)
                    linea(12f, 9f, 12f, 15f)
                }

                TabCliente.Perfil -> {
                    drawCircle(color, 3.5f, Offset(12f, 7f), style = trazo)
                    drawArc(color, 180f, 180f, false, Offset(5f, 14f), Size(14f, 12f), style = trazo)
                }
            }
        }
    }
}
