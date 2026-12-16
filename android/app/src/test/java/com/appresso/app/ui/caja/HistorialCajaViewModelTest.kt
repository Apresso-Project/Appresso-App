package com.appresso.app.ui.caja

import com.appresso.app.data.caja.CajaRepository
import com.appresso.app.data.caja.MedioCaja
import com.appresso.app.data.caja.MovimientoCaja
import com.appresso.app.data.caja.MovimientoHistorial
import com.appresso.app.data.caja.PaginaHistorial
import com.appresso.app.data.caja.TipoMovimientoCaja
import com.appresso.app.data.catalogo.ResultadoCatalogo
import java.math.BigDecimal
import java.time.Instant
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

/** Historial de caja por páginas y su detalle (6.3.2, SCRUM-169). */
@OptIn(ExperimentalCoroutinesApi::class)
class HistorialCajaViewModelTest {

    private val repo = RepositorioFalso()

    @Before
    fun iniciar() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun detener() = Dispatchers.resetMain()

    private fun movimiento(id: Long) = MovimientoHistorial(
        id, TipoMovimientoCaja.RETIRO, MedioCaja.EFECTIVO, BigDecimal("1000"), "Hielo",
        Instant.parse("2026-12-06T19:30:00Z"), "Carlos", "Laura", solicitudRetiroId = id,
    )

    @Test
    fun `carga la primera pagina y despues agrega la siguiente sin repetir`() {
        repo.paginas[0] = ResultadoCatalogo.Exito(PaginaHistorial(listOf(movimiento(5), movimiento(4)), hayMas = true))
        // Entretanto entró un movimiento nuevo: el 4 se corre a la página siguiente.
        repo.paginas[1] = ResultadoCatalogo.Exito(PaginaHistorial(listOf(movimiento(4), movimiento(3)), hayMas = false))
        val v = HistorialCajaViewModel(repo)

        v.cargar()
        assertEquals(listOf(5L, 4L), v.estado.value.movimientos.map { it.id })
        assertTrue(v.estado.value.hayMas)

        v.cargarMas()
        assertEquals(listOf(5L, 4L, 3L), v.estado.value.movimientos.map { it.id })
        assertFalse(v.estado.value.hayMas)
        assertEquals(listOf(0, 1), repo.pedidas)

        v.cargarMas()
        assertEquals(listOf(0, 1), repo.pedidas)
    }

    @Test
    fun `si falla se puede reintentar sin perder lo que ya se ve`() {
        repo.paginas[0] = ResultadoCatalogo.Exito(PaginaHistorial(listOf(movimiento(5)), hayMas = true))
        repo.paginas[1] = ResultadoCatalogo.SinConexion
        val v = HistorialCajaViewModel(repo)
        v.cargar()

        v.cargarMas()

        assertTrue(v.estado.value.error)
        assertEquals(listOf(5L), v.estado.value.movimientos.map { it.id })
        repo.paginas[1] = ResultadoCatalogo.Exito(PaginaHistorial(listOf(movimiento(4)), hayMas = false))
        v.cargarMas()
        assertFalse(v.estado.value.error)
        assertEquals(listOf(5L, 4L), v.estado.value.movimientos.map { it.id })
    }

    @Test
    fun `tocar un movimiento muestra su detalle`() {
        repo.paginas[0] = ResultadoCatalogo.Exito(PaginaHistorial(listOf(movimiento(5)), hayMas = false))
        val v = HistorialCajaViewModel(repo)
        v.cargar()

        v.seleccionar(movimiento(5))
        assertEquals("Laura", v.estado.value.seleccionado?.autorizadoPor)
        v.cerrarDetalle()
        assertNull(v.estado.value.seleccionado)
    }

    private class RepositorioFalso : CajaRepository {
        val paginas = mutableMapOf<Int, ResultadoCatalogo<PaginaHistorial>>()
        val pedidas = mutableListOf<Int>()

        override suspend fun historial(pagina: Int): ResultadoCatalogo<PaginaHistorial> {
            pedidas += pagina
            return paginas.getValue(pagina)
        }

        override suspend fun saldoEfectivo(): ResultadoCatalogo<BigDecimal> = error("No se usa")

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
    }
}
