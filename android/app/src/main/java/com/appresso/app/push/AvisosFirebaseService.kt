package com.appresso.app.push

import android.util.Log
import com.appresso.app.AppressoApp
import com.appresso.app.R
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Recibe los mensajes de FCM (6.3.2, RF-35).
 *
 * - Con la app **cerrada o en segundo plano**, Android muestra solo la notificación del backend y este
 *   servicio no se llama.
 * - Con la app **abierta**, FCM entrega el mensaje aquí: se muestra la notificación igual y la lista
 *   de solicitudes abierta se actualiza sola ([AvisosPush]).
 * - Cuando FCM cambia el token del teléfono, se vuelve a registrar con la sesión actual.
 */
class AvisosFirebaseService : FirebaseMessagingService() {

    private val contenedor get() = (application as AppressoApp).contenedor

    override fun onNewToken(token: String) {
        contenedor.registrarDispositivo(token)
    }

    override fun onMessageReceived(mensaje: RemoteMessage) {
        val aviso = AvisoSolicitudRetiro.desde(mensaje.data) ?: return
        aviso.enviadoEn?.let { enviado ->
            // Medición de SCRUM-171: depende de que los relojes del servidor y del teléfono coincidan.
            Log.i(ETIQUETA_MEDICION, "Aviso de la solicitud ${aviso.solicitudId} recibido ${System.currentTimeMillis() - enviado} ms después de enviarlo")
        }
        val titulo = mensaje.notification?.title ?: getString(R.string.push_titulo_solicitud)
        val cuerpo = mensaje.notification?.body ?: getString(R.string.push_cuerpo_solicitud, aviso.cajero, aviso.motivo)
        NotificacionesRetiro.mostrar(this, aviso, titulo, cuerpo)
        contenedor.avisos.llego(aviso)
    }

    companion object {
        /** `adb logcat -s MedicionPush` (ver docs/medicion-push.md). */
        const val ETIQUETA_MEDICION = "MedicionPush"
    }
}
