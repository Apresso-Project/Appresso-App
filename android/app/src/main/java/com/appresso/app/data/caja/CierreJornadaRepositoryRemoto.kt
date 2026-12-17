package com.appresso.app.data.caja

import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.catalogo.ejecutarConsulta
import com.appresso.app.data.remote.CierreJornadaBody
import com.appresso.app.data.remote.CierreJornadaDto
import com.appresso.app.data.remote.JornadasApi
import com.appresso.app.data.remote.ResumenJornadaDto
import com.appresso.app.data.remote.TokenSesionSolicitud
import com.appresso.app.data.remote.TotalesMedioDto
import java.math.BigDecimal
import java.time.Instant

/** Habla con `/api/jornadas` (contrato en docs/api-cierre-jornada.md). */
class CierreJornadaRepositoryRemoto(
    private val api: JornadasApi,
    private val sesion: TokenSesionSolicitud? = null,
) : CierreJornadaRepository {

    override suspend fun jornadaActual(): ResultadoCatalogo<ResumenJornada?> = ejecutarConsulta(
        llamada = { api.actual(sesion) },
        noEncontrado = { ResultadoCatalogo.Exito(null) },
        transformar = { it.aResumen() },
    )

    override suspend fun cerrar(
        jornadaId: Long,
        base: BigDecimal,
        retiro: BigDecimal?,
    ): ResultadoCatalogo<CierreJornada> = ejecutarConsulta(
        llamada = { api.cerrar(CierreJornadaBody(jornadaId, base, retiro?.takeIf { it.signum() > 0 }), sesion) },
        transformar = { it.aCierre() },
    )
}

private fun TotalesMedioDto.aTotales() = TotalesMedio(saldoInicial, ingresos, egresos, saldoFinal)

private fun ResumenJornadaDto.aResumen() = ResumenJornada(
    jornadaId = jornadaId,
    fechaApertura = Instant.parse(fechaApertura),
    abiertaPor = abiertaPorNombre,
    efectivo = efectivo.aTotales(),
    transferencias = transferencias.aTotales(),
    efectivoDisponible = efectivoDisponible,
)

private fun CierreJornadaDto.aCierre() = CierreJornada(
    jornadaId = jornadaId,
    fechaCierre = Instant.parse(fechaCierre),
    cerradaPor = cerradaPorNombre,
    efectivo = efectivo.aTotales(),
    transferencias = transferencias.aTotales(),
    base = baseSiguienteJornada,
    retiro = retiroExcedente,
    excedenteEnCaja = excedenteEnCaja,
)
