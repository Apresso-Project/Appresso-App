package com.appresso.app.ui.caja

import androidx.lifecycle.SavedStateHandle
import com.appresso.app.data.caja.CajaRepository
import com.appresso.app.data.caja.IntentoMovimiento
import com.appresso.app.data.caja.MovimientoCaja
import com.appresso.app.data.caja.MovimientoPendiente
import com.appresso.app.data.caja.PaginaHistorial
import com.appresso.app.data.caja.TipoMovimiento
import com.appresso.app.data.catalogo.ResultadoCatalogo
import java.io.IOException
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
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
class MovimientoViewModelTest {

    /** Las 8 p. m. del 3 de diciembre en Bogotá: en UTC ya es el día 4. */
    private val ahora = Instant.parse("2026-12-04T01:00:00Z")
    private val hoy = LocalDate.of(2026, 12, 3)
    private val reloj = Clock.fixed(ahora, ZoneId.of("America/Bogota"))
    private val repo = RepositorioFalso()
    private var ids = 0

    @Before
    fun iniciar() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun detener() = Dispatchers.resetMain()

    private fun vm(
        tipo: TipoMovimiento,
        almacen: MovimientoPendiente = AlmacenFalso(),
        guardado: SavedStateHandle = SavedStateHandle(),
    ) = MovimientoViewModel(tipo, repo, almacen, guardado, reloj) { "operacion-${++ids}" }

    private fun MovimientoViewModel.llenar(valor: String = "50000", concepto: String = "Base") = apply {
        onValorChange(valor)
        onConceptoChange(concepto)
    }

    private fun MovimientoViewModel.enviar() {
        registrar()
        confirmar()
    }

    private val MovimientoViewModel.errores get() = estado.value.errores

    // ------------------------------------------------------------ errores por campo

    @Test
    fun `los campos vacios se marcan todos a la vez y no se envia nada`() {
        for (tipo in TipoMovimiento.entries) {
            val v = vm(tipo).llenar(valor = " ", concepto = "   ")

            v.enviar()

            assertEquals(
                mapOf(
                    CampoMovimiento.VALOR to ErrorCampoMovimiento.Obligatorio,
                    CampoMovimiento.CONCEPTO to ErrorCampoMovimiento.Obligatorio,
                ),
                v.errores,
            )
        }
        assertTrue(repo.envios.isEmpty())
    }

    @Test
    fun `un valor menor o igual a cero o que no es un numero se marca en el valor`() {
        val casos = mapOf(
            "0" to ErrorCampoMovimiento.ValorNoPositivo,
            "0,00" to ErrorCampoMovimiento.ValorNoPositivo,
            "-500" to ErrorCampoMovimiento.ValorNoPositivo,
            "abc" to ErrorCampoMovimiento.ValorInvalido,
            "10,555" to ErrorCampoMovimiento.ValorInvalido,
            "50.000" to ErrorCampoMovimiento.ValorInvalido, // miles: no debe leerse como 50
            "1234567890123" to ErrorCampoMovimiento.ValorInvalido,
        )
        casos.forEach { (texto, error) ->
            val v = vm(TipoMovimiento.RETIRO).llenar(valor = texto)
            v.enviar()
            assertEquals(texto, mapOf(CampoMovimiento.VALOR to error), v.errores)
        }
        assertTrue(repo.envios.isEmpty())
    }

    @Test
    fun `un concepto de mas de 255 caracteres o una fecha futura se marcan en su campo`() {
        val v = vm(TipoMovimiento.INGRESO).llenar(concepto = "x".repeat(256))
        v.onFechaChange(hoy.plusDays(1))

        v.enviar()

        assertEquals(
            mapOf(
                CampoMovimiento.FECHA to ErrorCampoMovimiento.FechaFutura,
                CampoMovimiento.CONCEPTO to ErrorCampoMovimiento.ConceptoLargo,
            ),
            v.errores,
        )
    }

    @Test
    fun `corregir un campo borra solo su error`() {
        val v = vm(TipoMovimiento.INGRESO)
        v.registrar()

        v.onValorChange("5")

        assertEquals(setOf(CampoMovimiento.CONCEPTO), v.errores.keys)
    }

    @Test
    fun `los errores del servidor quedan en su campo y se puede corregir con otro identificador`() {
        repo.respuestas += ResultadoCatalogo.Conflicto("Supera el efectivo", mapOf("valor" to "Supera el efectivo"))
        val v = vm(TipoMovimiento.RETIRO).llenar()
        v.enviar()

        assertEquals(mapOf(CampoMovimiento.VALOR to ErrorCampoMovimiento.Servidor("Supera el efectivo")), v.errores)
        assertNull(v.estado.value.error)
        assertTrue(v.estado.value.editable)

        v.onValorChange("100")
        v.enviar()
        assertEquals(listOf("operacion-1", "operacion-2"), repo.envios.map { it.id })
    }

    @Test
    fun `un rechazo que no es de un campo visible se muestra como mensaje general`() {
        repo.respuestas += ResultadoCatalogo.SinPermiso("No tienes permiso")
        repo.respuestas += ResultadoCatalogo.DatosInvalidos("Revisa", mapOf("identificadorOperacion" to "Falta"))
        val v = vm(TipoMovimiento.RETIRO).llenar()

        v.enviar()
        assertEquals(ErrorMovimiento.Rechazado("No tienes permiso"), v.estado.value.error)
        v.enviar()
        assertEquals(ErrorMovimiento.Rechazado("Revisa"), v.estado.value.error)
    }

    // ------------------------------------------------------------ registrar

    @Test
    fun `pide confirmacion antes de enviar y cancelarla no envia nada`() {
        val v = vm(TipoMovimiento.INGRESO).llenar("50000,50")

        v.registrar()
        assertEquals(BigDecimal("50000.50"), v.estado.value.valorPorConfirmar)
        v.cancelarConfirmacion()
        v.confirmar()

        assertTrue(repo.envios.isEmpty())
    }

    @Test
    fun `el ingreso de hoy se envia con la hora actual y el de otro dia conserva ese dia`() {
        val v = vm(TipoMovimiento.INGRESO).llenar("50000,50", "  Base  ")
        assertEquals(hoy, v.estado.value.fecha)
        v.enviar()
        assertEquals(
            Envio(TipoMovimiento.INGRESO, BigDecimal("50000.50"), ahora, "Base", "operacion-1"),
            repo.envios[0],
        )
        assertEquals("Base", v.estado.value.registrado?.concepto)

        v.abrir()
        v.llenar().onFechaChange(hoy.minusDays(2))
        v.enviar()
        assertEquals(Instant.parse("2026-12-02T01:00:00Z"), repo.envios[1].fecha)
    }

    @Test
    fun `el retiro se envia sin fecha`() {
        val v = vm(TipoMovimiento.RETIRO).llenar()

        v.enviar()

        assertEquals(
            Envio(TipoMovimiento.RETIRO, BigDecimal("50000"), null, "Base", "operacion-1"),
            repo.envios.single(),
        )
    }

    @Test
    fun `una doble pulsacion envia una sola vez`() {
        val espera = CompletableDeferred<Unit>()
        repo.espera = espera
        val v = vm(TipoMovimiento.RETIRO).llenar()

        v.enviar()
        v.confirmar()
        v.enviar()
        assertTrue(v.estado.value.enviando)
        espera.complete(Unit)

        assertEquals(1, repo.envios.size)
        assertFalse(v.estado.value.enviando)
    }

    @Test
    fun `volver a abrir el formulario despues de registrar lo deja en blanco`() {
        val v = vm(TipoMovimiento.INGRESO).llenar()
        v.enviar()

        v.abrir()

        assertEquals(MovimientoUiState(TipoMovimiento.INGRESO, hoy), v.estado.value)
    }

    // ------------------------------------------------------------ resultado incierto

    @Test
    fun `sin respuesta clara bloquea los datos y reintenta con el mismo envio`() {
        for (falla in listOf(ResultadoCatalogo.SinConexion, ResultadoCatalogo.ErrorDelServidor)) {
            repo.envios.clear()
            repo.respuestas += falla
            val v = vm(TipoMovimiento.INGRESO).llenar()
            v.enviar()
            assertTrue(v.estado.value.pendiente)

            v.onValorChange("1")
            v.abrir() // salir y volver a entrar no lo pierde
            assertEquals("50000", v.estado.value.valor)
            v.registrar()

            assertEquals(2, repo.envios.size)
            assertEquals(repo.envios[0], repo.envios[1])
            assertFalse(v.estado.value.pendiente)
            assertEquals("Base", v.estado.value.registrado?.concepto)
        }
    }

    @Test
    fun `la cuenta recupera el mismo movimiento al iniciar sesion otra vez`() {
        for (tipo in TipoMovimiento.entries) {
            val almacen = AlmacenFalso()
            repo.envios.clear()
            repo.respuestas += ResultadoCatalogo.SinConexion
            repo.respuestas += ResultadoCatalogo.SesionInvalida
            val primeraSesion = vm(tipo, almacen).llenar()
            primeraSesion.enviar()
            primeraSesion.registrar()

            val nuevaSesion = vm(tipo, almacen)
            assertTrue(nuevaSesion.estado.value.pendiente)
            assertEquals("50000", nuevaSesion.estado.value.valor)
            assertEquals(hoy, nuevaSesion.estado.value.fecha)
            nuevaSesion.registrar()
            assertEquals(List(3) { repo.envios.first() }, repo.envios)
            assertFalse(nuevaSesion.estado.value.pendiente)
            assertNull(almacen.intento)
        }
    }

    @Test
    fun `un intento de una version anterior se migra sin crear otro identificador`() {
        val guardado = SavedStateHandle(
            mapOf("intentoMovimiento" to arrayOf("existente", "50000", ahora.toString(), "Base")),
        )
        val almacen = AlmacenFalso()
        val v = vm(TipoMovimiento.INGRESO, almacen, guardado)

        assertEquals("existente", almacen.intento?.id)
        assertNull(guardado.get<Array<String>>("intentoMovimiento"))
        v.registrar()
        assertEquals("existente", repo.envios.single().id)
    }

    @Test
    fun `el movimiento se envia solo despues de conservar el intento`() {
        val almacen = AlmacenFalso().apply { fallaAlGuardar = true }
        val v = vm(TipoMovimiento.RETIRO, almacen).llenar()
        v.enviar()

        assertTrue(repo.envios.isEmpty())
        assertTrue(v.estado.value.pendiente)
        assertEquals(ErrorMovimiento.ErrorAlmacen, v.estado.value.error)

        almacen.fallaAlGuardar = false
        v.registrar()
        assertEquals("operacion-1", repo.envios.single().id)
    }

    // ------------------------------------------------------------ solicitud de retiro del cajero (6.3.2)

    @Test
    fun `la solicitud de retiro se envia con el motivo y sin fecha`() {
        val v = vm(TipoMovimiento.SOLICITUD_RETIRO).llenar("20000", "  Compra de hielo  ")

        v.enviar()

        assertEquals(
            listOf(Envio(TipoMovimiento.SOLICITUD_RETIRO, BigDecimal("20000"), null, "Compra de hielo", "operacion-1")),
            repo.envios,
        )
        assertEquals("Compra de hielo", v.estado.value.registrado?.concepto)
        assertFalse(v.estado.value.pendiente)
    }

    @Test
    fun `el error del motivo que devuelve el servidor queda en su campo`() {
        repo.respuestas += ResultadoCatalogo.DatosInvalidos(
            "Revisa los datos ingresados.",
            mapOf("motivo" to "El motivo no puede superar 255 caracteres"),
        )
        val v = vm(TipoMovimiento.SOLICITUD_RETIRO).llenar()

        v.enviar()

        assertEquals(
            mapOf(CampoMovimiento.CONCEPTO to ErrorCampoMovimiento.Servidor("El motivo no puede superar 255 caracteres")),
            v.errores,
        )
        assertNull(v.estado.value.error)
    }

    @Test
    fun `una solicitud sin respuesta se reintenta con el mismo identificador`() {
        repo.respuestas += ResultadoCatalogo.SinConexion
        val v = vm(TipoMovimiento.SOLICITUD_RETIRO).llenar()

        v.enviar()
        assertTrue(v.estado.value.pendiente)
        assertEquals(ErrorMovimiento.SinConexion, v.estado.value.error)

        v.registrar()
        assertEquals(2, repo.envios.size)
        assertEquals(repo.envios[0], repo.envios[1])
        assertFalse(v.estado.value.pendiente)
    }

    private class AlmacenFalso : MovimientoPendiente {
        var intento: IntentoMovimiento? = null
        var fallaAlGuardar = false

        override suspend fun leer() = intento

        override suspend fun conservar(intento: IntentoMovimiento): IntentoMovimiento {
            if (fallaAlGuardar) throw IOException("Disco no disponible")
            return this.intento ?: intento.also { this.intento = it }
        }

        override suspend fun resolver(id: String) {
            if (intento?.id == id) intento = null
        }
    }

    private data class Envio(
        val tipo: TipoMovimiento,
        val valor: BigDecimal,
        val fecha: Instant?,
        val concepto: String,
        val id: String,
    )

    /** Responde lo que haya en [respuestas], en orden; si no hay nada, registra el movimiento. */
    private class RepositorioFalso : CajaRepository {
        val envios = mutableListOf<Envio>()
        val respuestas = mutableListOf<ResultadoCatalogo<MovimientoCaja>>()
        var espera: CompletableDeferred<Unit>? = null

        override suspend fun saldoEfectivo(): ResultadoCatalogo<BigDecimal> = error("No se usa")

        override suspend fun registrarIngreso(
            valor: BigDecimal,
            fecha: Instant,
            concepto: String,
            identificadorOperacion: String,
        ) = responder(Envio(TipoMovimiento.INGRESO, valor, fecha, concepto, identificadorOperacion))

        override suspend fun registrarRetiro(valor: BigDecimal, concepto: String, identificadorOperacion: String) =
            responder(Envio(TipoMovimiento.RETIRO, valor, null, concepto, identificadorOperacion))

        override suspend fun solicitarRetiro(valor: BigDecimal, motivo: String, identificadorOperacion: String) =
            responder(Envio(TipoMovimiento.SOLICITUD_RETIRO, valor, null, motivo, identificadorOperacion))

        override suspend fun historial(pagina: Int): ResultadoCatalogo<PaginaHistorial> = error("No se usa")

        private suspend fun responder(envio: Envio): ResultadoCatalogo<MovimientoCaja> {
            envios += envio
            espera?.await()
            return if (respuestas.isNotEmpty()) {
                respuestas.removeAt(0)
            } else {
                ResultadoCatalogo.Exito(MovimientoCaja(1, envio.valor, envio.concepto, "Laura"))
            }
        }
    }
}
