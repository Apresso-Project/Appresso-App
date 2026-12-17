package com.appresso.app.ui.cliente

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.appresso.app.data.tema.ModoTema
import com.appresso.app.permisos.Opcion
import com.appresso.app.ui.cuenta.MisDatosRoute
import com.appresso.app.ui.cuenta.MisDatosViewModel
import com.appresso.app.ui.inicio.SeccionProvisionalScreen
import com.appresso.app.ui.menu.MenuRoute
import com.appresso.app.ui.menu.MenuViewModel
import com.appresso.app.ui.mispuntos.MisPuntosViewModel
import com.appresso.app.ui.theme.AppressoTheme

@Composable
internal fun ClienteApp(
    nombre: String,
    menu: MenuViewModel,
    puntos: MisPuntosViewModel,
    misDatos: MisDatosViewModel,
    modoTema: ModoTema,
    onCambiarTema: (ModoTema) -> Unit,
    onCerrarSesion: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(TabCliente.Inicio) }
    var seccionPerfil by rememberSaveable { mutableStateOf<Opcion?>(null) }
    val estadoPuntos by puntos.estado.collectAsStateWithLifecycle()

    if (tab == TabCliente.Inicio || tab == TabCliente.Puntos) {
        LifecycleStartEffect(puntos, tab) {
            puntos.cargar()
            onStopOrDispose { }
        }
    }
    BackHandler(enabled = tab != TabCliente.Inicio && seccionPerfil != Opcion.MIS_DATOS) {
        if (seccionPerfil != null) seccionPerfil = null else tab = TabCliente.Inicio
    }

    Scaffold(
        containerColor = AppressoTheme.colores.fondo,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (seccionPerfil == null) {
                BarraInferior(seleccion = tab) { destino ->
                    if (destino == TabCliente.Menu && tab != TabCliente.Menu) menu.filtrarPorCategoria(null)
                    tab = destino
                }
            }
        },
    ) { padding ->
        val contenido = Modifier.padding(padding)
        when (tab) {
            TabCliente.Inicio -> {
                val estadoMenu by menu.estado.collectAsStateWithLifecycle()
                ClienteInicioScreen(
                    nombre = nombre,
                    estadoMenu = estadoMenu,
                    estadoPuntos = estadoPuntos,
                    onAbrirMenu = { categoriaId ->
                        menu.filtrarPorCategoria(categoriaId)
                        tab = TabCliente.Menu
                    },
                    onAbrirPuntos = { tab = TabCliente.Puntos },
                    onReintentarMenu = menu::cargar,
                    modifier = contenido,
                )
            }

            TabCliente.Menu -> MenuRoute(
                viewModel = menu,
                onVolver = { tab = TabCliente.Inicio },
                modifier = contenido,
                mostrarExistencias = false,
            )

            TabCliente.Puntos -> ClientePuntosScreen(
                estado = estadoPuntos,
                onActualizar = puntos::cargar,
                modifier = contenido,
            )

            TabCliente.Perfil -> when (seccionPerfil) {
                Opcion.MIS_DATOS -> MisDatosRoute(
                    viewModel = misDatos,
                    onVolver = { seccionPerfil = null },
                    onCerrarSesion = onCerrarSesion,
                    modifier = contenido,
                )

                Opcion.RECOMPENSAS_Y_PROMOCIONES -> SeccionProvisionalScreen(
                    opcion = Opcion.RECOMPENSAS_Y_PROMOCIONES,
                    onVolver = { seccionPerfil = null },
                    modifier = contenido,
                )

                else -> ClientePerfilScreen(
                    nombre = nombre,
                    onMisDatos = { seccionPerfil = Opcion.MIS_DATOS },
                    onRecompensas = { seccionPerfil = Opcion.RECOMPENSAS_Y_PROMOCIONES },
                    modoTema = modoTema,
                    onCambiarTema = onCambiarTema,
                    onCerrarSesion = onCerrarSesion,
                    modifier = contenido,
                )
            }
        }
    }
}
