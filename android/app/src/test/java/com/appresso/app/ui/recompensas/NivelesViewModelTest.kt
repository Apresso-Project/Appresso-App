package com.appresso.app.ui.recompensas

import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.recompensas.DatosNivel
import com.appresso.app.data.recompensas.Nivel
import com.appresso.app.data.recompensas.RecompensasRepository
import com.appresso.app.data.recompensas.TipoRecompensa
import java.math.BigDecimal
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

/** SCRUM-159 y SCRUM-162 (HU 7.2.1): formulario de niveles del administrador. */
@OptIn(ExperimentalCoroutinesApi::class)
class NivelesViewModelTest {

    private class RecompensasFalso(var lista: ResultadoCatalogo<List<Nivel>>) : RecompensasRepository {
        var respuesta: ResultadoCatalogo<Nivel> = ResultadoCatalogo.ErrorDelServidor
        val creados = mutableListOf<DatosNivel>()
        val editados = mutableListOf<Pair<Long, DatosNivel>>()
        val activados = mutableListOf<Long>()
        val desactivados = mutableListOf<Long>()

        override suspend fun listarTodos() = lista
        override suspend fun crear(datos: DatosNivel) = respuesta.also { creados += datos }
        override suspend fun editar(id: Long, datos: DatosNivel) = respuesta.also { editados += id to datos }
        override suspend fun desactivar(id: Long) = respuesta.also { desactivados += id }
        override suspend fun activar(id: Long) = respuesta.also { activados += id }
    }

    private fun nivel(id: Long, umbral: Int, activa: Boolean = true, costo: Int = 1) = Nivel(
        id = id, nombre = "Nivel $umbral", descripcion = null, tipo = TipoRecompensa.DESCUENTO_VALOR,
        valor = BigDecimal("2000"), productoGratisId = null, productoGratisNombre = null, puntosMinimos = umbral,
        costoPuntos = costo, usoUnico = false, activa = activa, vigenteDesde = null, vigenteHasta = null,
    )

    private val existentes = listOf(nivel(2, 10), nivel(1, 5), nivel(3, 20, activa = false))
    private val repo = RecompensasFalso(ResultadoCatalogo.Exito(existentes))
    private var productosPedidos = 0
    private val productos: suspend () -> ResultadoCatalogo<List<OpcionProducto>> = {
        productosPedidos++
        ResultadoCatalogo.Exito(listOf(OpcionProducto(9, "Galleta"), OpcionProducto(4, "Brownie")))
    }

    @Before
    fun iniciar() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun detener() = Dispatchers.resetMain()

    private fun vm() = NivelesViewModel(repo, productos)

    private fun NivelesViewModel.llenar(nombre: String = "10 % de descuento", valor: String = "10", umbral: String, costo: String) {
        nuevoNivel()
        onNombreChange(nombre)
        onTipoChange(TipoRecompensa.DESCUENTO_PORCENTAJE)
        onValorChange(valor)
        onPuntosMinimosChange(umbral)
        onCostoPuntosChange(costo)
    }

    @Test
    fun `la lista muestra todos los niveles del umbral mas bajo al mas alto`() {
        val e = vm().estado.value

        assertEquals(listOf(5, 10, 20), e.niveles.map { it.puntosMinimos })
    }

    @Test
    fun `guardar nivel envia los datos y lo agrega a la lista`() {
        val vm = vm()
        repo.respuesta = ResultadoCatalogo.Exito(nivel(9, 15))
        vm.llenar(umbral = "15", costo = "15")
        vm.onUsoUnicoChange(true)
        vm.onVigenteHastaChange("2026-12-31")

        vm.guardar()

        val enviado = repo.creados.single()
        assertEquals("10 % de descuento", enviado.nombre)
        assertEquals(TipoRecompensa.DESCUENTO_PORCENTAJE, enviado.tipo)
        assertEquals(0, BigDecimal("10").compareTo(enviado.valor))
        assertEquals(15, enviado.puntosMinimos)
        assertEquals(15, enviado.costoPuntos)
        assertTrue(enviado.usoUnico)
        assertTrue(enviado.activa)
        assertEquals("2026-12-31", enviado.vigenteHasta)
        assertNull(vm.estado.value.formulario)
        assertEquals(listOf(5, 10, 15, 20), vm.estado.value.niveles.map { it.puntosMinimos })
    }

    @Test
    fun `un umbral que ya tiene otro nivel activo se avisa sin llamar al servidor`() {
        val vm = vm()
        vm.llenar(umbral = "10", costo = "1")

        vm.guardar()

        assertEquals(ErrorCampoNivel.UmbralRepetido, vm.estado.value.formulario!!.errores[CampoNivel.PUNTOS_MINIMOS])
        assertTrue(repo.creados.isEmpty())
    }

    @Test
    fun `el umbral de un nivel desactivado o del propio nivel si se puede usar`() {
        val vm = vm()
        repo.respuesta = ResultadoCatalogo.Exito(nivel(10, 20))
        vm.llenar(umbral = "20", costo = "1")
        vm.guardar()
        assertEquals(1, repo.creados.size)

        repo.respuesta = ResultadoCatalogo.Exito(nivel(2, 10, costo = 3))
        vm.editar(existentes.first { it.id == 2L })
        vm.onCostoPuntosChange("3")
        vm.guardar()
        assertEquals(2L, repo.editados.single().first)
        assertEquals(10, repo.editados.single().second.puntosMinimos)
    }

    @Test
    fun `las reglas del backend se revisan antes de enviar`() {
        val vm = vm()
        vm.llenar(nombre = " ", valor = "101", umbral = "0", costo = "abc")
        vm.onVigenteDesdeChange("2026-12-10")
        vm.onVigenteHastaChange("2026-12-01")

        vm.guardar()

        val errores = vm.estado.value.formulario!!.errores
        assertEquals(ErrorCampoNivel.Obligatorio, errores[CampoNivel.NOMBRE])
        assertEquals(ErrorCampoNivel.PorcentajeFueraDeRango, errores[CampoNivel.VALOR])
        assertEquals(ErrorCampoNivel.FueraDeRango(1, NivelesViewModel.MAX_PUNTOS), errores[CampoNivel.PUNTOS_MINIMOS])
        assertEquals(ErrorCampoNivel.FueraDeRango(0, NivelesViewModel.MAX_PUNTOS), errores[CampoNivel.COSTO_PUNTOS])
        assertEquals(ErrorCampoNivel.FechasAlReves, errores[CampoNivel.VIGENTE_HASTA])
        assertTrue(repo.creados.isEmpty())
    }

    @Test
    fun `el costo se configura independientemente del umbral`() {
        val vm = vm()
        repo.respuesta = ResultadoCatalogo.Exito(nivel(10, 8, costo = 9))
        vm.llenar(umbral = "8", costo = "9")

        vm.guardar()

        val enviado = repo.creados.single()
        assertEquals(8, enviado.puntosMinimos)
        assertEquals(9, enviado.costoPuntos)
    }

    @Test
    fun `un producto gratis pide elegir el producto y carga la lista una vez`() {
        val vm = vm()
        vm.nuevoNivel()
        vm.onNombreChange("Galleta gratis")
        vm.onTipoChange(TipoRecompensa.PRODUCTO_GRATIS)
        vm.onPuntosMinimosChange("12")
        vm.onCostoPuntosChange("12")
        vm.guardar()
        assertEquals(ErrorCampoNivel.Obligatorio, vm.estado.value.formulario!!.errores[CampoNivel.PRODUCTO])
        assertEquals(listOf("Brownie", "Galleta"), vm.estado.value.productos.map { it.nombre })

        repo.respuesta = ResultadoCatalogo.Exito(nivel(11, 12))
        vm.onProductoChange(9)
        vm.onTipoChange(TipoRecompensa.PRODUCTO_GRATIS)
        vm.guardar()

        val enviado = repo.creados.single()
        assertEquals(9L, enviado.productoGratisId)
        assertEquals(0, BigDecimal.ZERO.compareTo(enviado.valor))
        assertEquals(1, productosPedidos)
    }

    @Test
    fun `el error del servidor se muestra junto a su campo`() {
        val vm = vm()
        repo.respuesta = ResultadoCatalogo.Conflicto(
            "Ya existe un nivel para este umbral de puntos.",
            mapOf("puntosMinimos" to "Ya existe un nivel para este umbral de puntos."),
        )
        vm.llenar(umbral = "30", costo = "1")

        vm.guardar()

        val f = vm.estado.value.formulario!!
        assertEquals(ErrorCampoNivel.Servidor("Ya existe un nivel para este umbral de puntos."), f.errores[CampoNivel.PUNTOS_MINIMOS])
        assertNull(f.error)
        assertEquals(false, f.guardando)
    }

    @Test
    fun `sin conexion al guardar se conserva el formulario con el aviso`() {
        val vm = vm()
        repo.respuesta = ResultadoCatalogo.SinConexion
        vm.llenar(umbral = "30", costo = "1")

        vm.guardar()

        assertEquals(ErrorNiveles.SinConexion, vm.estado.value.formulario!!.error)
        assertEquals("30", vm.estado.value.formulario!!.puntosMinimos)
    }

    @Test
    fun `activar y desactivar actualizan el nivel en la lista`() {
        val vm = vm()
        repo.respuesta = ResultadoCatalogo.Exito(nivel(1, 5, activa = false))
        vm.desactivar(existentes.first { it.id == 1L })
        assertEquals(false, vm.estado.value.niveles.first { it.id == 1L }.activa)

        repo.respuesta = ResultadoCatalogo.Conflicto("Ya existe un nivel para este umbral de puntos.", emptyMap())
        vm.activar(existentes.first { it.id == 3L })
        assertEquals(ErrorNiveles.DelServidor("Ya existe un nivel para este umbral de puntos."), vm.estado.value.errorAccion)
        assertEquals(listOf(1L), repo.desactivados)
        assertEquals(listOf(3L), repo.activados)
    }
}
