package com.appresso.app.push

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Lectura de los datos del aviso push de solicitud de retiro (6.3.2, SCRUM-169). */
class AvisoSolicitudRetiroTest {

    private val datos = mapOf(
        "tipo" to "SOLICITUD_RETIRO",
        "solicitudId" to "7",
        "cajero" to "Carlos",
        "valor" to "20000.50",
        "motivo" to "Compra de hielo",
        "fechaSolicitud" to "2026-12-06T19:30:00Z",
        "enviadoEn" to "1796592600000",
    )

    @Test
    fun `lee el cajero el valor y el motivo que envia el backend`() {
        assertEquals(
            AvisoSolicitudRetiro(7, "Carlos", BigDecimal("20000.50"), "Compra de hielo", 1796592600000),
            AvisoSolicitudRetiro.desde(datos),
        )
    }

    @Test
    fun `sin la marca de envio igual se entiende`() {
        assertNull(AvisoSolicitudRetiro.desde(datos - "enviadoEn")?.enviadoEn)
        assertEquals(7L, AvisoSolicitudRetiro.desde(datos - "enviadoEn")?.solicitudId)
    }

    @Test
    fun `otro tipo de aviso o datos incompletos no son una solicitud de retiro`() {
        assertNull(AvisoSolicitudRetiro.desde(datos + ("tipo" to "OTRO")))
        assertNull(AvisoSolicitudRetiro.desde(datos - "cajero"))
        assertNull(AvisoSolicitudRetiro.desde(datos + ("valor" to "veinte mil")))
        assertNull(AvisoSolicitudRetiro.desde(emptyMap()))
    }

    @Test
    fun `tocar un aviso pide abrir su seccion una vez`() {
        val avisos = AvisosPush()
        avisos.abrir(null)
        assertNull(avisos.seccionPedida.value)

        avisos.abrir(AvisoSolicitudRetiro.TIPO)
        assertEquals(AvisoSolicitudRetiro.TIPO, avisos.seccionPedida.value)
        avisos.atendida()
        assertNull(avisos.seccionPedida.value)
    }
}
