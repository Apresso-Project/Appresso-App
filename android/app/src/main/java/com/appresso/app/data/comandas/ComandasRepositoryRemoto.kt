package com.appresso.app.data.comandas

import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.catalogo.ejecutarConsulta
import com.appresso.app.data.remote.AgregarProductosDto
import com.appresso.app.data.remote.CambioEstadoDto
import com.appresso.app.data.remote.CancelarComandaDto
import com.appresso.app.data.remote.ComandaDto
import com.appresso.app.data.remote.ComandasApi
import com.appresso.app.data.remote.ComandaResumenDto
import com.appresso.app.data.remote.CrearComandaDto
import com.appresso.app.data.remote.CrearMesaDto
import com.appresso.app.data.remote.ItemComandaDto
import com.appresso.app.data.remote.LineaComandaDto
import com.appresso.app.data.remote.MesaDto
import com.appresso.app.data.remote.VincularClienteDto
import kotlinx.serialization.SerializationException

/**
 * Habla con `/api/mesas` y `/api/comandas` (docs/api-comandas.md). El token y el cierre de sesión ante
 * un 401 los maneja el cliente HTTP compartido.
 */
class ComandasRepositoryRemoto(private val api: ComandasApi) : ComandasRepository {

    override suspend fun listarMesas(): ResultadoCatalogo<List<Mesa>> =
        ejecutarConsulta({ api.listarMesas() }) { mesas -> mesas.map { it.aMesa() } }

    override suspend fun crearMesa(nombre: String): ResultadoCatalogo<Mesa> =
        ejecutarConsulta({ api.crearMesa(CrearMesaDto(nombre.trim())) }) { it.aMesa() }

    override suspend fun crearComanda(comanda: NuevaComanda): ResultadoCatalogo<Comanda> =
        ejecutarConsulta({ api.crearComanda(comanda.aDto()) }) { it.aComanda() }

    override suspend fun consultarComanda(id: Long): ResultadoCatalogo<Comanda> =
        ejecutarConsulta({ api.consultarComanda(id) }) { it.aComanda() }

    override suspend fun confirmar(id: Long): ResultadoCatalogo<Comanda> =
        ejecutarConsulta({ api.confirmar(id) }) { it.aComanda() }

    override suspend fun listarDelDia(estado: EstadoComanda?, mesaId: Long?): ResultadoCatalogo<List<ComandaResumen>> =
        ejecutarConsulta({ api.listarDelDia(estado?.name, mesaId) }) { filas -> filas.map { it.aResumen() } }

    override suspend fun listarListasParaEntrega(): ResultadoCatalogo<List<ComandaResumen>> =
        ejecutarConsulta({ api.listarListasParaEntrega() }) { filas -> filas.map { it.aResumen() } }

    override suspend fun vincularCliente(id: Long, documento: String): ResultadoCatalogo<ClienteVinculado?> =
        ejecutarConsulta(
            { api.vincularCliente(id, VincularClienteDto(documento)) },
            noEncontrado = { error ->
                if (error?.mensaje == "Cliente no encontrado") ResultadoCatalogo.Exito(null)
                else ResultadoCatalogo.NoEncontrado
            },
        ) {
            if (it.comandaId != id) throw SerializationException("La ficha pertenece a otra comanda")
            ClienteVinculado(
                it.clienteId, it.nombre, it.apellido, it.puntos,
                it.recompensas.map { premio ->
                    RecompensaDisponible(premio.id, premio.nombre, premio.descripcion, premio.costoPuntos)
                },
            )
        }

    override suspend fun cambiarEstado(id: Long, estado: EstadoComanda): ResultadoCatalogo<Comanda> =
        ejecutarConsulta({ api.cambiarEstado(id, CambioEstadoDto(estado.name)) }) { it.aComanda() }

    override suspend fun agregarProductos(id: Long, items: List<ItemPedido>): ResultadoCatalogo<Comanda> =
        ejecutarConsulta({ api.agregarProductos(id, AgregarProductosDto(items.map { it.aDto() })) }) { it.aComanda() }

    override suspend fun quitarLinea(id: Long, lineaId: Long): ResultadoCatalogo<Comanda> =
        ejecutarConsulta({ api.quitarLinea(id, lineaId) }) { it.aComanda() }

    override suspend fun cancelar(id: Long, motivo: String?): ResultadoCatalogo<Comanda> =
        ejecutarConsulta({ api.cancelar(id, CancelarComandaDto(motivo?.trim()?.takeIf(String::isNotEmpty))) }) {
            it.aComanda()
        }
}

private fun ComandaResumenDto.aResumen() =
    ComandaResumen(id, mesaId, mesaNombre, estadoComanda(estado), total)

/** Un estado desconocido se muestra como ocupada: así nadie intenta abrir una comanda en ella. */
private fun MesaDto.aMesa() = Mesa(
    id = id,
    nombre = nombre,
    estado = if (estado == "DISPONIBLE") EstadoMesa.DISPONIBLE else EstadoMesa.OCUPADA,
    comandaActivaId = comandaActivaId,
)

private fun NuevaComanda.aDto() = CrearComandaDto(
    mesaId = mesaId,
    items = items.map { it.aDto() },
    clienteId = clienteId,
    recompensaId = recompensaId,
    totalEsperado = totalEsperado,
)

private fun ItemPedido.aDto() =
    ItemComandaDto(productoId, cantidad, observaciones?.trim()?.takeIf(String::isNotEmpty))

/**
 * Un estado que la app no conoce no debería llegar (el backend solo tiene estos cinco); si llega, es
 * un cuerpo inválido y se trata como error del servidor.
 */
private fun ComandaDto.aComanda() = Comanda(
    id = id,
    mesaId = mesaId,
    mesaNombre = mesaNombre,
    estado = estadoComanda(estado),
    lineas = lineas.map { it.aLinea() },
    subtotal = subtotal,
    descuento = descuento,
    total = total,
    clienteId = clienteId,
)

private fun estadoComanda(valor: String): EstadoComanda =
    EstadoComanda.entries.firstOrNull { it.name == valor }
        ?: throw SerializationException("Estado de comanda desconocido: $valor")

private fun LineaComandaDto.aLinea() = LineaComanda(
    productoId = productoId,
    productoNombre = productoNombre,
    cantidad = cantidad,
    precioUnitario = precioUnitario,
    subtotal = subtotal,
    observaciones = observaciones?.trim()?.takeIf { it.isNotEmpty() },
    id = id,
    agregadoDespuesDeEnvio = agregadoDespuesDeEnvio,
)
