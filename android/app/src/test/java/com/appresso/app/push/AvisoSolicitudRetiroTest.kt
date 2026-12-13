package com.appresso.app.push

import com.appresso.app.data.auth.Rol
import com.appresso.app.data.auth.Sesion
import java.time.Instant
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lectura de los datos del aviso push de solicitud de retiro (6.3.2, SCRUM-169). */
class AvisoSolicitudRetiroTest {

    private val datos = mapOf(
        "tipo" to "SOLICITUD_RETIRO",
        "solicitudId" to "7",
        "destinatarioId" to "3",
        "titulo" to "Solicitud de retiro",
        "cuerpo" to "Carlos pide $20.000,50. Motivo: Compra de hielo",
    )

    @Test
    fun `lee el cajero el valor y el motivo que envia el backend`() {
        assertEquals(
            AvisoSolicitudRetiro(7, 3, "Solicitud de retiro", "Carlos pide $20.000,50. Motivo: Compra de hielo"),
            AvisoSolicitudRetiro.desde(datos),
        )
    }

    @Test
    fun `solo la sesion vigente del administrador destinatario recibe el aviso`() {
        val aviso = checkNotNull(AvisoSolicitudRetiro.desde(datos))
        val ahora = Instant.ofEpochSecond(1_800_000_000)
        fun token(usuario: Long, expira: Instant): String {
            val datos = """{"sub":"$usuario","exp":${expira.epochSecond}}"""
            return "prueba.${Base64.getUrlEncoder().withoutPadding().encodeToString(datos.encodeToByteArray())}.firma"
        }
        val sesion = Sesion(token(3, ahora.plusSeconds(60)), Rol.ADMINISTRADOR, "Admin")
        assertTrue(aviso.correspondeA(sesion, ahora))
        assertFalse(aviso.correspondeA(null, ahora))
        assertFalse(aviso.correspondeA(sesion.copy(rol = Rol.CAJERO), ahora))
        assertFalse(aviso.correspondeA(sesion.copy(token = token(4, ahora.plusSeconds(60))), ahora))
        assertFalse(aviso.correspondeA(sesion.copy(token = token(3, ahora)), ahora))
        assertFalse(aviso.correspondeA(sesion.copy(token = "ilegible"), ahora))
    }

    @Test
    fun `otro tipo de aviso o datos incompletos no son una solicitud de retiro`() {
        assertNull(AvisoSolicitudRetiro.desde(datos + ("tipo" to "OTRO")))
        assertNull(AvisoSolicitudRetiro.desde(datos - "cuerpo"))
        assertNull(AvisoSolicitudRetiro.desde(datos + ("destinatarioId" to "cuenta-3")))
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
