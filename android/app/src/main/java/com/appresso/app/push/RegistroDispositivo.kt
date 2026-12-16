package com.appresso.app.push

import com.appresso.app.data.remote.DispositivoBody
import com.appresso.app.data.remote.DispositivosApi
import com.google.firebase.messaging.FirebaseMessaging
import java.io.IOException
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Asocia el token FCM de este teléfono a la cuenta que inició sesión (6.3.2, RF-35), para que el
 * backend le envíe sus avisos. Nunca lanza: si falla, la app sigue igual y se reintenta en el próximo
 * inicio de sesión o cuando FCM entregue un token nuevo.
 *
 * @param firebaseActivo false si Firebase no está configurado: entonces no se hace nada
 * @param tokenFcm el token de este teléfono; reemplazable en las pruebas
 */
class RegistroDispositivo(
    private val api: DispositivosApi,
    private val firebaseActivo: () -> Boolean,
    private val tokenFcm: suspend () -> String? = ::tokenDeFirebase,
) {

    /** Lo llama la app al iniciar sesión y cuando FCM entrega un token nuevo. */
    suspend fun registrar(tokenSesion: String, token: String? = null): Boolean =
        enviar(tokenSesion, token) { cuerpo, autorizacion -> api.registrar(cuerpo, autorizacion).isSuccessful }

    /** Al cerrar sesión, con el token de la sesión que se cierra. */
    suspend fun darDeBaja(tokenSesion: String): Boolean =
        enviar(tokenSesion, null) { cuerpo, autorizacion -> api.darDeBaja(cuerpo, autorizacion).isSuccessful }

    private suspend fun enviar(
        tokenSesion: String,
        token: String?,
        llamada: suspend (DispositivoBody, String) -> Boolean,
    ): Boolean {
        if (!firebaseActivo()) return false
        val dispositivo = token ?: tokenFcm() ?: return false
        return try {
            llamada(DispositivoBody(dispositivo), "Bearer $tokenSesion")
        } catch (e: IOException) {
            false
        }
    }
}

/** El token FCM actual de este teléfono, o null si Firebase no pudo darlo. */
suspend fun tokenDeFirebase(): String? = suspendCancellableCoroutine { continuacion ->
    FirebaseMessaging.getInstance().token.addOnCompleteListener { tarea ->
        continuacion.resume(if (tarea.isSuccessful) tarea.result else null)
    }
}
