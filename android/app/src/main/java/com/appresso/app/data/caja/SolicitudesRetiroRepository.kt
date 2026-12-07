package com.appresso.app.data.caja

import com.appresso.app.data.catalogo.ResultadoCatalogo
import java.math.BigDecimal
import java.time.Instant

enum class EstadoSolicitud { PENDIENTE, APROBADA, RECHAZADA }

/** Solicitud de retiro de efectivo de un cajero (6.3.2). [resueltaPor] es el administrador que decidió. */
data class SolicitudRetiro(
    val id: Long,
    val valor: BigDecimal,
    val motivo: String,
    val estado: EstadoSolicitud,
    val fechaSolicitud: Instant,
    val cajero: String,
    val resueltaPor: String? = null,
    val fechaResolucion: Instant? = null,
)

/**
 * Consulta y decisión de solicitudes de retiro (6.3.2). Nunca lanza por errores de red o del servidor.
 *
 * Decidir **no** es seguro de repetir a ciegas, pero sí de reintentar: si la primera decisión llegó,
 * la segunda recibe un conflicto («ya fue aprobada») y no descuenta otra vez.
 */
interface SolicitudesRetiroRepository {

    /** El administrador recibe las de todos los cajeros; el cajero, solo las suyas. */
    suspend fun listar(): ResultadoCatalogo<List<SolicitudRetiro>>

    /** Solo el administrador. `Conflicto` si ya estaba resuelta o si el efectivo no alcanza para aprobar. */
    suspend fun decidir(id: Long, aprobar: Boolean): ResultadoCatalogo<SolicitudRetiro>
}
