package com.appresso.app.ui.caja

import com.appresso.app.data.caja.EstadoSolicitud
import com.appresso.app.data.caja.SolicitudRetiro
import com.appresso.app.data.caja.SolicitudesRetiroRepository
import com.appresso.app.data.catalogo.ResultadoCatalogo
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Lista y decisiones de solicitudes de retiro (6.3.2, SCRUM-168). */
@OptIn(ExperimentalCoroutinesApi::class)
class SolicitudesRetiroViewModelTest {

    private val t0 = Instant.parse("2026-12-06T15:00:00Z")
    private val repo = RepositorioFalso()

    @Before
    fun iniciar() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun detener() = Dispatchers.resetMain()

    private fun solicitud(
        id: Long,
        minutos: Long,
        estado: EstadoSolicitud = EstadoSolicitud.PENDIENTE,
        valor: String = "20000",
    ) = SolicitudRetiro(
        id = id,
        valor = BigDecimal(valor),
        motivo = "Motivo $id",
        estado = estado,
        fechaSolicitud = t0.plusSeconds(minutos * 60),
        cajero = "Carlos",
        resueltaPor = if (estado == EstadoSolicitud.PENDIENTE) null else "Laura",
        fechaResolucion = if (estado == EstadoSolicitud.PENDIENTE) null else t0.plusSeconds(minutos * 60 + 30),
    )

    private fun vmCargado(vararg lista: SolicitudRetiro): SolicitudesRetiroViewModel {
        repo.listas += ResultadoCatalogo.Exito(lista.toList())
        return SolicitudesRetiroViewModel(repo).also { it.cargar() }
    }

    @Test
    fun `las pendientes van primero de la mas antigua a la mas nueva y despues las resueltas`() {
        val v = vmCargado(
            solicitud(1, 5, EstadoSolicitud.APROBADA),
            solicitud(2, 10),
            solicitud(3, 1),
            solicitud(4, 20, EstadoSolicitud.RECHAZADA),
        )

        assertEquals(listOf(3L, 2L, 4L, 1L), v.estado.value.solicitudes.map { it.id })
        assertEquals(listOf(3L, 2L), v.estado.value.pendientes.map { it.id })
        assertFalse(v.estado.value.cargando)
    }

    @Test
    fun `la consulta periodica muestra la decision sin ocultar la lista ni solapar peticiones`() {
        val pendiente = solicitud(1, 0)
        val v = vmCargado(pendiente)
        val aprobada = solicitud(1, 0, EstadoSolicitud.APROBADA)
        val espera = CompletableDeferred<Unit>()
        repo.esperaConsulta = espera
        repo.listas += ResultadoCatalogo.Exito(listOf(aprobada))

        v.recargarEnSilencio()
        v.recargarEnSilencio()

        assertEquals(2, repo.consultas)
        assertFalse(v.estado.value.cargando)
        assertEquals(listOf(pendiente), v.estado.value.solicitudes)

        espera.complete(Unit)
        assertEquals(listOf(aprobada), v.estado.value.solicitudes)
    }

    @Test
    fun `aprobar pregunta antes y despues actualiza la solicitud en la lista`() {
        val pendiente = solicitud(1, 0)
        val v = vmCargado(pendiente)

        v.pedirDecision(pendiente, aprobar = true)
        assertEquals(DecisionPorConfirmar(pendiente, true), v.estado.value.porConfirmar)
        assertTrue(repo.decisiones.isEmpty())

        val aprobada = solicitud(1, 0, EstadoSolicitud.APROBADA)
        repo.respuestas += ResultadoCatalogo.Exito(aprobada)
        v.confirmarDecision()

        assertEquals(listOf(1L to true), repo.decisiones)
        assertEquals(EstadoSolicitud.APROBADA, v.estado.value.solicitudes.single().estado)
        assertEquals(AvisoSolicitudes.Aprobada(aprobada), v.estado.value.aviso)
        assertNull(v.estado.value.porConfirmar)
        assertNull(v.estado.value.decidiendo)
    }

    @Test
    fun `cancelar la pregunta no envia nada`() {
        val pendiente = solicitud(1, 0)
        val v = vmCargado(pendiente)

        v.pedirDecision(pendiente, aprobar = false)
        v.cancelarDecision()
        v.confirmarDecision()

        assertTrue(repo.decisiones.isEmpty())
        assertNull(v.estado.value.porConfirmar)
    }

    @Test
    fun `una solicitud ya resuelta no se puede decidir`() {
        val aprobada = solicitud(1, 0, EstadoSolicitud.APROBADA)
        val v = vmCargado(aprobada)

        v.pedirDecision(aprobada, aprobar = false)

        assertNull(v.estado.value.porConfirmar)
    }

    @Test
    fun `una doble pulsacion envia una sola decision`() {
        val pendiente = solicitud(1, 0)
        val v = vmCargado(pendiente)
        val espera = CompletableDeferred<Unit>()
        repo.espera = espera
        repo.respuestas += ResultadoCatalogo.Exito(solicitud(1, 0, EstadoSolicitud.RECHAZADA))

        v.pedirDecision(pendiente, aprobar = false)
        v.confirmarDecision()
        v.pedirDecision(pendiente, aprobar = true)
        v.confirmarDecision()
        assertEquals(1L, v.estado.value.decidiendo)

        espera.complete(Unit)
        assertEquals(listOf(1L to false), repo.decisiones)
        assertTrue(v.estado.value.aviso is AvisoSolicitudes.Rechazada)
    }

    @Test
    fun `si otro administrador ya la resolvio se muestra el mensaje y se recarga la lista`() {
        val pendiente = solicitud(1, 0)
        val v = vmCargado(pendiente)
        repo.respuestas += ResultadoCatalogo.Conflicto("Esta solicitud ya fue aprobada y no se puede cambiar.", emptyMap())
        repo.listas += ResultadoCatalogo.Exito(listOf(solicitud(1, 0, EstadoSolicitud.APROBADA)))

        v.pedirDecision(pendiente, aprobar = false)
        v.confirmarDecision()

        assertEquals(
            AvisoSolicitudes.NoAplicada("Esta solicitud ya fue aprobada y no se puede cambiar."),
            v.estado.value.aviso,
        )
        assertEquals(EstadoSolicitud.APROBADA, v.estado.value.solicitudes.single().estado)
        assertEquals(2, repo.consultas)
    }

    @Test
    fun `sin conexion la decision queda incierta y la lista se vuelve a pedir`() {
        val pendiente = solicitud(1, 0)
        val v = vmCargado(pendiente)
        repo.respuestas += ResultadoCatalogo.SinConexion
        repo.listas += ResultadoCatalogo.SinConexion

        v.pedirDecision(pendiente, aprobar = true)
        v.confirmarDecision()

        assertEquals(AvisoSolicitudes.Incierta, v.estado.value.aviso)
        assertEquals(2, repo.consultas)
        // La lista anterior sigue a la vista, con el aviso de que no se pudo actualizar.
        assertTrue(v.estado.value.errorCarga)
        assertEquals(listOf(pendiente), v.estado.value.solicitudes)
    }

    @Test
    fun `si el efectivo no alcanza se muestra el mensaje del servidor`() {
        val pendiente = solicitud(1, 0, valor = "999999")
        val v = vmCargado(pendiente)
        repo.respuestas += ResultadoCatalogo.Conflicto(
            "El retiro supera el efectivo disponible en caja.",
            mapOf("valor" to "El retiro supera el efectivo disponible en caja."),
        )
        repo.listas += ResultadoCatalogo.Exito(listOf(pendiente))

        v.pedirDecision(pendiente, aprobar = true)
        v.confirmarDecision()

        assertEquals(AvisoSolicitudes.NoAplicada("El retiro supera el efectivo disponible en caja."), v.estado.value.aviso)
        assertEquals(EstadoSolicitud.PENDIENTE, v.estado.value.solicitudes.single().estado)
    }

    private class RepositorioFalso : SolicitudesRetiroRepository {
        val listas = mutableListOf<ResultadoCatalogo<List<SolicitudRetiro>>>()
        val respuestas = mutableListOf<ResultadoCatalogo<SolicitudRetiro>>()
        val decisiones = mutableListOf<Pair<Long, Boolean>>()
        var consultas = 0
        var esperaConsulta: CompletableDeferred<Unit>? = null
        var espera: CompletableDeferred<Unit>? = null

        override suspend fun listar(): ResultadoCatalogo<List<SolicitudRetiro>> {
            consultas++
            esperaConsulta?.await()
            return listas.removeAt(0)
        }

        override suspend fun decidir(id: Long, aprobar: Boolean): ResultadoCatalogo<SolicitudRetiro> {
            decisiones += id to aprobar
            espera?.await()
            return respuestas.removeAt(0)
        }
    }
}
