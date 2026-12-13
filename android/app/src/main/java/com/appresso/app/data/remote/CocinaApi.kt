package com.appresso.app.data.remote

import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.Path

/**
 * Comandas activas para la pantalla de cocina (HU 3.3.1, SCRUM-88). Contrato en docs/api-menu-cocina.md.
 * Lo consultan administrador, mesero, cajero y cocinero; el cliente recibe 403.
 */
interface CocinaApi {

    /** Comandas enviadas, en preparación o listas, de la más antigua a la más reciente por hora de envío. */
    @GET("api/comandas/cocina")
    suspend fun consultar(): Response<List<ComandaCocinaDto>>

    /**
     * Inicia la preparación (`EN_PREPARACION`) o termina (`LISTA`) una comanda (5.2.1, RF-25). Solo cocinero y
     * administrador; cualquier otra transición responde 400. Contrato en docs/api-comandas.md.
     */
    @PATCH("api/comandas/{id}/preparacion")
    suspend fun cambiarPreparacion(
        @Path("id") id: Long,
        @Body solicitud: CambioEstadoDto,
    ): Response<PreparacionRespuestaDto>
}

/** Lo único que cocina necesita de la respuesta: la comanda y su estado ya confirmado por el servidor. */
@Serializable
data class PreparacionRespuestaDto(val id: Long, val estado: String)

@Serializable
data class ComandaCocinaDto(
    val id: Long,
    val mesaId: Long? = null,
    val mesa: String,
    /** Valor interno: `ENVIADA`, `EN_PREPARACION` o `LISTA`. */
    val estado: String,
    val estadoCocina: String? = null,
    /** Instante ISO-8601 (UTC). */
    val fechaEnvio: String? = null,
    val items: List<ItemCocinaDto> = emptyList(),
)

@Serializable
data class ItemCocinaDto(
    /** Id de la línea (o de la constancia, si fue eliminado). Desde 5.1.1. */
    val id: Long? = null,
    val productoId: Long? = null,
    val producto: String,
    val cantidad: Int,
    val observaciones: String? = null,
    val agregadoDespuesDeEnvio: Boolean = false,
    /** Quitado después del envío: cocina lo marca «Eliminado» (5.1.1). */
    val eliminado: Boolean = false,
)
