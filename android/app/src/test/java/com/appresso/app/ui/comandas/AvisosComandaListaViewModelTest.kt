package com.appresso.app.ui.comandas

import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.comandas.AlmacenAtendidasEnMemoria
import com.appresso.app.data.comandas.ComandaResumen
import com.appresso.app.data.comandas.EstadoComanda
import com.appresso.app.tiemporeal.CambioCocina
import com.appresso.app.tiemporeal.MedidorCocina
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** El aviso «comanda lista» del mesero (5.2.1, SCRUM-150): persiste hasta que se atiende. */
@OptIn(ExperimentalCoroutinesApi::class)
class AvisosComandaListaViewModelTest {

    private val scheduler = TestCoroutineScheduler()
    private val repo = ComandasFalso()
    private val almacen = AlmacenAtendidasEnMemoria()

    private fun lista(id: Long, mesa: String = "Mesa $id", estado: EstadoComanda = EstadoComanda.LISTA) =
        ComandaResumen(id, id, mesa, estado, BigDecimal("4500"))

    private val cambio = CambioCocina("COMANDA_ESTADO_CAMBIADO", null, Instant.parse("2026-12-03T20:00:00Z"))

    @Before
    fun iniciar() = Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))

    @After
    fun detener() = Dispatchers.resetMain()

    private fun nuevo(medidor: MedidorCocina? = null, atendidas: AlmacenAtendidasEnMemoria = almacen) =
        AvisosComandaListaViewModel(repo, atendidas, medidor)

    private fun respuesta(vararg comandas: ComandaResumen) {
        repo.alListarListas = { ResultadoCatalogo.Exito(comandas.toList()) }
    }

    @Test
    fun `al abrir pide solo las comandas en LISTA y las muestra como avisos`() {
        respuesta(lista(1), lista(2))
        val vm = nuevo()

        vm.reanudar()

        assertEquals(1, repo.consultasListas)
        assertTrue(repo.filtrosConsultados.isEmpty())
        assertEquals(listOf(1L, 2L), vm.estado.value.avisos.map { it.id })
    }

    @Test
    fun `un cambio nuevo hace aparecer el aviso sin recargar`() {
        respuesta()
        val vm = nuevo()
        vm.reanudar()
        assertTrue(vm.estado.value.avisos.isEmpty())

        respuesta(lista(5, "Mesa 5"))
        vm.alCambiar(cambio)

        assertEquals(listOf("Mesa 5"), vm.estado.value.avisos.map { it.mesaNombre })
    }

    @Test
    fun `el aviso no se quita solo ni con nuevas consultas hasta que el mesero lo atiende`() {
        respuesta(lista(5))
        val vm = nuevo()
        vm.reanudar()

        scheduler.advanceTimeBy(10 * 60_000L) // diez minutos
        vm.alCambiar(cambio)
        vm.alCambiar(cambio)
        assertEquals(listOf(5L), vm.estado.value.avisos.map { it.id })

        vm.atender(5)

        assertTrue(vm.estado.value.avisos.isEmpty())
    }

    @Test
    fun `lo atendido no vuelve aunque el servidor siga diciendo que esta lista`() {
        respuesta(lista(5), lista(6))
        val vm = nuevo()
        vm.reanudar()
        vm.atender(5)

        vm.alCambiar(cambio)

        assertEquals(listOf(6L), vm.estado.value.avisos.map { it.id })
    }

    @Test
    fun `lo atendido se recuerda al reabrir la app`() {
        respuesta(lista(5), lista(6))
        nuevo().apply { reanudar(); atender(5) }

        val reabierta = nuevo() // mismo almacén, otro ViewModel (proceso nuevo)
        reabierta.reanudar()

        assertEquals(listOf(6L), reabierta.estado.value.avisos.map { it.id })
    }

    @Test
    fun `un aviso persiste al reabrir la app si no se atendio`() {
        respuesta(lista(5))
        nuevo().reanudar()

        val reabierta = nuevo()
        reabierta.reanudar()

        assertEquals(listOf(5L), reabierta.estado.value.avisos.map { it.id })
    }

    @Test
    fun `cuando la comanda deja de estar lista el aviso desaparece y se limpia lo atendido`() {
        respuesta(lista(5))
        val vm = nuevo()
        vm.reanudar()
        vm.atender(5)
        assertEquals(setOf(5L), almacen.leer())

        respuesta() // se cobró: ya no está en LISTA
        vm.alCambiar(cambio)

        assertTrue(vm.estado.value.avisos.isEmpty())
        assertTrue(almacen.leer().isEmpty())
    }

    @Test
    fun `una comanda que ya no esta lista sale aunque no se haya atendido`() {
        respuesta(lista(5), lista(6))
        val vm = nuevo()
        vm.reanudar()

        respuesta(lista(6))
        vm.alCambiar(cambio)

        assertEquals(listOf(6L), vm.estado.value.avisos.map { it.id })
    }

    @Test
    fun `si falla la consulta se conservan los avisos, se marca atrasado y se reintenta sola`() {
        respuesta(lista(5))
        val vm = nuevo()
        vm.reanudar()

        repo.alListarListas = { ResultadoCatalogo.SinConexion }
        vm.alCambiar(cambio)
        assertEquals(listOf(5L), vm.estado.value.avisos.map { it.id })
        assertTrue(vm.estado.value.desactualizado)

        respuesta(lista(5), lista(7))
        scheduler.advanceTimeBy(ESPERA_REINTENTO_AVISOS_MS + 1)

        assertEquals(listOf(5L, 7L), vm.estado.value.avisos.map { it.id })
        assertFalse(vm.estado.value.desactualizado)
    }

    @Test
    fun `un cambio durante una consulta la repite y nunca hay dos a la vez`() {
        val primera = CompletableDeferred<ResultadoCatalogo<List<ComandaResumen>>>()
        var activas = 0
        var maximo = 0
        var llamadas = 0
        repo.alListarListas = {
            llamadas++
            activas++
            maximo = maxOf(maximo, activas)
            try {
                if (llamadas == 1) primera.await() else ResultadoCatalogo.Exito(listOf(lista(9)))
            } finally {
                activas--
            }
        }
        val vm = nuevo()
        vm.reanudar() // consulta 1 queda esperando
        vm.alCambiar(cambio) // llega durante la consulta

        primera.complete(ResultadoCatalogo.Exito(emptyList()))

        assertEquals(2, llamadas)
        assertEquals(1, maximo)
        assertEquals(listOf(9L), vm.estado.value.avisos.map { it.id })
    }

    @Test
    fun `en segundo plano los cambios no consultan`() {
        respuesta(lista(1))
        val vm = nuevo()
        vm.reanudar()
        vm.pausar()
        val consultas = repo.consultasListas

        vm.alCambiar(cambio)

        assertEquals(consultas, repo.consultasListas)
    }

    @Test
    fun `mide cada cambio hasta que el aviso esta en pantalla`() {
        respuesta()
        var ahora = Instant.parse("2026-12-03T20:00:00Z")
        val medidor = MedidorCocina(reloj = { ahora })
        val vm = nuevo(medidor)
        vm.reanudar()

        respuesta(lista(5))
        ahora = Instant.parse("2026-12-03T20:00:01Z")
        vm.alCambiar(CambioCocina("COMANDA_ESTADO_CAMBIADO", Instant.parse("2026-12-03T20:00:00.400Z"), Instant.parse("2026-12-03T20:00:00.600Z")))

        assertEquals(1, medidor.cantidad())
        assertEquals(600L, medidor.maximo())
        assertEquals(listOf(5L), vm.estado.value.avisos.map { it.id })
    }
}
