package com.appresso.app.tiemporeal

import com.google.gson.JsonObject
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CambiosCocinaTest {

    private val ahora = Instant.parse("2026-11-22T20:15:03.900Z")
    private val reloj = { ahora }

    private fun evento(tipo: String, fecha: String = "2026-11-22T20:15:03.412Z") =
        EventoTiempoReal("id-$tipo", 1, tipo, fecha, JsonObject())

    @Test
    fun `el aviso de comanda lista solo escucha cambios de estado y cancelaciones`() = runBlocking {
        val eventos = flowOf(
            evento("COMANDA_CREADA"),
            evento("COMANDA_ESTADO_CAMBIADO"),
            evento("COMANDA_MODIFICADA"),
            evento("PRODUCTO_ACTUALIZADO"),
            evento("COMANDA_CANCELADA"),
        )

        assertEquals(
            listOf("COMANDA_ESTADO_CAMBIADO", "COMANDA_CANCELADA"),
            eventos.cambiosDeAvisoLista(reloj).toList().map { it.tipo },
        )
    }

    @Test
    fun `solo pasan los cambios de estado, las modificaciones y las cancelaciones`() = runBlocking {
        val eventos = flowOf(
            evento("COMANDA_CREADA"),
            evento("COMANDA_ESTADO_CAMBIADO"),
            evento("PRODUCTO_ACTUALIZADO"),
            evento("COMANDA_MODIFICADA"),
            evento("EXISTENCIAS_ACTUALIZADAS"),
            evento("COMANDA_CANCELADA"),
        )

        assertEquals(
            listOf("COMANDA_ESTADO_CAMBIADO", "COMANDA_MODIFICADA", "COMANDA_CANCELADA"),
            eventos.cambiosDeCocina(reloj).toList().map { it.tipo },
        )
    }

    @Test
    fun `el cambio lleva la hora en que el servidor publico el evento`() = runBlocking {
        val cambio = flowOf(evento("COMANDA_ESTADO_CAMBIADO")).cambiosDeCocina(reloj).toList().single()

        assertEquals(Instant.parse("2026-11-22T20:15:03.412Z"), cambio.fechaServidor)
        assertEquals(ahora, cambio.recibidoEn)
    }

    @Test
    fun `una fecha ilegible no descarta el cambio`() = runBlocking {
        val cambio = flowOf(evento("COMANDA_MODIFICADA", fecha = "ayer")).cambiosDeCocina(reloj).toList().single()

        assertEquals("COMANDA_MODIFICADA", cambio.tipo)
        assertNull(cambio.fechaServidor)
    }

    @Test
    fun `una reconexion cuenta como cambio sin fecha`() = runBlocking {
        val cambios = flowOf("reconectado").comoResincronizacion(reloj).toList()

        assertEquals(listOf(CambioCocina(CambioCocina.RESINCRONIZACION, null, ahora)), cambios)
    }

    // ------------------------------------------------------------ respaldo sin conexión (5.1.1, SCRUM-115)

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `sin conexion en vivo relee cada 5 s y con conexion se detiene`() = runTest {
        val conexion = MutableStateFlow(InfoConexion(EstadoConexion.CONECTANDO))
        val recibidos = mutableListOf<CambioCocina>()
        val trabajo = launch { conexion.respaldoSinConexion(reloj = reloj).collect { recibidos += it } }

        advanceTimeBy(4_999); runCurrent()
        assertTrue(recibidos.isEmpty())
        advanceTimeBy(1); runCurrent()
        assertEquals(1, recibidos.size)
        assertEquals(CambioCocina(CambioCocina.RESPALDO, null, ahora), recibidos.single())

        conexion.value = InfoConexion(EstadoConexion.ESPERANDO_REINTENTO, esperaMs = 8_000)
        advanceTimeBy(10_000); runCurrent()
        assertEquals("sigue releyendo mientras reintenta", 3, recibidos.size)

        conexion.value = InfoConexion(EstadoConexion.CONECTADO)
        advanceTimeBy(60_000); runCurrent()
        assertEquals("con conexión en vivo mandan los eventos", 3, recibidos.size)

        conexion.value = InfoConexion(EstadoConexion.ESPERANDO_REINTENTO, esperaMs = 1_000)
        advanceTimeBy(5_000); runCurrent()
        assertEquals("vuelve a releer si se cae", 4, recibidos.size)
        trabajo.cancel()
    }
}
