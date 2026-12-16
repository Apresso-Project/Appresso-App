package com.appresso.app.push

import com.appresso.app.data.auth.Rol
import com.appresso.app.data.auth.Sesion
import com.appresso.app.data.auth.TokenSesion
import java.time.Instant

/**
 * Datos para mostrar un aviso de retiro al administrador destinatario, también en segundo plano.
 */
data class AvisoSolicitudRetiro(
    val solicitudId: Long,
    val destinatarioId: Long,
    val titulo: String,
    val cuerpo: String,
) {
    fun correspondeA(sesion: Sesion?, ahora: Instant = Instant.now()): Boolean =
        sesion?.rol == Rol.ADMINISTRADOR && TokenSesion.esDeUsuarioVigente(sesion.token, destinatarioId, ahora)

    companion object {
        /** Valor de `datos.tipo` de estas notificaciones; también viaja como extra al tocarla. */
        const val TIPO = "SOLICITUD_RETIRO"

        /** Canal de Android de estas notificaciones. */
        const val CANAL = "solicitudes_retiro"

        /** null si los datos no son de una solicitud de retiro o están incompletos. */
        fun desde(datos: Map<String, String>): AvisoSolicitudRetiro? {
            if (datos["tipo"] != TIPO) return null
            return AvisoSolicitudRetiro(
                solicitudId = datos["solicitudId"]?.toLongOrNull() ?: return null,
                destinatarioId = datos["destinatarioId"]?.toLongOrNull() ?: return null,
                titulo = datos["titulo"] ?: return null,
                cuerpo = datos["cuerpo"] ?: return null,
            )
        }
    }
}
