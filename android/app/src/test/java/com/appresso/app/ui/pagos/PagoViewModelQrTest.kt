package com.appresso.app.ui.pagos

import com.appresso.app.data.auth.Rol
import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.comandas.Comanda
import com.appresso.app.data.comandas.EstadoComanda
import com.appresso.app.data.pagos.MedioPago
import com.appresso.app.data.pagos.PagoConfirmado
import com.appresso.app.data.pagos.PagosRepository
import com.appresso.app.data.pagos.QrPagoRepository
import com.appresso.app.data.pagos.ResultadoPago
import com.appresso.app.data.pagos.ResultadoQr
import com.appresso.app.ui.comandas.comanda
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * QR de transferencia en la pantalla de pago (6.2.1, SCRUM-153 y SCRUM-154): se carga al elegir
 * transferencia, avisa si falta configurarlo y la confirmación sigue siendo la manual de 6.1.1.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PagoViewModelQrTest {

    private val imagen = byteArrayOf(1, 2, 3)
    private val pagos = PagosFalso()
    private val respuestasQr = ArrayDeque<ResultadoQr>()
    private var consultasQr = 0
    private val qr = object : QrPagoRepository {
        override suspend fun consultar(): ResultadoQr {
            consultasQr++
            return respuestasQr.removeFirstOrNull() ?: ResultadoQr.Disponible("CaffeBar", imagen)
        }
    }
    private var consulta: suspend (Long) -> ResultadoCatalogo<Comanda> =
        { ResultadoCatalogo.Exito(comanda(it, EstadoComanda.LISTA, "12500")) }

    @Before
    fun iniciar() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun detener() = Dispatchers.resetMain()

    private fun vm(rol: Rol) =
        PagoViewModel(17, rol, pagos, { consulta(it) }, nuevoIdentificador = { "operacion-1" }, qrRepositorio = qr)
            .also { it.cargarComanda() }

    @Test
    fun `al mesero se le muestra el QR de una vez porque la transferencia ya viene elegida`() {
        val estado = vm(Rol.MESERO).estado.value

        assertEquals(MedioPago.TRANSFERENCIA, estado.medio)
        assertTrue(estado.mostrarQr)
        val listo = estado.qr as EstadoQr.Listo
        assertEquals("CaffeBar", listo.nombreEstablecimiento)
        assertEquals(1, consultasQr)
    }

    @Test
    fun `el cajero ve el QR solo al elegir transferencia`() {
        val vm = vm(Rol.CAJERO)
        assertFalse(vm.estado.value.mostrarQr)
        assertEquals(EstadoQr.NoSolicitado, vm.estado.value.qr)
        assertEquals(0, consultasQr)

        vm.seleccionarMedio(MedioPago.EFECTIVO)
        assertEquals(0, consultasQr)

        vm.seleccionarMedio(MedioPago.TRANSFERENCIA)
        assertTrue(vm.estado.value.mostrarQr)
        assertTrue(vm.estado.value.qr is EstadoQr.Listo)

        // Cambiar de medio y volver no lo pide otra vez.
        vm.seleccionarMedio(MedioPago.EFECTIVO)
        assertFalse(vm.estado.value.mostrarQr)
        vm.seleccionarMedio(MedioPago.TRANSFERENCIA)
        assertEquals(1, consultasQr)
    }

    @Test
    fun `el administrador tambien ve el QR al elegir transferencia`() {
        val vm = vm(Rol.ADMINISTRADOR)
        vm.seleccionarMedio(MedioPago.TRANSFERENCIA)
        assertTrue(vm.estado.value.qr is EstadoQr.Listo)
    }

    @Test
    fun `cocinero y cliente no tienen medios ni QR`() {
        for (rol in listOf(Rol.COCINERO, Rol.CLIENTE)) {
            val estado = vm(rol).estado.value
            assertTrue(estado.medios.isEmpty())
            assertFalse(estado.mostrarQr)
            assertFalse(estado.puedeConfirmar)
        }
        assertEquals(0, consultasQr)
    }

    @Test
    fun `si falta configurar el QR lo avisa y se puede volver a consultar`() {
        respuestasQr += ResultadoQr.NoConfigurado
        val vm = vm(Rol.MESERO)
        assertEquals(EstadoQr.NoConfigurado, vm.estado.value.qr)
        // Sin QR igual se puede confirmar tras revisar el comprobante: el pago es manual.
        assertTrue(vm.estado.value.puedeConfirmar)

        vm.reintentarQr()
        assertTrue(vm.estado.value.qr is EstadoQr.Listo)
        assertEquals(2, consultasQr)
    }

    @Test
    fun `los fallos al cargar el QR se distinguen`() {
        val casos = mapOf(
            ResultadoQr.SinConexion to ErrorQr.SIN_CONEXION,
            ResultadoQr.ImagenNoDisponible to ErrorQr.IMAGEN_NO_DISPONIBLE,
            ResultadoQr.SinPermiso(null) to ErrorQr.SIN_PERMISO,
            ResultadoQr.ErrorDelServidor to ErrorQr.ERROR_DEL_SERVIDOR,
        )
        for ((resultado, motivo) in casos) {
            respuestasQr += resultado
            assertEquals(EstadoQr.Error(motivo), vm(Rol.MESERO).estado.value.qr)
        }
    }

    @Test
    fun `una comanda que no esta lista no muestra el QR`() {
        consulta = { ResultadoCatalogo.Exito(comanda(it, EstadoComanda.EN_PREPARACION, "12500")) }
        assertFalse(vm(Rol.MESERO).estado.value.mostrarQr)
    }

    @Test
    fun `ver el QR no registra ningun pago`() {
        vm(Rol.MESERO)
        assertTrue(pagos.llamadas.isEmpty())
    }

    @Test
    fun `tras revisar el comprobante se confirma con la misma confirmacion manual y el QR desaparece`() {
        val vm = vm(Rol.MESERO)
        assertTrue(vm.estado.value.mostrarQr)

        vm.pedirConfirmacion()
        assertTrue(vm.estado.value.confirmando)
        assertTrue(pagos.llamadas.isEmpty())

        vm.confirmar()
        assertEquals(listOf(MedioPago.TRANSFERENCIA), pagos.llamadas)
        assertNotNull(vm.estado.value.pagado)
        assertFalse(vm.estado.value.mostrarQr)
    }

    @Test
    fun `una doble confirmacion rechazada no muestra el pago como registrado`() {
        pagos.respuesta = ResultadoPago.Conflicto("Esta comanda ya fue pagada.")
        consulta = { ResultadoCatalogo.Exito(comanda(it, EstadoComanda.LISTA, "12500")) }
        val vm = vm(Rol.MESERO)

        vm.pedirConfirmacion()
        vm.confirmar()

        assertEquals(null, vm.estado.value.pagado)
        assertEquals(ErrorPago.Conflicto("Esta comanda ya fue pagada."), vm.estado.value.error)
    }

    private class PagosFalso : PagosRepository {
        val llamadas = mutableListOf<MedioPago>()
        var respuesta: ResultadoPago? = null

        override suspend fun confirmar(
            comandaId: Long,
            medio: MedioPago,
            identificadorOperacion: String,
            totalEsperado: BigDecimal?,
        ): ResultadoPago {
            llamadas += medio
            return respuesta ?: ResultadoPago.Exito(
                PagoConfirmado(
                    id = 5, comandaId = comandaId, mesa = "Mesa 3", valor = totalEsperado ?: BigDecimal("12500"),
                    medio = medio, fecha = Instant.parse("2026-11-18T15:42:10Z"), confirmadoPorNombre = "Leo",
                    identificadorOperacion = identificadorOperacion,
                ),
                repetido = false,
            )
        }
    }
}
