package com.appresso.app.data.caja

import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.catalogo.ejecutarConsulta
import com.appresso.app.data.remote.CajaApi
import com.appresso.app.data.remote.IngresoBody
import com.appresso.app.data.remote.MovimientoHistorialDto
import com.appresso.app.data.remote.MovimientoCajaDto
import com.appresso.app.data.remote.RetiroBody
import com.appresso.app.data.remote.SolicitudRetiroBody
import com.appresso.app.data.remote.TokenSesionSolicitud
import java.math.BigDecimal
import java.time.Instant
import java.time.format.DateTimeParseException
import kotlinx.serialization.SerializationException

/** Habla con `/api/caja` y `/api/solicitudes-retiro` (docs/api-pagos.md y docs/api-solicitudes-retiro.md). */
class CajaRepositoryRemoto(
    private val api: CajaApi,
    private val sesion: TokenSesionSolicitud? = null,
) : CajaRepository {

    override suspend fun saldoEfectivo(): ResultadoCatalogo<BigDecimal> =
        ejecutarConsulta(llamada = { api.saldos() }, transformar = { it.efectivo })

    override suspend fun registrarIngreso(
        valor: BigDecimal,
        fecha: Instant,
        concepto: String,
        identificadorOperacion: String,
    ): ResultadoCatalogo<MovimientoCaja> = ejecutarConsulta(
        llamada = { api.registrarIngreso(IngresoBody(valor, fecha.toString(), concepto, identificadorOperacion), sesion) },
        transformar = { it.aMovimiento() },
    )

    override suspend fun registrarRetiro(
        valor: BigDecimal,
        concepto: String,
        identificadorOperacion: String,
    ): ResultadoCatalogo<MovimientoCaja> = ejecutarConsulta(
        llamada = { api.registrarRetiro(RetiroBody(valor, concepto, identificadorOperacion), sesion) },
        transformar = { it.aMovimiento() },
    )

    override suspend fun solicitarRetiro(
        valor: BigDecimal,
        motivo: String,
        identificadorOperacion: String,
    ): ResultadoCatalogo<MovimientoCaja> = ejecutarConsulta(
        llamada = { api.solicitarRetiro(SolicitudRetiroBody(valor, motivo, identificadorOperacion), sesion) },
        transformar = { MovimientoCaja(it.id, it.valor, it.motivo, it.cajeroNombre) },
    )

    override suspend fun historial(pagina: Int): ResultadoCatalogo<PaginaHistorial> = ejecutarConsulta(
        llamada = { api.historial(pagina, CajaRepository.TAMANO_PAGINA, sesion) },
        transformar = { dto -> PaginaHistorial(dto.movimientos.map { it.aModelo() }, dto.hayMas) },
    )
}

private fun MovimientoCajaDto.aMovimiento() = MovimientoCaja(id, valor, concepto, registradoPorNombre)

/** Un tipo, un medio o una fecha que no se entiende se trata como respuesta ilegible del servidor. */
internal fun MovimientoHistorialDto.aModelo(): MovimientoHistorial = try {
    MovimientoHistorial(
        id = id,
        tipo = TipoMovimientoCaja.valueOf(tipo),
        medio = MedioCaja.valueOf(medio),
        valor = valor,
        concepto = concepto,
        fecha = Instant.parse(fecha),
        registradoPor = registradoPorNombre,
        autorizadoPor = autorizadoPorNombre,
        comandaId = comandaId,
        solicitudRetiroId = solicitudRetiroId,
    )
} catch (e: IllegalArgumentException) {
    throw SerializationException("Movimiento de caja ilegible", e)
} catch (e: DateTimeParseException) {
    throw SerializationException("Fecha ilegible en el historial de caja", e)
}
