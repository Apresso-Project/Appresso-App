package com.appresso.app.ui.comandas

import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.comandas.ComandaResumen
import com.appresso.app.data.comandas.EstadoComanda
import com.appresso.app.data.comandas.EstadoMesa
import com.appresso.app.data.comandas.Mesa
import java.math.BigDecimal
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

@OptIn(ExperimentalCoroutinesApi::class)
class ListadoComandasViewModelTest {
    private val repo = ComandasFalso()
    private val vm = ListadoComandasViewModel(repo)
    private val mesa = Mesa(3, "Mesa 3", EstadoMesa.OCUPADA)
    private val enviada = ComandaResumen(12, mesa.id, mesa.nombre, EstadoComanda.ENVIADA, BigDecimal("6500"))
    private val otraEnviada = enviada.copy(id = 11, mesaId = 4, mesaNombre = "Mesa 4")

    @Before fun iniciar() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun detener() = Dispatchers.resetMain()

    @Test
    fun `combina estado y mesa y conserva ambos al refrescar por un evento`() {
        repo.mesas = ResultadoCatalogo.Exito(listOf(mesa))
        prepararVariasComandas()

        vm.reanudar()
        vm.filtrarPorEstado(EstadoComanda.ENVIADA)
        assertEquals(listOf(enviada, otraEnviada), vm.estado.value.comandas)
        vm.filtrarPorMesa(mesa.id)
        vm.recargarComandas()

        assertEquals(
            listOf(null to null, EstadoComanda.ENVIADA to null, EstadoComanda.ENVIADA to mesa.id, EstadoComanda.ENVIADA to mesa.id),
            repo.filtrosConsultados,
        )
        assertEquals(listOf(mesa), vm.estado.value.mesas)
        assertEquals(listOf(enviada), vm.estado.value.comandas)
    }

    @Test
    fun `quitar filtros vuelve a mostrar todas las comandas con una sola consulta`() {
        prepararVariasComandas()
        vm.reanudar()
        vm.filtrarPorMesa(mesa.id)
        vm.filtrarPorEstado(EstadoComanda.ENVIADA)
        repo.filtrosConsultados.clear()

        vm.quitarFiltros()

        assertEquals(listOf(null to null), repo.filtrosConsultados)
        assertEquals(listOf(enviada, otraEnviada), vm.estado.value.comandas)
    }

    @Test
    fun `volver de detalle conserva filtros y cerrar el listado inicia una consulta nueva sin ellos`() {
        prepararVariasComandas()
        vm.reanudar()
        vm.filtrarPorMesa(mesa.id)
        vm.filtrarPorEstado(EstadoComanda.ENVIADA)

        vm.pausar()
        vm.reanudar()
        assertEquals(EstadoComanda.ENVIADA to mesa.id, repo.filtrosConsultados.last())
        assertEquals(listOf(enviada), vm.estado.value.comandas)

        vm.cerrar()
        vm.reanudar()
        assertEquals(null to null, repo.filtrosConsultados.last())
        assertEquals(listOf(enviada, otraEnviada), vm.estado.value.comandas)
    }

    @Test
    fun `un filtro nuevo descarta la respuesta anterior`() {
        val anterior = CompletableDeferred<ResultadoCatalogo<List<ComandaResumen>>>()
        repo.alListar = { estado, _ ->
            if (estado == null) anterior.await() else ResultadoCatalogo.Exito(listOf(enviada))
        }

        vm.reanudar()
        assertTrue(vm.estado.value.cargando)
        vm.filtrarPorEstado(enviada.estado)
        anterior.complete(ResultadoCatalogo.Exito(emptyList()))

        assertEquals(listOf(enviada), vm.estado.value.comandas)
        assertFalse(vm.estado.value.cargando)
    }

    @Test
    fun `ofrece reintento ante error y pausa las recargas al salir`() {
        repo.alListar = { _, _ -> ResultadoCatalogo.SinConexion }
        vm.reanudar()
        assertEquals(ErrorComanda.SinConexion, vm.estado.value.error)

        vm.pausar()
        vm.recargarComandas()
        assertEquals(1, repo.filtrosConsultados.size)
        repo.alListar = { _, _ -> ResultadoCatalogo.Exito(listOf(enviada)) }
        vm.reanudar()

        assertNull(vm.estado.value.error)
        assertEquals(listOf(enviada), vm.estado.value.comandas)
    }

    private fun prepararVariasComandas() {
        repo.alListar = { estado, mesaId ->
            ResultadoCatalogo.Exito(
                listOf(enviada, otraEnviada).filter { comanda ->
                    (estado == null || comanda.estado == estado) && (mesaId == null || comanda.mesaId == mesaId)
                },
            )
        }
    }
}
