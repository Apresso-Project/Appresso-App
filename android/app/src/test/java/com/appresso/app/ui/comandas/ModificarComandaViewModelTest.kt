package com.appresso.app.ui.comandas

import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.comandas.EstadoComanda
import com.appresso.app.data.comandas.ItemPedido
import com.appresso.app.data.comandas.LineaComanda
import com.appresso.app.data.menu.Disponibilidad
import com.appresso.app.data.menu.MenuCategoria
import com.appresso.app.data.menu.MenuProducto
import java.math.BigDecimal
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

/** SCRUM-123 y SCRUM-124 (HU 4.2.2): agregar y quitar productos de una comanda guardada y cancelarla. */
@OptIn(ExperimentalCoroutinesApi::class)
class ModificarComandaViewModelTest {

    private val latte = MenuProducto(7, "Latte", null, BigDecimal("6500"), null, 10, Disponibilidad.DISPONIBLE)
    private val menu = MenuFalso(ResultadoCatalogo.Exito(listOf(MenuCategoria(1, "Bebidas", listOf(latte)))))
    private val comandas = ComandasFalso()

    private val lineaLatte = lineaGuardada(id = 1, productoId = 7, nombre = "Latte", cantidad = 2, precio = "6500")
    private val lineaPan = lineaGuardada(id = 2, productoId = 9, nombre = "Pan", precio = "2500")

    private fun abrir(estado: EstadoComanda, vararg lineas: LineaComanda): ComandaViewModel {
        comandas.comandaConsultada = ResultadoCatalogo.Exito(comanda(12, estado, "15500", lineas.toList()))
        return ComandaViewModel(3, "Mesa 3", menu, comandas, comandaActivaId = 12)
    }

    @Before
    fun iniciar() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun detener() = Dispatchers.resetMain()

    // ---------------------------------------------------------------- qué se puede hacer en cada estado

    @Test
    fun `en pendiente o enviada con varias lineas se puede agregar quitar y cancelar`() {
        for (estado in listOf(EstadoComanda.PENDIENTE, EstadoComanda.ENVIADA)) {
            val e = abrir(estado, lineaLatte, lineaPan).estado.value
            assertTrue(e.puedeAgregarAGuardada)
            assertTrue(e.puedeQuitarLineas)
            assertTrue(e.puedeCancelar)
        }
    }

    @Test
    fun `en preparacion o lista solo se agrega o se cancela y cerrada no permite nada`() {
        for (estado in listOf(EstadoComanda.EN_PREPARACION, EstadoComanda.LISTA)) {
            val e = abrir(estado, lineaLatte, lineaPan).estado.value
            assertTrue(e.puedeAgregarAGuardada)
            assertFalse(e.puedeQuitarLineas)
            assertTrue(e.puedeCancelar)
        }
        val cerrada = abrir(EstadoComanda.CERRADA, lineaLatte, lineaPan).estado.value
        assertFalse(cerrada.puedeAgregarAGuardada)
        assertFalse(cerrada.puedeQuitarLineas)
        assertFalse(cerrada.puedeCancelar)
    }

    @Test
    fun `la unica linea no se puede quitar`() {
        val vm = abrir(EstadoComanda.PENDIENTE, lineaLatte)
        assertFalse(vm.estado.value.puedeQuitarLineas)

        vm.pedirQuitar(lineaLatte)
        assertNull(vm.estado.value.confirmacion)
    }

    // ---------------------------------------------------------------- agregar (SCRUM-123)

    @Test
    fun `agregar productos reusa el armado y envia solo lo nuevo sin total esperado`() {
        val vm = abrir(EstadoComanda.ENVIADA, lineaLatte)
        vm.empezarAAgregar()
        assertEquals(PasoComanda.ARMAR, vm.estado.value.paso)
        assertTrue(vm.estado.value.agregandoAGuardada)
        assertTrue(vm.estado.value.vacia)

        vm.agregar(latte)
        vm.verResumen()
        val actualizada = comanda(12, EstadoComanda.ENVIADA, "19500",
            listOf(lineaLatte, lineaGuardada(3, 7, "Latte", precio = "6500").copy(agregadoDespuesDeEnvio = true)))
        comandas.productosAgregados = ResultadoCatalogo.Exito(actualizada)
        vm.guardar()

        assertEquals(listOf(12L to listOf(ItemPedido(7, 1))), comandas.agregados)
        assertTrue(comandas.comandasCreadas.isEmpty())
        val e = vm.estado.value
        assertEquals(PasoComanda.DETALLE, e.paso)
        assertFalse(e.agregandoAGuardada)
        assertEquals(actualizada, e.guardada)
        assertTrue(e.vacia)
    }

    @Test
    fun `descartar el agregado vuelve al detalle sin llamar al servidor`() {
        val vm = abrir(EstadoComanda.EN_PREPARACION, lineaLatte)
        vm.empezarAAgregar()
        vm.agregar(latte)

        vm.descartarAgregado()

        assertEquals(PasoComanda.DETALLE, vm.estado.value.paso)
        assertTrue(vm.estado.value.vacia)
        assertTrue(comandas.agregados.isEmpty())
    }

    @Test
    fun `si el servidor rechaza lo agregado se muestra su mensaje y se puede reintentar`() {
        val vm = abrir(EstadoComanda.ENVIADA, lineaLatte)
        vm.empezarAAgregar()
        vm.agregar(latte)
        vm.verResumen()
        comandas.productosAgregados = ResultadoCatalogo.Conflicto("La comanda ya está cerrada y no se puede modificar", emptyMap())

        vm.guardar()

        assertEquals(ErrorComanda.DelServidor("La comanda ya está cerrada y no se puede modificar"), vm.estado.value.error)
        assertEquals(PasoComanda.RESUMEN, vm.estado.value.paso)
        assertTrue(vm.estado.value.agregandoAGuardada)
    }

    // ---------------------------------------------------------------- quitar (SCRUM-123)

    @Test
    fun `quitar pide confirmacion y al confirmar actualiza la comanda`() {
        val vm = abrir(EstadoComanda.ENVIADA, lineaLatte, lineaPan)
        vm.pedirQuitar(lineaPan)
        assertEquals(Confirmacion.QuitarLinea(lineaPan), vm.estado.value.confirmacion)
        assertTrue(comandas.lineasQuitadas.isEmpty())

        val sinPan = comanda(12, EstadoComanda.ENVIADA, "13000", listOf(lineaLatte))
        comandas.lineaQuitada = ResultadoCatalogo.Exito(sinPan)
        vm.confirmar()

        assertEquals(listOf(12L to 2L), comandas.lineasQuitadas)
        assertEquals(sinPan, vm.estado.value.guardada)
        assertNull(vm.estado.value.confirmacion)
        assertFalse(vm.estado.value.cancelada)
    }

    @Test
    fun `descartar la confirmacion no llama al servidor`() {
        val vm = abrir(EstadoComanda.PENDIENTE, lineaLatte, lineaPan)
        vm.pedirQuitar(lineaPan)
        vm.descartarConfirmacion()

        assertNull(vm.estado.value.confirmacion)
        assertTrue(comandas.lineasQuitadas.isEmpty())
    }

    @Test
    fun `si la cocina empezo mientras tanto se muestra el 409 y se relee la comanda`() {
        val vm = abrir(EstadoComanda.ENVIADA, lineaLatte, lineaPan)
        vm.pedirQuitar(lineaPan)
        comandas.lineaQuitada = ResultadoCatalogo.Conflicto("La cocina ya empezó a preparar esta comanda", emptyMap())
        comandas.comandaConsultada =
            ResultadoCatalogo.Exito(comanda(12, EstadoComanda.EN_PREPARACION, "15500", listOf(lineaLatte, lineaPan)))

        vm.confirmar()

        assertEquals(EstadoComanda.EN_PREPARACION, vm.estado.value.guardada?.estado)
        assertEquals(ErrorComanda.DelServidor("La cocina ya empezó a preparar esta comanda"), vm.estado.value.error)
        assertFalse(vm.estado.value.puedeQuitarLineas)
        assertEquals(listOf(12L, 12L), comandas.comandasConsultadas)
    }

    // ---------------------------------------------------------------- cancelar (SCRUM-124)

    @Test
    fun `cancelar pide confirmacion envia el motivo y avisa para volver a las mesas`() {
        val vm = abrir(EstadoComanda.EN_PREPARACION, lineaLatte)
        vm.pedirCancelar()
        assertEquals(Confirmacion.Cancelar, vm.estado.value.confirmacion)
        assertTrue(comandas.cancelaciones.isEmpty())

        comandas.comandaCancelada = ResultadoCatalogo.Exito(comanda(12, EstadoComanda.CERRADA, "13000", listOf(lineaLatte)))
        vm.confirmar("El cliente se fue")

        assertEquals(listOf(12L to "El cliente se fue"), comandas.cancelaciones)
        assertTrue(vm.estado.value.cancelada)
        assertEquals(EstadoComanda.CERRADA, vm.estado.value.guardada?.estado)
        assertFalse(vm.estado.value.puedeCancelar)

        vm.cancelacionAtendida()
        assertFalse(vm.estado.value.cancelada)
    }

    @Test
    fun `sin conexion al cancelar la comanda sigue igual y se muestra el error`() {
        val vm = abrir(EstadoComanda.ENVIADA, lineaLatte)
        vm.pedirCancelar()
        comandas.comandaCancelada = ResultadoCatalogo.SinConexion

        vm.confirmar(null)

        assertEquals(ErrorComanda.SinConexion, vm.estado.value.error)
        assertEquals(EstadoComanda.ENVIADA, vm.estado.value.guardada?.estado)
        assertFalse(vm.estado.value.cancelada)
        assertFalse(vm.estado.value.procesando)
        assertTrue(vm.estado.value.puedeCancelar)
    }

    @Test
    fun `una comanda recien creada tambien se puede modificar desde su detalle`() {
        val vm = ComandaViewModel(3, "Mesa 3", menu, comandas)
        vm.agregar(latte)
        vm.verResumen()
        comandas.comandaCreada = ResultadoCatalogo.Exito(comanda(20, EstadoComanda.PENDIENTE, "6500", listOf(lineaLatte)))
        vm.guardar()

        vm.pedirCancelar()
        comandas.comandaCancelada = ResultadoCatalogo.Exito(comanda(20, EstadoComanda.CERRADA))
        vm.confirmar(null)

        assertEquals(listOf(20L to null as String?), comandas.cancelaciones)
    }
}
