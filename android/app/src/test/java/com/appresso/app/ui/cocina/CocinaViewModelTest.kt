package com.appresso.app.ui.cocina

import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.cocina.CocinaRepository
import com.appresso.app.data.cocina.ComandaCocina
import com.appresso.app.data.cocina.EstadoCocina
import com.appresso.app.data.cocina.ItemCocina
import com.appresso.app.data.cocina.NovedadCocina
import com.appresso.app.tiemporeal.CambioCocina
import com.appresso.app.tiemporeal.MedidorCocina
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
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
class CocinaViewModelTest {

    private fun comanda(id: Long, estado: EstadoCocina = EstadoCocina.PENDIENTE, mesa: String = "Mesa $id") =
        ComandaCocina(id, mesa, estado, null, listOf(ItemCocina("Latte", 1, null, agregado = false)))

    private val cambio = CambioCocina("COMANDA_ESTADO_CAMBIADO", null, Instant.parse("2026-11-22T20:15:03Z"))

    private val dispatcher = UnconfinedTestDispatcher()
    private val repo = RepositorioFalso()
    private lateinit var vm: CocinaViewModel

    @Before
    fun iniciar() {
        Dispatchers.setMain(dispatcher)
        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(1), comanda(2)))
        vm = CocinaViewModel(repo)
    }

    @After
    fun detener() = Dispatchers.resetMain()

    private val estado get() = vm.estado.value

    @Test
    fun `al abrir carga las comandas en el orden del servidor`() {
        assertEquals(listOf(1L, 2L), estado.comandas.map { it.id })
        assertEquals(1, repo.consultas)
        assertFalse(estado.cargando)
        assertNull(estado.error)
    }

    @Test
    fun `mientras carga por primera vez el estado es cargando`() {
        val espera = CompletableDeferred<ResultadoCatalogo<List<ComandaCocina>>>()
        repo.enEspera = espera
        val otro = CocinaViewModel(repo)
        assertTrue(otro.estado.value.cargando)

        espera.complete(ResultadoCatalogo.Exito(listOf(comanda(5))))

        assertFalse(otro.estado.value.cargando)
        assertEquals(listOf(5L), otro.estado.value.comandas.map { it.id })
    }

    @Test
    fun `un cambio vuelve a pedir la lista y refleja el nuevo estado sin indicador de carga`() {
        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(1, EstadoCocina.EN_PREPARACION), comanda(2), comanda(3)))

        vm.alCambiar(cambio)

        assertEquals(2, repo.consultas)
        assertFalse(estado.cargando)
        assertEquals(listOf(1L, 2L, 3L), estado.comandas.map { it.id })
        assertEquals(EstadoCocina.EN_PREPARACION, estado.comandas.first().estado)
    }

    @Test
    fun `una comanda cerrada desaparece de la lista`() {
        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(2)))

        vm.alCambiar(cambio)

        assertEquals(listOf(2L), estado.comandas.map { it.id })
    }

    @Test
    fun `un fallo en una actualizacion en silencio conserva la lista y no avisa`() {
        repo.resultado = ResultadoCatalogo.SinConexion

        vm.alCambiar(cambio)

        assertEquals(listOf(1L, 2L), estado.comandas.map { it.id })
        assertNull(estado.error)
    }

    @Test
    fun `un cambio que llega durante una consulta la repite al terminar`() {
        val primera = CompletableDeferred<ResultadoCatalogo<List<ComandaCocina>>>()
        repo.enEspera = primera
        val otro = CocinaViewModel(repo) // consulta 2: queda esperando
        val antes = repo.consultas

        otro.alCambiar(cambio) // llega mientras se consulta
        assertEquals(antes, repo.consultas) // no se lanza otra en paralelo

        repo.enEspera = null
        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(9, EstadoCocina.LISTA)))
        primera.complete(ResultadoCatalogo.Exito(listOf(comanda(9))))

        // La segunda consulta (la repetida) deja la lista con el estado más nuevo.
        assertEquals(antes + 1, repo.consultas)
        assertEquals(EstadoCocina.LISTA, otro.estado.value.comandas.single().estado)
        assertFalse(otro.estado.value.cargando)
    }

    @Test
    fun `los errores de la primera carga se traducen y reintentar recupera la lista`() {
        repo.resultado = ResultadoCatalogo.ErrorDelServidor
        val otro = CocinaViewModel(repo)
        assertEquals(ErrorCocina.ErrorDelServidor, otro.estado.value.error)

        repo.resultado = ResultadoCatalogo.SinConexion
        otro.cargar()
        assertEquals(ErrorCocina.SinConexion, otro.estado.value.error)

        repo.resultado = ResultadoCatalogo.SinPermiso("No")
        otro.cargar()
        assertEquals(ErrorCocina.SinPermiso("No"), otro.estado.value.error)

        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(1)))
        otro.cargar()
        assertNull(otro.estado.value.error)
        assertEquals(1, otro.estado.value.comandas.size)
    }

    @Test
    fun `una sesion invalida no muestra error porque el cliente cierra la sesion`() {
        repo.resultado = ResultadoCatalogo.SesionInvalida
        val otro = CocinaViewModel(repo)

        assertNull(otro.estado.value.error)
        assertFalse(otro.estado.value.cargando)
    }

    @Test
    fun `una lista vacia no es un error`() {
        repo.resultado = ResultadoCatalogo.Exito(emptyList())
        vm.alCambiar(cambio)

        assertTrue(estado.comandas.isEmpty())
        assertNull(estado.error)
    }

    // ------------------------------------------------------------ medición (SCRUM-93)

    private fun t(ms: Long) = Instant.ofEpochMilli(1_000_000L + ms)

    @Test
    fun `con medidor cada cambio se mide cuando la lista nueva esta en pantalla`() {
        var ahora = t(400)
        val medidor = MedidorCocina(reloj = { ahora })
        val conMedidor = CocinaViewModel(repo, medidor)

        conMedidor.alCambiar(CambioCocina("COMANDA_ESTADO_CAMBIADO", t(0), t(150)))

        assertEquals(1, medidor.cantidad())
        assertEquals(400L, medidor.muestras().single().totalMs)
        assertEquals(250L, medidor.muestras().single().actualizacionMs)
        ahora = t(900) // no se vuelve a medir por sí solo
        assertEquals(1, medidor.cantidad())
    }

    @Test
    fun `un cambio que llega durante la consulta se mide despues de la consulta repetida`() {
        var ahora = t(200)
        val medidor = MedidorCocina(reloj = { ahora })
        val primera = CompletableDeferred<ResultadoCatalogo<List<ComandaCocina>>>()
        repo.enEspera = primera
        val otro = CocinaViewModel(repo, medidor)

        otro.alCambiar(CambioCocina("COMANDA_MODIFICADA", t(0), t(100)))
        assertEquals(0, medidor.cantidad()) // todavía no está en pantalla

        repo.enEspera = null
        ahora = t(700)
        primera.complete(ResultadoCatalogo.Exito(listOf(comanda(1))))

        // La primera consulta no lo cubría; la repetida sí, y a esa hora se mide.
        assertEquals(1, medidor.cantidad())
        assertEquals(700L, medidor.muestras().single().totalMs)
    }

    @Test
    fun `si la actualizacion falla el cambio no se mide`() {
        val medidor = MedidorCocina()
        val conMedidor = CocinaViewModel(repo, medidor)
        repo.resultado = ResultadoCatalogo.SinConexion

        conMedidor.alCambiar(CambioCocina("COMANDA_ESTADO_CAMBIADO", t(0), t(10)))

        assertEquals(0, medidor.cantidad())
    }

    @Test
    fun `sin medidor alCambiar funciona igual`() {
        vm.alCambiar(cambio)

        assertEquals(2, repo.consultas)
    }

    // ------------------------------------------------------------ revisión del PR #25

    @Test
    fun `nunca hay dos consultas a la vez aunque lleguen varios cambios seguidos`() {
        val espera = CompletableDeferred<ResultadoCatalogo<List<ComandaCocina>>>()
        repo.enEspera = espera
        val otro = CocinaViewModel(repo)

        repeat(5) { otro.alCambiar(cambio) }
        repo.enEspera = null
        espera.complete(ResultadoCatalogo.Exito(listOf(comanda(1))))

        assertEquals(1, repo.maxActivas)
    }

    @Test
    fun `una respuesta vieja no pisa la nueva`() {
        val vieja = CompletableDeferred<ResultadoCatalogo<List<ComandaCocina>>>()
        repo.enEspera = vieja
        val otro = CocinaViewModel(repo)
        otro.alCambiar(cambio) // llega un cambio mientras la consulta vieja sigue en curso

        repo.enEspera = null
        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(1, EstadoCocina.LISTA)))
        vieja.complete(ResultadoCatalogo.Exito(listOf(comanda(1, EstadoCocina.PENDIENTE))))

        assertEquals(EstadoCocina.LISTA, otro.estado.value.comandas.single().estado)
    }

    @Test
    fun `si falla la consulta encolada durante la carga inicial se reintenta sola`() {
        val inicial = CompletableDeferred<ResultadoCatalogo<List<ComandaCocina>>>()
        repo.enEspera = inicial
        val otro = CocinaViewModel(repo)
        otro.alCambiar(cambio)
        repo.enEspera = null
        repo.resultado = ResultadoCatalogo.ErrorDelServidor
        inicial.complete(ResultadoCatalogo.Exito(emptyList()))
        assertTrue(otro.estado.value.desactualizada)

        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(3)))
        dispatcher.scheduler.advanceTimeBy(1_000)
        dispatcher.scheduler.runCurrent()

        assertEquals(listOf(3L), otro.estado.value.comandas.map { it.id })
        assertFalse(otro.estado.value.desactualizada)
    }

    @Test
    fun `los reintentos se suspenden al salir de cocina y se reanudan al volver`() {
        repo.resultado = ResultadoCatalogo.SinConexion
        vm.alCambiar(cambio)
        vm.pausarActualizaciones()
        val antes = repo.consultas

        dispatcher.scheduler.advanceTimeBy(30_000)
        dispatcher.scheduler.runCurrent()
        vm.alCambiar(cambio)
        assertEquals(antes, repo.consultas)

        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(3)))
        vm.reanudarActualizaciones()
        assertEquals(antes + 1, repo.consultas)
        assertFalse(estado.desactualizada)
    }

    @Test
    fun `si una actualizacion en silencio falla avisa que esta desactualizada y reintenta sola con esperas crecientes`() {
        repo.resultado = ResultadoCatalogo.SinConexion
        vm.alCambiar(cambio)
        assertTrue(estado.desactualizada)
        assertEquals(listOf(1L, 2L), estado.comandas.map { it.id }) // conserva la última lista
        assertEquals(2, repo.consultas)

        dispatcher.scheduler.advanceTimeBy(999)
        dispatcher.scheduler.runCurrent()
        assertEquals(2, repo.consultas) // aún no
        dispatcher.scheduler.advanceTimeBy(1)
        dispatcher.scheduler.runCurrent()
        assertEquals(3, repo.consultas) // primer reintento a 1 s; sigue fallando

        dispatcher.scheduler.advanceTimeBy(1_999)
        dispatcher.scheduler.runCurrent()
        assertEquals(3, repo.consultas) // la siguiente espera es de 2 s
        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(3, EstadoCocina.LISTA)))
        dispatcher.scheduler.advanceTimeBy(1)
        dispatcher.scheduler.runCurrent()

        assertEquals(4, repo.consultas)
        assertFalse(estado.desactualizada)
        assertEquals(listOf(3L), estado.comandas.map { it.id })

        dispatcher.scheduler.advanceTimeBy(120_000) // ya no reintenta
        dispatcher.scheduler.runCurrent()
        assertEquals(4, repo.consultas)
    }

    @Test
    fun `un error del servidor tambien se reintenta`() {
        repo.resultado = ResultadoCatalogo.ErrorDelServidor
        vm.alCambiar(cambio)
        assertTrue(estado.desactualizada)

        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(7)))
        dispatcher.scheduler.advanceTimeBy(1_000)
        dispatcher.scheduler.runCurrent()

        assertFalse(estado.desactualizada)
        assertEquals(listOf(7L), estado.comandas.map { it.id })
    }

    @Test
    fun `un evento nuevo cancela la espera y consulta de inmediato`() {
        repo.resultado = ResultadoCatalogo.SinConexion
        vm.alCambiar(cambio)
        val antes = repo.consultas
        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(8)))

        vm.alCambiar(cambio)

        assertEquals(antes + 1, repo.consultas)
        assertFalse(estado.desactualizada)
        dispatcher.scheduler.advanceTimeBy(60_000)
        dispatcher.scheduler.runCurrent()
        assertEquals(antes + 1, repo.consultas) // el reintento anterior ya no corre
    }

    @Test
    fun `un fallo que no se arregla reintentando no se reintenta ni marca desactualizada`() {
        repo.resultado = ResultadoCatalogo.SinPermiso("No")
        vm.alCambiar(cambio)
        val antes = repo.consultas

        dispatcher.scheduler.advanceTimeBy(120_000)
        dispatcher.scheduler.runCurrent()

        assertEquals(antes, repo.consultas)
        assertFalse(estado.desactualizada)
    }

    @Test
    fun `un fallo de la primera carga no reintenta solo, muestra el error con su boton`() {
        repo.resultado = ResultadoCatalogo.SinConexion
        val otro = CocinaViewModel(repo)
        val antes = repo.consultas

        dispatcher.scheduler.advanceTimeBy(120_000)
        dispatcher.scheduler.runCurrent()

        assertEquals(ErrorCocina.SinConexion, otro.estado.value.error)
        assertEquals(antes, repo.consultas)
    }

    // ------------------------------------------------------------ alertas (5.1.1, SCRUM-132)

    private fun alertaPendiente(de: CocinaViewModel = vm): Int? = runBlocking {
        withTimeoutOrNull(50) { de.alertas.first() }
    }

    private fun conItems(id: Long, vararg items: ItemCocina) =
        ComandaCocina(id, "Mesa $id", EstadoCocina.EN_PREPARACION, null, items.toList())

    @Test
    fun `la primera carga no alerta aunque todo sea nuevo`() {
        assertTrue(estado.avisos.isEmpty())
        assertNull(alertaPendiente())
    }

    @Test
    fun `una comanda que llega alerta, resalta su tarjeta y pide el tono`() {
        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(1), comanda(2), comanda(3)))

        vm.alCambiar(cambio)

        assertEquals(listOf(NovedadCocina.ComandaNueva(3, "Mesa 3")), estado.avisos.map { it.novedad })
        assertEquals(setOf(3L), estado.resaltadas)
        assertEquals(1, alertaPendiente())
    }

    @Test
    fun `un producto agregado o eliminado de una comanda en cocina alerta`() {
        val latte = ItemCocina("Latte", 1, null, agregado = false, id = 10)
        val te = ItemCocina("Té", 1, null, agregado = true, id = 11)
        repo.resultado = ResultadoCatalogo.Exito(listOf(conItems(1, latte)))
        val otro = CocinaViewModel(repo)

        repo.resultado = ResultadoCatalogo.Exito(listOf(conItems(1, latte, te)))
        otro.alCambiar(cambio)
        val eliminado = latte.copy(eliminado = true)
        repo.resultado = ResultadoCatalogo.Exito(listOf(conItems(1, te, eliminado)))
        otro.alCambiar(cambio)

        assertEquals(
            listOf(
                NovedadCocina.ProductoEliminado(1, "Mesa 1", eliminado),
                NovedadCocina.ProductoAgregado(1, "Mesa 1", te),
            ),
            otro.estado.value.avisos.map { it.novedad },
        )
    }

    @Test
    fun `las alertas se quitan solas sin que el cocinero haga nada`() {
        val otro = CocinaViewModel(repo, duracionAvisoMs = 5_000)
        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(1), comanda(2), comanda(3)))
        otro.alCambiar(cambio)
        assertEquals(1, otro.estado.value.avisos.size)

        dispatcher.scheduler.advanceTimeBy(4_999)
        dispatcher.scheduler.runCurrent()
        assertEquals(1, otro.estado.value.avisos.size)
        dispatcher.scheduler.advanceTimeBy(1)
        dispatcher.scheduler.runCurrent()

        assertTrue(otro.estado.value.avisos.isEmpty())
        assertTrue(otro.estado.value.resaltadas.isEmpty())
    }

    @Test
    fun `tocar una alerta la oculta antes de tiempo`() {
        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(1), comanda(2), comanda(3)))
        vm.alCambiar(cambio)

        vm.descartarAviso(estado.avisos.single().id)

        assertTrue(estado.avisos.isEmpty())
    }

    @Test
    fun `se muestran como maximo cinco alertas, la mas reciente primero`() {
        val lista = (1L..2L).map { comanda(it) }.toMutableList()
        for (id in 3L..9L) {
            lista += comanda(id)
            repo.resultado = ResultadoCatalogo.Exito(lista.toList())
            vm.alCambiar(cambio)
        }

        assertEquals(listOf(9L, 8L, 7L, 6L, 5L), estado.avisos.map { it.novedad.comandaId })
    }

    @Test
    fun `tras un fallo, lo que cambio mientras tanto alerta al recuperarse`() {
        repo.resultado = ResultadoCatalogo.SinConexion
        vm.alCambiar(cambio)
        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(1), comanda(2), comanda(4)))

        dispatcher.scheduler.advanceTimeBy(1_000)
        dispatcher.scheduler.runCurrent()

        assertEquals(listOf(4L), estado.avisos.map { it.novedad.comandaId })
    }

    @Test
    fun `el respaldo periodico relee la lista pero no se mide`() {
        val medidor = MedidorCocina()
        val conMedidor = CocinaViewModel(repo, medidor)
        val antes = repo.consultas

        conMedidor.alCambiar(CambioCocina(CambioCocina.RESPALDO, null, t(0)))

        assertEquals(antes + 1, repo.consultas)
        assertEquals(0, medidor.cantidad())
    }

    // ------------------------------------------------------------------ 5.2.1: avanzar el estado (SCRUM-149)

    private fun vmConPermiso(puede: Boolean = true) = CocinaViewModel(repo, puedeCambiarEstado = puede)

    @Test
    fun `iniciar la preparacion pide en preparacion y vuelve a leer la lista del servidor`() {
        val otro = vmConPermiso()
        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(1, EstadoCocina.EN_PREPARACION), comanda(2)))
        val antes = repo.consultas

        otro.avanzar(1, EstadoCocina.EN_PREPARACION)

        assertEquals(listOf(1L to EstadoCocina.EN_PREPARACION), repo.avances)
        assertEquals(antes + 1, repo.consultas)
        assertEquals(EstadoCocina.EN_PREPARACION, otro.estado.value.comandas.first().estado)
        assertTrue(otro.estado.value.avanzando.isEmpty())
        assertNull(otro.estado.value.errorAvance)
    }

    @Test
    fun `marcar como lista pide lista desde en preparacion`() {
        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(1, EstadoCocina.EN_PREPARACION)))
        val otro = vmConPermiso()

        otro.avanzar(1, EstadoCocina.LISTA)

        assertEquals(listOf(1L to EstadoCocina.LISTA), repo.avances)
    }

    @Test
    fun `un toque en iniciar que llega despues del cambio no marca como lista`() {
        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(1, EstadoCocina.EN_PREPARACION)))
        val otro = vmConPermiso()

        otro.avanzar(1, EstadoCocina.EN_PREPARACION)

        assertTrue(repo.avances.isEmpty())
        assertEquals(ErrorAvance.YaCambio, otro.estado.value.errorAvance)
    }

    @Test
    fun `una comanda lista ya no avanza y una desconocida tampoco`() {
        repo.resultado = ResultadoCatalogo.Exito(listOf(comanda(1, EstadoCocina.LISTA)))
        val otro = vmConPermiso()

        otro.avanzar(1, EstadoCocina.EN_PREPARACION)
        otro.avanzar(99, EstadoCocina.EN_PREPARACION)

        assertTrue(repo.avances.isEmpty())
    }

    @Test
    fun `sin permiso de cocina no se envia ningun cambio`() {
        val otro = vmConPermiso(puede = false)

        assertFalse(otro.estado.value.puedeCambiarEstado)
        otro.avanzar(1, EstadoCocina.EN_PREPARACION)

        assertTrue(repo.avances.isEmpty())
    }

    @Test
    fun `un segundo toque mientras el primero esta en camino no envia otro cambio`() {
        val otro = vmConPermiso()
        val espera = CompletableDeferred<ResultadoCatalogo<Unit>>()
        repo.avanceEnEspera = espera

        otro.avanzar(1, EstadoCocina.EN_PREPARACION)
        assertEquals(setOf(1L), otro.estado.value.avanzando)
        otro.avanzar(1, EstadoCocina.EN_PREPARACION)

        assertEquals(1, repo.avances.size)
        espera.complete(ResultadoCatalogo.Exito(Unit))
        assertTrue(otro.estado.value.avanzando.isEmpty())
    }

    @Test
    fun `un rechazo por estado viejo avisa y relee la lista`() {
        val otro = vmConPermiso()
        repo.resultadoAvance = ResultadoCatalogo.DatosInvalidos("ya no", emptyMap())
        val antes = repo.consultas

        otro.avanzar(1, EstadoCocina.EN_PREPARACION)

        assertEquals(ErrorAvance.YaCambio, otro.estado.value.errorAvance)
        assertEquals(antes + 1, repo.consultas)
    }

    @Test
    fun `un conflicto tambien se explica como cambio previo`() {
        val otro = vmConPermiso()
        repo.resultadoAvance = ResultadoCatalogo.Conflicto("x", emptyMap())

        otro.avanzar(1, EstadoCocina.EN_PREPARACION)

        assertEquals(ErrorAvance.YaCambio, otro.estado.value.errorAvance)
    }

    @Test
    fun `sin conexion el aviso queda, la lista se conserva y no se relee`() {
        val otro = vmConPermiso()
        repo.resultadoAvance = ResultadoCatalogo.SinConexion
        val antes = repo.consultas

        otro.avanzar(1, EstadoCocina.EN_PREPARACION)

        assertEquals(ErrorAvance.SinConexion, otro.estado.value.errorAvance)
        assertEquals(antes, repo.consultas)
        assertEquals(listOf(1L, 2L), otro.estado.value.comandas.map { it.id })
        assertTrue(otro.estado.value.avanzando.isEmpty())
    }

    @Test
    fun `permiso denegado muestra el mensaje del servidor y 404 relee la lista`() {
        val otro = vmConPermiso()
        repo.resultadoAvance = ResultadoCatalogo.SinPermiso("Sin permiso")
        otro.avanzar(1, EstadoCocina.EN_PREPARACION)
        assertEquals(ErrorAvance.SinPermiso("Sin permiso"), otro.estado.value.errorAvance)

        repo.resultadoAvance = ResultadoCatalogo.NoEncontrado
        otro.avanzar(1, EstadoCocina.EN_PREPARACION)
        assertEquals(ErrorAvance.NoExiste, otro.estado.value.errorAvance)
    }

    @Test
    fun `lograr un avance quita el aviso de error anterior y descartarlo lo oculta`() {
        val otro = vmConPermiso()
        repo.resultadoAvance = ResultadoCatalogo.ErrorDelServidor
        otro.avanzar(1, EstadoCocina.EN_PREPARACION)
        assertEquals(ErrorAvance.ErrorDelServidor, otro.estado.value.errorAvance)

        otro.descartarErrorAvance()
        assertNull(otro.estado.value.errorAvance)

        repo.resultadoAvance = ResultadoCatalogo.ErrorDelServidor
        otro.avanzar(1, EstadoCocina.EN_PREPARACION)
        repo.resultadoAvance = ResultadoCatalogo.Exito(Unit)
        otro.avanzar(1, EstadoCocina.EN_PREPARACION)
        assertNull(otro.estado.value.errorAvance)
    }

    private class RepositorioFalso : CocinaRepository {
        var resultado: ResultadoCatalogo<List<ComandaCocina>> = ResultadoCatalogo.Exito(emptyList())
        var enEspera: CompletableDeferred<ResultadoCatalogo<List<ComandaCocina>>>? = null
        var consultas = 0
        var activas = 0
        var maxActivas = 0

        /** Cada avance pedido (id, destino), en orden. */
        val avances = ArrayList<Pair<Long, EstadoCocina>>()
        var resultadoAvance: ResultadoCatalogo<Unit> = ResultadoCatalogo.Exito(Unit)
        var avanceEnEspera: CompletableDeferred<ResultadoCatalogo<Unit>>? = null

        override suspend fun cambiarPreparacion(id: Long, destino: EstadoCocina): ResultadoCatalogo<Unit> {
            avances.add(id to destino)
            return avanceEnEspera?.await() ?: resultadoAvance
        }

        override suspend fun consultar(): ResultadoCatalogo<List<ComandaCocina>> {
            consultas++
            activas++
            maxActivas = maxOf(maxActivas, activas)
            try {
                return enEspera?.await() ?: resultado
            } finally {
                activas--
            }
        }
    }
}
