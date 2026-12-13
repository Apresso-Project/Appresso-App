package com.appresso.app.push

import android.util.Log
import com.appresso.app.AppressoApp
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * Recibe los mensajes de FCM (6.3.2, RF-35).
 *
 * - FCM entrega los mensajes de solo datos a este servicio también en segundo plano.
 * - La app muestra el aviso a la cuenta destinataria y actualiza la lista abierta ([AvisosPush]).
 * - Cuando FCM cambia el token del teléfono, se vuelve a registrar con la sesión actual.
 */
class AvisosFirebaseService : FirebaseMessagingService() {

    private val contenedor get() = (application as AppressoApp).contenedor

    override fun onNewToken(token: String) {
        contenedor.registrarDispositivo(token)
    }

    override fun onMessageReceived(mensaje: RemoteMessage) {
        val aviso = AvisoSolicitudRetiro.desde(mensaje.data) ?: return
        // FCM llama en un hilo de trabajo. Comprobar la sesión y publicar en el hilo principal
        // evita que un cierre de sesión desde la interfaz se intercale entre ambas acciones.
        runBlocking(Dispatchers.Main.immediate) {
            if (!aviso.correspondeA(contenedor.almacenSesion.sesion.value)) return@runBlocking
            if (NotificacionesRetiro.mostrar(this@AvisosFirebaseService, aviso)) {
                Log.i(ETIQUETA_MEDICION, "Aviso de la solicitud ${aviso.solicitudId} publicado en ${System.currentTimeMillis()} ms UTC")
            }
            contenedor.avisos.llego(aviso)
        }
    }

    companion object {
        /** `adb logcat -s MedicionPush` (ver docs/medicion-push.md). */
        const val ETIQUETA_MEDICION = "MedicionPush"
    }
}
