package com.appresso.app.data.remote

import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.GET

/**
 * QR de pago por transferencia del establecimiento (6.2.1). Contrato en
 * docs/api-qr-transferencia.md. Lo consultan mesero, cajero y administrador.
 */
interface QrPagoApi {

    /** Siempre 200 para esos roles; si falta configurarlo, `configurado` es false. */
    @GET("api/caja/qr")
    suspend fun consultar(): Response<QrPagoDto>
}

@Serializable
data class QrPagoDto(
    val configurado: Boolean = false,
    val nombreEstablecimiento: String? = null,
    val qrPagoUrl: String? = null,
)
