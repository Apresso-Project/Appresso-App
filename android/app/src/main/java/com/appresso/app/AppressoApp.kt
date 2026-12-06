package com.appresso.app

import android.app.Application
import com.appresso.app.data.auth.AlmacenSesionKeystore
import com.appresso.app.data.auth.CifradorSesion
import com.appresso.app.data.caja.AlmacenMovimientosCaja
import com.appresso.app.push.ConfiguracionFirebase
import com.appresso.app.push.NotificacionesRetiro

class AppressoApp : Application() {

    /** La URL del backend sale de `BuildConfig.API_BASE_URL` (ver android/README.md). */
    val contenedor: ContenedorApp by lazy {
        ContenedorApp(
            BuildConfig.API_BASE_URL,
            AlmacenSesionKeystore.crear(this),
            AlmacenMovimientosCaja(
                noBackupFilesDir.toPath().resolve("caja-pendiente"),
                CifradorSesion(CifradorSesion::claveDelKeystore),
                BuildConfig.API_BASE_URL,
            ),
            firebaseActivo = { ConfiguracionFirebase.iniciar(this) },
        )
    }

    override fun onCreate() {
        super.onCreate()
        // Antes de que FCM entregue un mensaje: si la app se abrió por una notificación, ya está listo.
        ConfiguracionFirebase.iniciar(this)
        NotificacionesRetiro.crearCanal(this)
    }
}
