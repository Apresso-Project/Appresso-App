package com.appresso.app.data.cocina

import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.catalogo.ejecutarConsulta
import com.appresso.app.data.remote.CambioEstadoDto
import com.appresso.app.data.remote.CocinaApi
import com.appresso.app.data.remote.ComandaCocinaDto
import com.appresso.app.data.remote.ItemCocinaDto
import java.time.DateTimeException
import java.time.Instant

/**
 * Habla con `GET /api/comandas/cocina` (docs/api-menu-cocina.md) y con `PATCH /api/comandas/{id}/preparacion`
 * (docs/api-comandas.md).
 */
class CocinaRepositoryRemoto(private val api: CocinaApi) : CocinaRepository {

    override suspend fun consultar(): ResultadoCatalogo<List<ComandaCocina>> =
        ejecutarConsulta({ api.consultar() }) { comandas -> comandas.mapNotNull { it.aComanda() } }

    override suspend fun cambiarPreparacion(id: Long, destino: EstadoCocina): ResultadoCatalogo<Unit> {
        val estado = when (destino) {
            EstadoCocina.EN_PREPARACION -> "EN_PREPARACION"
            EstadoCocina.LISTA -> "LISTA"
            // Nunca se pide: «pendiente» no es un destino de cocina. No se llama al servidor.
            EstadoCocina.PENDIENTE -> return ResultadoCatalogo.DatosInvalidos("Destino no permitido desde cocina", emptyMap())
        }
        return ejecutarConsulta({ api.cambiarPreparacion(id, CambioEstadoDto(estado)) }) { }
    }
}

/** Un estado que cocina no conoce (no debería llegar) deja fuera la comanda en vez de inventarle uno. */
private fun ComandaCocinaDto.aComanda(): ComandaCocina? {
    val estadoCocina = when (estado) {
        "ENVIADA" -> EstadoCocina.PENDIENTE
        "EN_PREPARACION" -> EstadoCocina.EN_PREPARACION
        "LISTA" -> EstadoCocina.LISTA
        else -> return null
    }
    return ComandaCocina(
        id = id,
        mesa = mesa,
        estado = estadoCocina,
        fechaEnvio = fechaEnvio?.let(::leerInstante),
        items = items.map { it.aItem() },
    )
}

private fun ItemCocinaDto.aItem() = ItemCocina(
    producto = producto,
    cantidad = cantidad,
    observaciones = observaciones?.trim()?.takeIf { it.isNotEmpty() },
    // Un producto eliminado ya no se prepara: no se resalta además como agregado.
    agregado = agregadoDespuesDeEnvio && !eliminado,
    eliminado = eliminado,
    id = id,
)

private fun leerInstante(texto: String): Instant? = try {
    Instant.parse(texto)
} catch (e: DateTimeException) {
    null
}
