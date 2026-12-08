package com.appresso.app.ui.comandas

import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.comandas.ClienteVinculado
import com.appresso.app.data.comandas.Comanda
import com.appresso.app.data.comandas.ComandaResumen
import com.appresso.app.data.comandas.ComandasRepository
import com.appresso.app.data.comandas.EstadoComanda
import com.appresso.app.data.comandas.ItemPedido
import com.appresso.app.data.comandas.LineaComanda
import com.appresso.app.data.comandas.Mesa
import com.appresso.app.data.comandas.NuevaComanda
import com.appresso.app.data.menu.MenuCategoria
import com.appresso.app.data.menu.MenuRepository
import java.math.BigDecimal

/** Repositorio de comandas en memoria: responde lo que cada prueba prepara y anota lo que se le pidió. */
internal class ComandasFalso : ComandasRepository {
    var mesas: ResultadoCatalogo<List<Mesa>> = ResultadoCatalogo.Exito(emptyList())
    var creada: ResultadoCatalogo<Mesa> = ResultadoCatalogo.ErrorDelServidor
    var comandaCreada: ResultadoCatalogo<Comanda> = ResultadoCatalogo.ErrorDelServidor
    var comandaConsultada: ResultadoCatalogo<Comanda> = ResultadoCatalogo.NoEncontrado
    var alConfirmar: suspend () -> ResultadoCatalogo<Comanda> = { ResultadoCatalogo.ErrorDelServidor }
    var alListar: suspend (EstadoComanda?, Long?) -> ResultadoCatalogo<List<ComandaResumen>> =
        { _, _ -> ResultadoCatalogo.Exito(emptyList()) }
    var alListarListas: suspend () -> ResultadoCatalogo<List<ComandaResumen>> =
        { ResultadoCatalogo.Exito(emptyList()) }
    var clienteVinculado: ResultadoCatalogo<ClienteVinculado?> = ResultadoCatalogo.Exito(null)

    val nombresCreados = mutableListOf<String>()
    val comandasCreadas = mutableListOf<NuevaComanda>()
    val comandasConsultadas = mutableListOf<Long>()
    val confirmaciones = mutableListOf<Long>()
    val filtrosConsultados = mutableListOf<Pair<EstadoComanda?, Long?>>()
    val vinculaciones = mutableListOf<Pair<Long, String>>()
    val cambios = mutableListOf<Pair<Long, EstadoComanda>>()
    var consultasMesas = 0
    var consultasListas = 0

    override suspend fun listarMesas(): ResultadoCatalogo<List<Mesa>> {
        consultasMesas++
        return mesas
    }

    override suspend fun crearMesa(nombre: String): ResultadoCatalogo<Mesa> {
        nombresCreados += nombre
        return creada
    }

    override suspend fun crearComanda(comanda: NuevaComanda): ResultadoCatalogo<Comanda> {
        comandasCreadas += comanda
        return comandaCreada
    }

    override suspend fun consultarComanda(id: Long): ResultadoCatalogo<Comanda> {
        comandasConsultadas += id
        return comandaConsultada
    }

    override suspend fun confirmar(id: Long): ResultadoCatalogo<Comanda> {
        confirmaciones += id
        return alConfirmar()
    }

    override suspend fun listarDelDia(estado: EstadoComanda?, mesaId: Long?): ResultadoCatalogo<List<ComandaResumen>> {
        filtrosConsultados += estado to mesaId
        return alListar(estado, mesaId)
    }

    override suspend fun listarListasParaEntrega(): ResultadoCatalogo<List<ComandaResumen>> {
        consultasListas++
        return alListarListas()
    }

    override suspend fun vincularCliente(id: Long, documento: String): ResultadoCatalogo<ClienteVinculado?> {
        vinculaciones += id to documento
        return clienteVinculado
    }

    override suspend fun cambiarEstado(id: Long, estado: EstadoComanda): ResultadoCatalogo<Comanda> {
        cambios += id to estado
        return ResultadoCatalogo.ErrorDelServidor
    }

    // 4.2.2
    var productosAgregados: ResultadoCatalogo<Comanda> = ResultadoCatalogo.ErrorDelServidor
    var lineaQuitada: ResultadoCatalogo<Comanda> = ResultadoCatalogo.ErrorDelServidor
    var comandaCancelada: ResultadoCatalogo<Comanda> = ResultadoCatalogo.ErrorDelServidor
    val agregados = mutableListOf<Pair<Long, List<ItemPedido>>>()
    val lineasQuitadas = mutableListOf<Pair<Long, Long>>()
    val cancelaciones = mutableListOf<Pair<Long, String?>>()

    override suspend fun agregarProductos(id: Long, items: List<ItemPedido>): ResultadoCatalogo<Comanda> {
        agregados += id to items
        return productosAgregados
    }

    override suspend fun quitarLinea(id: Long, lineaId: Long): ResultadoCatalogo<Comanda> {
        lineasQuitadas += id to lineaId
        return lineaQuitada
    }

    override suspend fun cancelar(id: Long, motivo: String?): ResultadoCatalogo<Comanda> {
        cancelaciones += id to motivo
        return comandaCancelada
    }
}

internal class MenuFalso(var respuesta: ResultadoCatalogo<List<MenuCategoria>>) : MenuRepository {
    override suspend fun consultar() = respuesta
}

internal fun comanda(
    id: Long,
    estado: EstadoComanda,
    total: String = "0",
    lineas: List<LineaComanda> = emptyList(),
) = Comanda(
    id = id,
    mesaId = 3,
    mesaNombre = "Mesa 3",
    estado = estado,
    lineas = lineas,
    subtotal = BigDecimal(total),
    descuento = BigDecimal.ZERO,
    total = BigDecimal(total),
)

/** Una línea guardada de prueba (4.2.2). */
internal fun lineaGuardada(id: Long, productoId: Long, nombre: String, cantidad: Int = 1, precio: String = "1000") =
    LineaComanda(
        productoId = productoId,
        productoNombre = nombre,
        cantidad = cantidad,
        precioUnitario = BigDecimal(precio),
        subtotal = BigDecimal(precio).multiply(BigDecimal(cantidad)),
        observaciones = null,
        id = id,
    )
