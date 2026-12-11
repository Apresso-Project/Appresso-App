package com.appresso.app

import android.app.Application
import com.appresso.app.data.auth.AlmacenSesionKeystore
import com.appresso.app.data.auth.CifradorSesion
import com.appresso.app.data.caja.AlmacenMovimientosCaja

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
            abrirQrFijo = { assets.open("qr_pago.png") },
        )
    }
}
