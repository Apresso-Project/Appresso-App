package com.appresso.app.ui.cliente

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview

/**
 * Contenedor del rol Cliente: barra inferior + cambio entre Inicio y Menú.
 * Hoy usa DatosDemo; cuando conectes el backend, pasa aquí los datos del ViewModel.
 */
@Composable
fun ClienteApp(
    modifier: Modifier = Modifier,
    /** Contenido de la pestaña Perfil (en la app: las opciones del cliente y cerrar sesión). */
    perfil: (@Composable (Modifier) -> Unit)? = null,
) {
    var tab by rememberSaveable { mutableStateOf(TabCliente.Inicio) }
    var categoriaId by rememberSaveable { mutableStateOf<String?>(null) }

    BackHandler(enabled = tab != TabCliente.Inicio) { tab = TabCliente.Inicio }

    Scaffold(
        modifier = modifier,
        containerColor = AppressoColores.Cream,
        bottomBar = {
            BarraInferior(seleccion = tab) { nuevo ->
                if (nuevo == TabCliente.Menu) categoriaId = null
                tab = nuevo
            }
        },
    ) { padding ->
        val contenido = Modifier.padding(padding)
        when (tab) {
            TabCliente.Inicio -> ClienteInicioScreen(
                nombreCliente = DatosDemo.nombreCliente,
                puntos = DatosDemo.puntosCliente,
                categorias = DatosDemo.categorias,
                productos = DatosDemo.productos,
                promociones = DatosDemo.promociones,
                recompensas = DatosDemo.recompensas,
                onCategoriaClick = { categoria ->
                    categoriaId = categoria.id
                    tab = TabCliente.Menu
                },
                onVerRecompensas = { tab = TabCliente.Puntos },
                modifier = contenido,
            )

            TabCliente.Menu -> MenuCategoriaScreen(
                categoriaInicialId = categoriaId,
                categorias = DatosDemo.categorias,
                productos = DatosDemo.productos,
                onVolver = { tab = TabCliente.Inicio },
                modifier = contenido,
            )

            TabCliente.Perfil -> perfil?.invoke(contenido) ?: PantallaPendiente(tab.etiqueta, contenido)

            TabCliente.Puntos -> PantallaPendiente(tab.etiqueta, contenido)
        }
    }
}

@Composable
private fun PantallaPendiente(nombre: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AppressoColores.Cream),
        contentAlignment = Alignment.Center,
    ) {
        Text("$nombre: próximamente", color = AppressoColores.Muted, fontFamily = AppressoFuentes.Cuerpo)
    }
}

@Preview(name = "Cliente · App completa", widthDp = 360, heightDp = 800, showBackground = true)
@Composable
private fun PreviewClienteApp() {
    ClienteApp()
}
