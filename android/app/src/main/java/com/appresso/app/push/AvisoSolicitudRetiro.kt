package com.appresso.app.push

import java.math.BigDecimal

/**
 * Lo que trae una notificación push de solicitud de retiro (6.3.2, RF-35). El backend la envía con
 * título y cuerpo (Android la muestra sola si la app está cerrada) y con estos datos, que la app usa
 * cuando está abierta. Contrato en docs/api-solicitudes-retiro.md.
 */
data class AvisoSolicitudRetiro(
    val solicitudId: Long,
    val cajero: String,
    val valor: BigDecimal,
    val motivo: String,
    /** Milisegundos del reloj del servidor al enviar; para medir la demora (SCRUM-171). */
    val enviadoEn: Long?,
) {
    companion object {
        /** Valor de `datos.tipo` de estas notificaciones; también viaja como extra al tocarla. */
        const val TIPO = "SOLICITUD_RETIRO"

        /** Canal de Android de estas notificaciones (el mismo nombre que usa el backend). */
        const val CANAL = "solicitudes_retiro"

        /** null si los datos no son de una solicitud de retiro o están incompletos. */
        fun desde(datos: Map<String, String>): AvisoSolicitudRetiro? {
            if (datos["tipo"] != TIPO) return null
            return AvisoSolicitudRetiro(
                solicitudId = datos["solicitudId"]?.toLongOrNull() ?: return null,
                cajero = datos["cajero"] ?: return null,
                valor = datos["valor"]?.toBigDecimalOrNull() ?: return null,
                motivo = datos["motivo"] ?: return null,
                enviadoEn = datos["enviadoEn"]?.toLongOrNull(),
            )
        }
    }
}
