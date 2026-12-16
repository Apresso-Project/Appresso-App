package com.appresso.app.ui.caja

import com.appresso.app.data.caja.CajaRepository
import com.appresso.app.data.caja.MovimientoCaja
import com.appresso.app.data.caja.PaginaHistorial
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
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SaldoViewModelTest {

    private val consultas = mutableListOf<CompletableDeferred<ResultadoCatalogo<BigDecimal>>>()
    private val vm = SaldoViewModel(object : CajaRepository {
        override suspend fun saldoEfectivo(): ResultadoCatalogo<BigDecimal> =
            CompletableDeferred<ResultadoCatalogo<BigDecimal>>().also { consultas += it }.await()

        override suspend fun registrarIngreso(
            valor: BigDecimal,
            fecha: Instant,
            concepto: String,
            identificadorOperacion: String,
        ): ResultadoCatalogo<MovimientoCaja> = error("No se usa")

        override suspend fun registrarRetiro(
            valor: BigDecimal,
            concepto: String,
            identificadorOperacion: String,
        ): ResultadoCatalogo<MovimientoCaja> = error("No se usa")

        override suspend fun solicitarRetiro(
            valor: BigDecimal,
            motivo: String,
            identificadorOperacion: String,
        ): ResultadoCatalogo<MovimientoCaja> = error("No se usa")

        override suspend fun historial(pagina: Int): ResultadoCatalogo<PaginaHistorial> = error("No se usa")
    })

    @Before
    fun iniciar() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun detener() = Dispatchers.resetMain()

    private fun saldo(valor: String) = ResultadoCatalogo.Exito(BigDecimal(valor))

    @Test
    fun `muestra el saldo y lo actualiza al volver a cargar`() {
        vm.cargar()
        assertEquals(SaldoUiState.Cargando, vm.estado.value)
        consultas[0].complete(saldo("31000"))
        assertEquals(SaldoUiState.Disponible(BigDecimal("31000")), vm.estado.value)

        vm.cargar()
        consultas[1].complete(saldo("81000"))
        assertEquals(SaldoUiState.Disponible(BigDecimal("81000")), vm.estado.value)
    }

    @Test
    fun `una consulta vieja que responde tarde no pisa el saldo nuevo`() {
        vm.cargar()
        vm.cargar()

        consultas[1].complete(saldo("81000"))
        consultas[0].complete(saldo("31000"))

        assertEquals(SaldoUiState.Disponible(BigDecimal("81000")), vm.estado.value)
    }

    @Test
    fun `si falla no deja a la vista el saldo anterior`() {
        vm.cargar()
        consultas[0].complete(saldo("31000"))

        vm.cargar()
        consultas[1].complete(ResultadoCatalogo.SinConexion)

        assertEquals(SaldoUiState.NoDisponible, vm.estado.value)
    }
}
