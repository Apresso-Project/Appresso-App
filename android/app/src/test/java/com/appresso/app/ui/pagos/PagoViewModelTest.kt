package com.appresso.app.ui.pagos

import androidx.lifecycle.SavedStateHandle
import com.appresso.app.data.auth.Rol
import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.comandas.Comanda
import com.appresso.app.data.comandas.EstadoComanda
import com.appresso.app.data.pagos.MedioPago
import com.appresso.app.data.pagos.PagoConfirmado
import com.appresso.app.data.pagos.PagosRepository
import com.appresso.app.data.pagos.ResultadoPago
import com.appresso.app.ui.comandas.comanda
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PagoViewModelTest {

    private val repo = RepositorioFalso()

    @Before
    fun iniciar() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun detener() = Dispatchers.resetMain()

    private var consulta: suspend (Long) -> ResultadoCatalogo<Comanda> =
        { ResultadoCatalogo.Exito(comanda(it, EstadoComanda.LISTA, "12500")) }

    private fun vm(rol: Rol, guardado: SavedStateHandle = SavedStateHandle()) =
        PagoViewModel(17, rol, repo, { consulta(it) }, guardado, nuevoIdentificador = { "operacion-1" }).also {
            it.cargarComanda()
        }

    private fun pago(medio: MedioPago, valor: String = "12500.00") = PagoConfirmado(
        id = 5, comandaId = 17, mesa = "Mesa 3", valor = BigDecimal(valor), medio = medio,
        fecha = Instant.parse("2026-11-18T15:42:10Z"), confirmadoPorNombre = "Ana", identificadorOperacion = "operacion-1",
    )

    // ------------------------------------------------------------ medios según el rol

    @Test
    fun `el cajero y el administrador ven efectivo y transferencia y no tienen ninguno elegido`() {
        for (rol in listOf(Rol.CAJERO, Rol.ADMINISTRADOR)) {
            val estado = vm(rol).estado.value
            assertEquals(listOf(MedioPago.EFECTIVO, MedioPago.TRANSFERENCIA), estado.medios)
            assertNull(estado.medio)
        }
    }

    @Test
    fun `el mesero solo ve transferencia y ya viene elegida`() {
        val estado = vm(Rol.MESERO).estado.value

        assertEquals(listOf(MedioPago.TRANSFERENCIA), estado.medios)
        assertEquals(MedioPago.TRANSFERENCIA, estado.medio)
    }

    @Test
    fun `cocinero y cliente no tienen ningun medio`() {
        for (rol in listOf(Rol.COCINERO, Rol.CLIENTE)) {
            assertTrue(vm(rol).estado.value.medios.isEmpty())
        }
    }

    @Test
    fun `el mesero no puede elegir efectivo`() {
        val v = vm(Rol.MESERO)

        v.seleccionarMedio(MedioPago.EFECTIVO)

        assertEquals(MedioPago.TRANSFERENCIA, v.estado.value.medio)
    }

    // ------------------------------------------------------------ confirmar

    @Test
    fun `sin medio elegido no se puede pedir confirmacion ni confirmar`() {
        val v = vm(Rol.CAJERO)

        v.pedirConfirmacion()
        v.confirmar()

        assertFalse(v.estado.value.confirmando)
        assertTrue(repo.llamadas.isEmpty())
    }

    @Test
    fun `elegir el medio y pedir confirmacion abre la pregunta sin enviar nada`() {
        val v = vm(Rol.CAJERO)

        v.seleccionarMedio(MedioPago.EFECTIVO)
        v.pedirConfirmacion()

        assertTrue(v.estado.value.confirmando)
        assertTrue(repo.llamadas.isEmpty())
    }

    @Test
    fun `cancelar la pregunta no envia nada`() {
        val v = vm(Rol.CAJERO)
        v.seleccionarMedio(MedioPago.EFECTIVO)
        v.pedirConfirmacion()

        v.cancelarConfirmacion()

        assertFalse(v.estado.value.confirmando)
        assertTrue(repo.llamadas.isEmpty())
    }

    @Test
    fun `confirmar envia comanda medio e identificador y deja el pago registrado`() {
        repo.respuestas += ResultadoPago.Exito(pago(MedioPago.EFECTIVO), repetido = false)
        val v = vm(Rol.CAJERO)
        v.seleccionarMedio(MedioPago.EFECTIVO)
        v.pedirConfirmacion()

        v.confirmar()

        assertEquals(listOf(Triple(17L, MedioPago.EFECTIVO, "operacion-1")), repo.llamadas)
        assertEquals(listOf(BigDecimal("12500")), repo.importes)
        val estado = v.estado.value
        assertNotNull(estado.pagado)
        assertEquals(MedioPago.EFECTIVO, estado.pagado!!.medio)
        assertFalse(estado.procesando)
        assertFalse(estado.confirmando)
        assertFalse(estado.yaEstabaRegistrado)
        assertNull(estado.error)
    }

    @Test
    fun `el mesero confirma una transferencia`() {
        repo.respuestas += ResultadoPago.Exito(pago(MedioPago.TRANSFERENCIA), repetido = false)
        val v = vm(Rol.MESERO)

        v.pedirConfirmacion()
        v.confirmar()

        assertEquals(listOf(Triple(17L, MedioPago.TRANSFERENCIA, "operacion-1")), repo.llamadas)
        assertNotNull(v.estado.value.pagado)
    }

    @Test
    fun `un reintento ya registrado se marca como tal`() {
        repo.respuestas += ResultadoPago.Exito(pago(MedioPago.EFECTIVO), repetido = true)
        val v = vm(Rol.CAJERO)
        v.seleccionarMedio(MedioPago.EFECTIVO)

        v.confirmar()

        assertTrue(v.estado.value.yaEstabaRegistrado)
    }

    @Test
    fun `una doble pulsacion envia un solo pago`() {
        val espera = CompletableDeferred<ResultadoPago>()
        repo.pendiente = espera
        val v = vm(Rol.CAJERO)
        v.seleccionarMedio(MedioPago.EFECTIVO)

        v.confirmar()
        assertTrue(v.estado.value.procesando)
        v.confirmar()
        v.pedirConfirmacion()
        espera.complete(ResultadoPago.Exito(pago(MedioPago.EFECTIVO), repetido = false))

        assertEquals(1, repo.llamadas.size)
        assertNotNull(v.estado.value.pagado)
    }

    @Test
    fun `mientras se envia no se puede cambiar el medio`() {
        repo.pendiente = CompletableDeferred()
        val v = vm(Rol.CAJERO)
        v.seleccionarMedio(MedioPago.EFECTIVO)
        v.confirmar()

        v.seleccionarMedio(MedioPago.TRANSFERENCIA)

        assertEquals(MedioPago.EFECTIVO, v.estado.value.medio)
    }

    @Test
    fun `una vez pagado no se vuelve a enviar`() {
        repo.respuestas += ResultadoPago.Exito(pago(MedioPago.EFECTIVO), repetido = false)
        val v = vm(Rol.CAJERO)
        v.seleccionarMedio(MedioPago.EFECTIVO)
        v.confirmar()

        v.confirmar()
        v.pedirConfirmacion()

        assertEquals(1, repo.llamadas.size)
        assertFalse(v.estado.value.confirmando)
    }

    // ------------------------------------------------------------ errores

    @Test
    fun `un conflicto muestra el mensaje del servidor y no deja el pago registrado`() {
        var consultas = 0
        consulta = {
            val estado = if (consultas++ == 0) EstadoComanda.LISTA else EstadoComanda.CERRADA
            ResultadoCatalogo.Exito(comanda(it, estado, "12500"))
        }
        repo.respuestas += ResultadoPago.Conflicto("Esta comanda ya fue pagada.")
        val v = vm(Rol.CAJERO)
        v.seleccionarMedio(MedioPago.EFECTIVO)

        v.confirmar()

        val estado = v.estado.value
        assertEquals(ErrorPago.Conflicto("Esta comanda ya fue pagada."), estado.error)
        assertNull(estado.pagado)
        assertFalse(estado.procesando)
        assertEquals(2, consultas)
        assertEquals(EstadoComanda.CERRADA, estado.comanda?.estado)
        assertFalse(estado.puedeConfirmar)
    }

    @Test
    fun `un 403 muestra su mensaje`() {
        repo.respuestas += ResultadoPago.SinPermiso("No tienes permiso para realizar esta acción.")
        val v = vm(Rol.CAJERO)
        v.seleccionarMedio(MedioPago.EFECTIVO)

        v.confirmar()

        assertEquals(ErrorPago.SinPermiso("No tienes permiso para realizar esta acción."), v.estado.value.error)
    }

    @Test
    fun `un 401 no muestra error porque el cliente ya cerro la sesion`() {
        repo.respuestas += ResultadoPago.SesionInvalida
        val v = vm(Rol.CAJERO)
        v.seleccionarMedio(MedioPago.EFECTIVO)

        v.confirmar()

        val estado = v.estado.value
        assertNull(estado.error)
        assertNull(estado.pagado)
        assertFalse(estado.procesando)
    }

    @Test
    fun `los demas errores se traducen`() {
        val casos = listOf(
            ResultadoPago.NoEncontrada to ErrorPago.NoEncontrada,
            ResultadoPago.SinConexion to ErrorPago.SinConexion,
            ResultadoPago.ErrorDelServidor to ErrorPago.ErrorDelServidor,
            ResultadoPago.DatosInvalidos("x") to ErrorPago.DatosInvalidos("x"),
        )
        for ((resultado, esperado) in casos) {
            repo.llamadas.clear()
            repo.respuestas += resultado
            val v = vm(Rol.CAJERO)
            v.seleccionarMedio(MedioPago.EFECTIVO)

            v.confirmar()

            assertEquals(esperado, v.estado.value.error)
        }
    }

    @Test
    fun `tras un fallo de red se reintenta con el mismo identificador`() {
        repo.respuestas += ResultadoPago.SinConexion
        repo.respuestas += ResultadoPago.Exito(pago(MedioPago.EFECTIVO), repetido = true)
        val v = vm(Rol.CAJERO)
        v.seleccionarMedio(MedioPago.EFECTIVO)

        v.confirmar()
        assertEquals(ErrorPago.SinConexion, v.estado.value.error)
        v.confirmar()

        assertEquals(2, repo.llamadas.size)
        assertEquals(repo.llamadas[0], repo.llamadas[1])
        assertNotNull(v.estado.value.pagado)
        assertNull(v.estado.value.error)
    }

    @Test
    fun `si el resultado es incierto se conserva el medio y el importe incluso al recrear la pantalla`() {
        val guardado = SavedStateHandle()
        repo.respuestas += ResultadoPago.ErrorDelServidor
        repo.respuestas += ResultadoPago.Exito(pago(MedioPago.EFECTIVO), repetido = true)
        val v = vm(Rol.CAJERO, guardado)
        v.seleccionarMedio(MedioPago.EFECTIVO)
        v.confirmar()

        v.seleccionarMedio(MedioPago.TRANSFERENCIA)
        assertEquals(MedioPago.EFECTIVO, v.estado.value.medio)
        assertEquals(ErrorPago.ErrorDelServidor, v.estado.value.error)

        consulta = { ResultadoCatalogo.Exito(comanda(it, EstadoComanda.CERRADA, "13000")) }
        val recreado = vm(Rol.CAJERO, guardado)
        assertEquals(BigDecimal("12500"), recreado.estado.value.total)
        recreado.confirmar()
        assertEquals(repo.llamadas[0], repo.llamadas[1])
        assertEquals(repo.importes[0], repo.importes[1])
        assertTrue(recreado.estado.value.yaEstabaRegistrado)
    }

    @Test
    fun `bloquea el cobro hasta cargar una comanda lista con importe positivo`() {
        val espera = CompletableDeferred<ResultadoCatalogo<Comanda>>()
        consulta = { espera.await() }
        val v = vm(Rol.MESERO)
        assertTrue(v.estado.value.cargandoComanda)
        v.confirmar()
        assertTrue(repo.llamadas.isEmpty())

        espera.complete(ResultadoCatalogo.Exito(comanda(17, EstadoComanda.ENVIADA, "12500")))
        assertFalse(v.estado.value.puedeConfirmar)
        consulta = { ResultadoCatalogo.Exito(comanda(it, EstadoComanda.LISTA, "0")) }
        v.cargarComanda()
        assertFalse(v.estado.value.puedeConfirmar)
        consulta = { ResultadoCatalogo.Exito(comanda(it, EstadoComanda.LISTA, "12500")) }
        v.cargarComanda()
        assertEquals("Mesa 3", v.estado.value.mesa)
        assertEquals(BigDecimal("12500"), v.estado.value.total)
        assertTrue(v.estado.value.puedeConfirmar)
    }

    @Test
    fun `si falla la recarga tras un conflicto conserva el mensaje y bloquea otro cobro`() {
        val v = vm(Rol.MESERO)
        repo.respuestas += ResultadoPago.Conflicto("Esta comanda ya fue pagada.")
        consulta = { ResultadoCatalogo.SinConexion }

        v.confirmar()
        v.confirmar()

        assertEquals(ErrorPago.Conflicto("Esta comanda ya fue pagada."), v.estado.value.error)
        assertNull(v.estado.value.comanda)
        assertEquals(1, repo.llamadas.size)
    }

    @Test
    fun `si cambia el importe recarga la comanda y espera una nueva confirmacion`() {
        val v = vm(Rol.MESERO)
        consulta = { ResultadoCatalogo.Exito(comanda(it, EstadoComanda.LISTA, "14000")) }
        repo.respuestas += ResultadoPago.Conflicto("El total de la comanda cambió.")
        v.confirmar()
        assertEquals(BigDecimal("14000"), v.estado.value.total)
        assertEquals(listOf(BigDecimal("12500")), repo.importes)
        assertFalse(v.estado.value.confirmando)
    }

    // ------------------------------------------------------------ utilidades de la pantalla

    @Test
    fun `el numero de comanda solo acepta enteros positivos`() {
        assertEquals(17L, numeroDeComanda(" 17 "))
        assertNull(numeroDeComanda(""))
        assertNull(numeroDeComanda("0"))
        assertNull(numeroDeComanda("-3"))
        assertNull(numeroDeComanda("abc"))
        assertNull(numeroDeComanda("1.5"))
    }

    @Test
    fun `los pesos se muestran con separador de miles`() {
        assertTrue(formatoPesos(BigDecimal("12500.00")).contains("12.500"))
    }

    private class RepositorioFalso : PagosRepository {
        val respuestas = ArrayDeque<ResultadoPago>()
        val llamadas = mutableListOf<Triple<Long, MedioPago, String>>()
        val importes = mutableListOf<BigDecimal?>()

        /** Si se asigna, la siguiente llamada espera a que se complete (para simular una petición en curso). */
        var pendiente: CompletableDeferred<ResultadoPago>? = null

        override suspend fun confirmar(
            comandaId: Long,
            medio: MedioPago,
            identificadorOperacion: String,
            totalEsperado: BigDecimal?,
        ): ResultadoPago {
            llamadas += Triple(comandaId, medio, identificadorOperacion)
            importes += totalEsperado
            pendiente?.let { return it.await() }
            return respuestas.removeFirst()
        }
    }
}
