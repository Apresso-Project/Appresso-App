package com.appresso.app.data.caja

import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.catalogo.ejecutarConsulta
import com.appresso.app.data.remote.DecisionBody
import com.appresso.app.data.remote.SolicitudRetiroDto
import com.appresso.app.data.remote.SolicitudesRetiroApi
import com.appresso.app.data.remote.TokenSesionSolicitud
import java.time.Instant
import java.time.format.DateTimeParseException
import kotlinx.serialization.SerializationException

/** Habla con `/api/solicitudes-retiro` (contrato en docs/api-solicitudes-retiro.md). */
class SolicitudesRetiroRepositoryRemoto(
    private val api: SolicitudesRetiroApi,
    private val sesion: TokenSesionSolicitud? = null,
) : SolicitudesRetiroRepository {

    override suspend fun listar(): ResultadoCatalogo<List<SolicitudRetiro>> =
        ejecutarConsulta(llamada = { api.listar(sesion = sesion) }, transformar = { lista -> lista.map { it.aModelo() } })

    override suspend fun decidir(id: Long, aprobar: Boolean): ResultadoCatalogo<SolicitudRetiro> = ejecutarConsulta(
        llamada = { api.decidir(id, DecisionBody(if (aprobar) "APROBADA" else "RECHAZADA"), sesion) },
        transformar = { it.aModelo() },
    )
}

/** Un estado o una fecha que no se entiende se trata como respuesta ilegible del servidor. */
internal fun SolicitudRetiroDto.aModelo(): SolicitudRetiro = try {
    SolicitudRetiro(
        id = id,
        valor = valor,
        motivo = motivo,
        estado = EstadoSolicitud.valueOf(estado),
        fechaSolicitud = Instant.parse(fechaSolicitud),
        cajero = cajeroNombre,
        resueltaPor = resueltaPorNombre,
        fechaResolucion = fechaResolucion?.let(Instant::parse),
    )
} catch (e: IllegalArgumentException) {
    throw SerializationException("Solicitud de retiro ilegible", e)
} catch (e: DateTimeParseException) {
    throw SerializationException("Fecha ilegible en la solicitud de retiro", e)
}
