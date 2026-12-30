package com.appresso.app

import android.app.UiModeManager
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.appresso.app.data.tema.ModoTema
import com.appresso.app.push.NotificacionesRetiro
import com.appresso.app.ui.AppressoRaiz
import com.appresso.app.ui.theme.AppressoTheme
import com.appresso.app.ui.theme.ColoresClaros
import com.appresso.app.ui.theme.ColoresOscuros

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        val contenedor = (application as AppressoApp).contenedor
        // Se abrió tocando una notificación (6.3.2): la raíz abre la sección que corresponde.
        if (savedInstanceState == null) contenedor.avisos.abrir(intent.getStringExtra(NotificacionesRetiro.EXTRA_TIPO))
        val almacenTema = contenedor.almacenTema(this)
        setContent {
            val modo by almacenTema.modo.collectAsStateWithLifecycle()
            val oscuro = modo.esOscuro(isSystemInDarkTheme())
            LaunchedEffect(modo) { avisarAlSistema(modo) }
            LaunchedEffect(oscuro) { pintarVentana(oscuro) }
            AppressoTheme(oscuro) {
                AppressoRaiz(contenedor)
            }
        }
    }

    /** La barra de estado va siempre sobre la cabecera oscura (íconos claros); la inferior, sobre el fondo del tema. */
    private fun pintarVentana(oscuro: Boolean) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = if (oscuro) SystemBarStyle.dark(Color.TRANSPARENT)
            else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        window.setBackgroundDrawable((if (oscuro) ColoresOscuros else ColoresClaros).fondo.toArgb().toDrawable())
    }

    /** Desde Android 12 el sistema recuerda el modo de la app y lo usa en la pantalla de apertura. */
    private fun avisarAlSistema(modo: ModoTema) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (modo) {
                ModoTema.SISTEMA -> UiModeManager.MODE_NIGHT_AUTO
                ModoTema.CLARO -> UiModeManager.MODE_NIGHT_NO
                ModoTema.OSCURO -> UiModeManager.MODE_NIGHT_YES
            },
        )
    }

    /** La app ya estaba abierta y se tocó una notificación. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        (application as AppressoApp).contenedor.avisos.abrir(intent.getStringExtra(NotificacionesRetiro.EXTRA_TIPO))
    }
}
