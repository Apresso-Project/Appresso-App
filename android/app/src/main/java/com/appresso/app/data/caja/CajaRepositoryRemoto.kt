package com.appresso.app.data.caja

import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.catalogo.ejecutarConsulta
import com.appresso.app.data.remote.CajaApi
import com.appresso.app.data.remote.IngresoBody
import com.appresso.app.data.remote.MovimientoCajaDto
import com.appresso.app.data.remote.RetiroBody
import com.appresso.app.data.remote.SolicitudRetiroBody
import com.appresso.app.data.remote.TokenSesionSolicitud
import java.math.BigDecimal
import java.time.Instant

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
}

private fun MovimientoCajaDto.aMovimiento() = MovimientoCaja(id, valor, concepto, registradoPorNombre)
