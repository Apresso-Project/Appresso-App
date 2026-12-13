package com.appresso.app.ui.mispuntos

import com.appresso.app.data.clientes.Cliente
import com.appresso.app.data.clientes.ClientesRepository
import com.appresso.app.data.clientes.ResultadoBusqueda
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

/** SCRUM-173 y SCRUM-174 (HU 7.2.2): "Mis puntos de fidelidad" del cliente. */
@OptIn(ExperimentalCoroutinesApi::class)
class MisPuntosViewModelTest {

    private class RepositorioFalso : ClientesRepository {
        var respuestas = ArrayDeque<ResultadoBusqueda>()
        var consultas = 0

        override suspend fun buscarPorDocumento(documento: String): ResultadoBusqueda = error("No debe buscar a otros")

        override suspend fun misPuntos(): ResultadoBusqueda {
            consultas++
            return respuestas.removeFirst()
        }
    }

    private val repo = RepositorioFalso()
    private fun ana(puntos: Int, pagados: Long) = Cliente(7, "Ana", "Pérez", "1234567890", puntos, pagados)

    @Before
    fun iniciar() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun detener() = Dispatchers.resetMain()

    @Test
    fun `no consulta hasta que la pantalla se muestra`() {
        MisPuntosViewModel(repo)

        assertEquals(0, repo.consultas)
    }

    @Test
    fun `un cliente sin pedidos pagados ve cero puntos y el mensaje para animarlo`() {
        repo.respuestas += ResultadoBusqueda.Encontrado(ana(0, 0))
        val vm = MisPuntosViewModel(repo)

        vm.cargar()

        val e = vm.estado.value
        assertEquals(0, e.cliente!!.puntos)
        assertTrue(e.sinPedidosPagados)
        assertFalse(e.cargando)
        assertNull(e.error)
    }

    @Test
    fun `si el servidor omite los pedidos pagados no se supone que sea la primera compra`() {
        repo.respuestas += ResultadoBusqueda.Encontrado(Cliente(7, "Ana", "Pérez", "1234567890", 0))
        val vm = MisPuntosViewModel(repo)

        vm.cargar()

        assertEquals(0, vm.estado.value.cliente!!.puntos)
        assertFalse(vm.estado.value.sinPedidosPagados)
    }

    @Test
    fun `con puntos en cero tras un canje no se muestra el mensaje de primer pedido`() {
        repo.respuestas += ResultadoBusqueda.Encontrado(ana(0, 4))
        val vm = MisPuntosViewModel(repo)

        vm.cargar()

        assertFalse(vm.estado.value.sinPedidosPagados)
    }

    @Test
    fun `al actualizar se ve el saldo del ultimo pago confirmado`() {
        repo.respuestas += ResultadoBusqueda.Encontrado(ana(2, 2))
        repo.respuestas += ResultadoBusqueda.Encontrado(ana(3, 3))
        val vm = MisPuntosViewModel(repo)

        vm.cargar()
        vm.cargar()

        assertEquals(3, vm.estado.value.cliente!!.puntos)
        assertEquals(2, repo.consultas)
    }

    @Test
    fun `sin conexion se conserva el ultimo saldo con el aviso`() {
        repo.respuestas += ResultadoBusqueda.Encontrado(ana(5, 5))
        repo.respuestas += ResultadoBusqueda.SinConexion
        val vm = MisPuntosViewModel(repo)

        vm.cargar()
        vm.cargar()

        assertEquals(5, vm.estado.value.cliente!!.puntos)
        assertEquals(ErrorMisPuntos.SinConexion, vm.estado.value.error)
    }

    @Test
    fun `un rol sin permiso no ve ningun saldo`() {
        repo.respuestas += ResultadoBusqueda.Encontrado(ana(5, 5))
        repo.respuestas += ResultadoBusqueda.SinPermiso("No tienes permiso para realizar esta acción.")
        val vm = MisPuntosViewModel(repo)

        vm.cargar()
        vm.cargar()

        assertNull(vm.estado.value.cliente)
        assertEquals(ErrorMisPuntos.SinPermiso("No tienes permiso para realizar esta acción."), vm.estado.value.error)
    }

    @Test
    fun `una cuenta sin registro de cliente lo indica`() {
        repo.respuestas += ResultadoBusqueda.NoEncontrado
        val vm = MisPuntosViewModel(repo)

        vm.cargar()

        assertEquals(ErrorMisPuntos.SinRegistro, vm.estado.value.error)
        assertNull(vm.estado.value.cliente)
    }
}
