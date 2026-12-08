package com.appresso.app.data.remote

import java.math.BigDecimal
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Mesas y comandas del backend (HU 4.1.1). Contrato en docs/api-comandas.md.
 *
 * - Mesas: listar, administrador y mesero; crear, solo administrador (403 a los demás).
 * - Comandas: crear, administrador y mesero; consultar y cambiar de estado, todo el personal (lo que
 *   cada rol puede poner lo decide el backend: transición inválida o rol que no corresponde → 400).
 */
interface ComandasApi {

    /** Mapa de mesas, ordenado por nombre sin distinguir mayúsculas. */
    @GET("api/mesas")
    suspend fun listarMesas(): Response<List<MesaDto>>

    /** 201 con la mesa `DISPONIBLE`; nombre vacío o largo → 400, repetido → 409 (`campos.nombre`). */
    @POST("api/mesas")
    suspend fun crearMesa(@Body solicitud: CrearMesaDto): Response<MesaDto>

    /** 201 con la comanda `PENDIENTE` y sus importes (subtotales, descuento y total). */
    @POST("api/comandas")
    suspend fun crearComanda(@Body solicitud: CrearComandaDto): Response<ComandaDto>

    @GET("api/comandas/{id}")
    suspend fun consultarComanda(@Path("id") id: Long): Response<ComandaDto>

    @GET("api/comandas")
    suspend fun listarDelDia(
        @Query("estado") estado: String?,
        @Query("mesaId") mesaId: Long?,
    ): Response<List<ComandaResumenDto>>

    @GET("api/comandas/listas")
    suspend fun listarListasParaEntrega(): Response<List<ComandaResumenDto>>

    @POST("api/comandas/{id}/confirmar")
    suspend fun confirmar(@Path("id") id: Long): Response<ComandaDto>

    @PUT("api/comandas/{id}/cliente")
    suspend fun vincularCliente(@Path("id") id: Long, @Body solicitud: VincularClienteDto): Response<ClienteVinculadoDto>

    /** Avanza la comanda un paso (p. ej. `ENVIADA` para mandarla a cocina). */
    @PATCH("api/comandas/{id}/estado")
    suspend fun cambiarEstado(@Path("id") id: Long, @Body solicitud: CambioEstadoDto): Response<ComandaDto>

    /**
     * Agrega productos a una comanda abierta (4.2.2). Las líneas que ya estaban no cambian; si la comanda
     * ya se envió, las nuevas llegan con `agregadoDespuesDeEnvio` y se descuentan del stock. Cerrada o sin
     * stock → 409; sin productos → 400.
     */
    @POST("api/comandas/{id}/productos")
    suspend fun agregarProductos(@Path("id") id: Long, @Body solicitud: AgregarProductosDto): Response<ComandaDto>

    /** Quita una línea mientras la cocina no ha empezado (`PENDIENTE` o `ENVIADA`); si no, o es la única, 409. */
    @DELETE("api/comandas/{id}/lineas/{lineaId}")
    suspend fun quitarLinea(@Path("id") id: Long, @Path("lineaId") lineaId: Long): Response<ComandaDto>

    /** Cancela (RF-63): queda `CERRADA`, la mesa se libera y vuelve el stock. Ya cerrada → 409. */
    @POST("api/comandas/{id}/cancelar")
    suspend fun cancelar(@Path("id") id: Long, @Body solicitud: CancelarComandaDto): Response<ComandaDto>
}

@Serializable
data class MesaDto(
    val id: Long,
    val nombre: String,
    /** `DISPONIBLE` u `OCUPADA`. */
    val estado: String,
    val comandaActivaId: Long? = null,
)

@Serializable
data class CrearMesaDto(val nombre: String)

/** `clienteId` y `recompensaId` son opcionales: si son null no se envían (el descuento exige cliente). */
@Serializable
data class CrearComandaDto(
    val mesaId: Long,
    val items: List<ItemComandaDto>,
    val clienteId: Long? = null,
    val recompensaId: Long? = null,
    @Serializable(with = PrecioSerializer::class) val totalEsperado: BigDecimal? = null,
)

@Serializable
data class ItemComandaDto(
    val productoId: Long,
    val cantidad: Int,
    val observaciones: String? = null,
)

@Serializable
data class CambioEstadoDto(val estado: String)

@Serializable
data class AgregarProductosDto(val items: List<ItemComandaDto>)

/** `motivo` opcional (hasta 200 caracteres): queda en el historial de la comanda. */
@Serializable
data class CancelarComandaDto(val motivo: String? = null)

/** Resumen para el listado del día. */
@Serializable
data class ComandaResumenDto(
    val id: Long,
    val mesaId: Long,
    val mesaNombre: String,
    val estado: String,
    @Serializable(with = PrecioSerializer::class) val total: BigDecimal,
    val fechaCreacion: String,
)

@Serializable
data class VincularClienteDto(val documento: String)

@Serializable
data class ClienteVinculadoDto(
    val comandaId: Long,
    val clienteId: Long,
    val nombre: String,
    val apellido: String,
    val puntos: Int,
    val recompensas: List<RecompensaDisponibleDto>,
)

@Serializable
data class RecompensaDisponibleDto(
    val id: Long,
    val nombre: String,
    val descripcion: String? = null,
    val tipo: String,
    @Serializable(with = PrecioSerializer::class) val valor: BigDecimal,
    val productoGratisId: Long? = null,
    val puntosMinimos: Int,
    val costoPuntos: Int,
)

/** Los importes usan [PrecioSerializer]: se leen exactos, sin pasar por Double. */
@Serializable
data class ComandaDto(
    val id: Long,
    val mesaId: Long,
    val mesaNombre: String,
    val meseroId: Long? = null,
    val clienteId: Long? = null,
    /** `PENDIENTE`, `ENVIADA`, `EN_PREPARACION`, `LISTA` o `CERRADA`. */
    val estado: String,
    val lineas: List<LineaComandaDto> = emptyList(),
    @Serializable(with = PrecioSerializer::class) val subtotal: BigDecimal,
    @Serializable(with = PrecioSerializer::class) val descuento: BigDecimal,
    @Serializable(with = PrecioSerializer::class) val total: BigDecimal,
    val fechaCreacion: String? = null,
    val fechaEnvio: String? = null,
)

@Serializable
data class LineaComandaDto(
    val id: Long? = null,
    val productoId: Long,
    val productoNombre: String,
    val cantidad: Int,
    @Serializable(with = PrecioSerializer::class) val precioUnitario: BigDecimal,
    @Serializable(with = PrecioSerializer::class) val subtotal: BigDecimal,
    val observaciones: String? = null,
    val agregadoDespuesDeEnvio: Boolean = false,
)
