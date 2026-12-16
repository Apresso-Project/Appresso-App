package com.appresso.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.appresso.app.push.NotificacionesRetiro
import com.appresso.app.ui.AppressoRaiz
import com.appresso.app.ui.theme.AppressoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Barra de estado sobre fondo espresso (íconos claros) y barra inferior sobre crema (íconos oscuros).
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        val contenedor = (application as AppressoApp).contenedor
        // Se abrió tocando una notificación (6.3.2): la raíz abre la sección que corresponde.
        if (savedInstanceState == null) contenedor.avisos.abrir(intent.getStringExtra(NotificacionesRetiro.EXTRA_TIPO))
        setContent {
            AppressoTheme {
                AppressoRaiz(contenedor)
            }
        }
    }

    /** La app ya estaba abierta y se tocó una notificación. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        (application as AppressoApp).contenedor.avisos.abrir(intent.getStringExtra(NotificacionesRetiro.EXTRA_TIPO))
    }
}
