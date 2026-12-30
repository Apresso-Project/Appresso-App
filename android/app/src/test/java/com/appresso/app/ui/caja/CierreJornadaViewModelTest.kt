package com.appresso.app.ui.caja

import com.appresso.app.data.caja.CierreJornada
import com.appresso.app.data.caja.CierreJornadaRepository
import com.appresso.app.data.caja.ResumenJornada
import com.appresso.app.data.caja.TotalesMedio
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Cierre de jornada en la app (6.5.1, SCRUM-183): confirmación, cancelación y efectivo insuficiente. */
@OptIn(ExperimentalCoroutinesApi::class)
class CierreJornadaViewModelTest {

    private val repo = RepositorioFalso()

    @Before
    fun iniciar() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun detener() = Dispatchers.resetMain()

    private fun vm(puedeRetirar: Boolean = true) = CierreJornadaViewModel(repo, puedeRetirar)

    private val CierreJornadaViewModel.e get() = estado.value

    private fun CierreJornadaViewModel.llenar(base: String, retiro: String = "") = apply {
        onBaseChange(base)
        onRetiroChange(retiro)
    }

    // ------------------------------------------------------------ carga

    @Test
    fun `al abrir muestra los totales que calcula el servidor`() {
        val v = vm()
        assertEquals(CargaJornada.Abierta(RESUMEN), v.e.carga)
    }

    @Test
    fun `sin jornada abierta o sin conexion lo indica`() {
        repo.actual = ResultadoCatalogo.Exito(null)
        assertEquals(CargaJornada.SinJornada, vm().e.carga)

        repo.actual = ResultadoCatalogo.SinConexion
        assertEquals(CargaJornada.NoDisponible, vm().e.carga)
    }

    // ------------------------------------------------------------ confirmación

    @Test
    fun `cerrar pide confirmacion antes de enviar y muestra lo que quedara en caja`() {
        val v = vm().llenar(base = "50000", retiro = "300000")

        v.cerrar()

        assertEquals(
            ConfirmacionCierre(BigDecimal("50000"), BigDecimal("300000"), BigDecimal("50000")),
            v.e.porConfirmar,
        )
        assertTrue("No se envía nada hasta confirmar", repo.cierres.isEmpty())
    }

    @Test
    fun `al confirmar envia la jornada la base y el retiro y muestra el informe`() {
        val v = vm().llenar(base = "50000,5", retiro = "100000")
        v.cerrar()

        v.confirmar()

        assertEquals(listOf(Triple(7L, BigDecimal("50000.5"), BigDecimal("100000"))), repo.cierres)
        assertEquals(CIERRE, v.e.cerrado)
        assertNull(v.e.porConfirmar)
        assertTrue(!v.e.editable)
    }

    @Test
    fun `una doble pulsacion al confirmar envia un solo cierre`() {
        val pendiente = CompletableDeferred<ResultadoCatalogo<CierreJornada>>()
        repo.respuestaCierre = { pendiente.await() }
        val v = vm().llenar(base = "50000")
        v.cerrar()

        v.confirmar()
        v.confirmar()
        v.cerrar()
        v.confirmar()
        pendiente.complete(ResultadoCatalogo.Exito(CIERRE))

        assertEquals(1, repo.cierres.size)
        assertEquals(CIERRE, v.e.cerrado)
    }

    // ------------------------------------------------------------ cancelación

    @Test
    fun `cancelar la confirmacion no envia nada y conserva los datos`() {
        val v = vm().llenar(base = "50000", retiro = "1000")
        v.cerrar()

        v.cancelarConfirmacion()

        assertNull(v.e.porConfirmar)
        assertTrue(repo.cierres.isEmpty())
        assertEquals("50000", v.e.base)
        assertEquals("1000", v.e.retiro)
        assertNull(v.e.cerrado)
        // Confirmar después de cancelar tampoco envía: hay que volver a pedir el cierre.
        v.confirmar()
        assertTrue(repo.cierres.isEmpty())
    }

    // ------------------------------------------------------------ efectivo insuficiente

    @Test
    fun `la base mas el retiro no pueden superar el efectivo disponible`() {
        val v = vm().llenar(base = "50000", retiro = "300000.01")

        v.cerrar()

        assertEquals(
            mapOf(
                CampoCierre.BASE to ErrorCampoCierre.SuperaDisponible,
                CampoCierre.RETIRO to ErrorCampoCierre.SuperaDisponible,
            ),
            v.e.errores,
        )
        assertNull(v.e.porConfirmar)
        assertTrue(repo.cierres.isEmpty())

        // Exactamente todo el efectivo sí se puede: en caja queda solo la base.
        v.onRetiroChange("300000")
        assertTrue("Corregir un campo borra el error de los dos", v.e.errores.isEmpty())
        v.cerrar()
        assertEquals(BigDecimal("50000"), v.e.porConfirmar?.quedaEnCaja)
    }

    @Test
    fun `si el servidor rechaza por efectivo insuficiente marca los campos y recarga los totales`() {
        repo.respuestaCierre = {
            ResultadoCatalogo.Conflicto(
                "La base y el retiro suman más que el efectivo disponible en caja.",
                mapOf(
                    "baseSiguienteJornada" to "Supera el disponible",
                    "retiroExcedente" to "Supera el disponible",
                ),
            )
        }
        val v = vm().llenar(base = "50000", retiro = "100000")
        v.cerrar()
        val consultasAntes = repo.consultas

        v.confirmar()

        assertEquals(
            mapOf(
                CampoCierre.BASE to ErrorCampoCierre.Servidor("Supera el disponible"),
                CampoCierre.RETIRO to ErrorCampoCierre.Servidor("Supera el disponible"),
            ),
            v.e.errores,
        )
        assertNull(v.e.cerrado)
        assertEquals(consultasAntes + 1, repo.consultas)
    }

    // ------------------------------------------------------------ rol, validación y errores

    @Test
    fun `el cajero no envia retiro aunque haya escrito uno`() {
        val v = vm(puedeRetirar = false).llenar(base = "50000", retiro = "999999999")

        v.cerrar()
        v.confirmar()

        assertEquals(listOf(Triple(7L, BigDecimal("50000"), null)), repo.cierres)
    }

    @Test
    fun `la base es obligatoria y los valores invalidos o negativos se marcan en su campo`() {
        val v = vm()
        v.llenar(base = " ")
        v.cerrar()
        assertEquals(mapOf(CampoCierre.BASE to ErrorCampoCierre.Obligatorio), v.e.errores)

        v.llenar(base = "50.000", retiro = "-1")
        v.cerrar()
        assertEquals(
            mapOf(
                CampoCierre.BASE to ErrorCampoCierre.ValorInvalido,
                CampoCierre.RETIRO to ErrorCampoCierre.Negativo,
            ),
            v.e.errores,
        )
        assertTrue(repo.cierres.isEmpty())

        // Una base de cero y sin retiro es válida.
        v.llenar(base = "0")
        v.cerrar()
        assertEquals(ConfirmacionCierre(BigDecimal("0"), BigDecimal.ZERO, BigDecimal("350000")), v.e.porConfirmar)
    }

    @Test
    fun `si ya la cerro otra persona muestra el mensaje y recarga`() {
        repo.respuestaCierre = { ResultadoCatalogo.Conflicto("Esta jornada ya fue cerrada.", emptyMap()) }
        val v = vm().llenar(base = "50000")
        v.cerrar()
        repo.actual = ResultadoCatalogo.Exito(null)

        v.confirmar()

        assertEquals(ErrorCierre.Rechazado("Esta jornada ya fue cerrada."), v.e.error)
        assertEquals(CargaJornada.SinJornada, v.e.carga)
    }

    @Test
    fun `sin conexion se puede reintentar con los mismos datos`() {
        repo.respuestaCierre = { ResultadoCatalogo.SinConexion }
        val v = vm().llenar(base = "50000")
        v.cerrar()
        v.confirmar()
        assertEquals(ErrorCierre.SinConexion, v.e.error)
        assertTrue(v.e.editable)

        repo.respuestaCierre = { ResultadoCatalogo.Exito(CIERRE) }
        v.cerrar()
        v.confirmar()

        assertEquals(2, repo.cierres.size)
        assertEquals(CIERRE, v.e.cerrado)
    }

    private class RepositorioFalso : CierreJornadaRepository {
        var actual: ResultadoCatalogo<ResumenJornada?> = ResultadoCatalogo.Exito(RESUMEN)
        var respuestaCierre: suspend () -> ResultadoCatalogo<CierreJornada> = { ResultadoCatalogo.Exito(CIERRE) }
        var consultas = 0
        val cierres = mutableListOf<Triple<Long, BigDecimal, BigDecimal?>>()

        override suspend fun jornadaActual(): ResultadoCatalogo<ResumenJornada?> {
            consultas++
            return actual
        }

        override suspend fun cerrar(jornadaId: Long, base: BigDecimal, retiro: BigDecimal?): ResultadoCatalogo<CierreJornada> {
            cierres += Triple(jornadaId, base, retiro)
            return respuestaCierre()
        }
    }

    private companion object {
        val RESUMEN = ResumenJornada(
            jornadaId = 7,
            fechaApertura = Instant.parse("2026-12-14T12:00:00Z"),
            abiertaPor = "Ana",
            efectivo = TotalesMedio(BigDecimal("50000"), BigDecimal("320000"), BigDecimal("20000"), BigDecimal("350000")),
            transferencias = TotalesMedio(BigDecimal.ZERO, BigDecimal("145000"), BigDecimal.ZERO, BigDecimal("145000")),
            efectivoDisponible = BigDecimal("350000"),
        )
        val CIERRE = CierreJornada(
            jornadaId = 7,
            fechaCierre = Instant.parse("2026-12-15T03:00:00Z"),
            cerradaPor = "Ana",
            efectivo = RESUMEN.efectivo,
            transferencias = RESUMEN.transferencias,
            base = BigDecimal("50000"),
            retiro = BigDecimal.ZERO,
            excedenteEnCaja = BigDecimal("300000"),
        )
    }
}
