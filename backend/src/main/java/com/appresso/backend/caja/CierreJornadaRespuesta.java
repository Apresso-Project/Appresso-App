package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Resultado del cierre de una jornada (6.5.1, RF-44, RF-45).
 *
 * <ul>
 * <li>{@code efectivo} y {@code transferencias}: los totales del informe, ya con el retiro del cierre
 * entre los egresos del efectivo.</li>
 * <li>{@code efectivoDisponible}: el efectivo que había antes del retiro del cierre.</li>
 * <li>{@code excedenteEnCaja}: lo que queda en caja además de la base
 * ({@code efectivo.saldoFinal − baseSiguienteJornada}). El administrador lo puede retirar después;
 * el cajero lo pide con una solicitud de retiro.</li>
 * </ul>
 */
public record CierreJornadaRespuesta(
		Long jornadaId,
		Instant fechaApertura,
		Instant fechaCierre,
		Long cerradaPorId,
		String cerradaPorNombre,
		TotalesMedio efectivo,
		TotalesMedio transferencias,
		BigDecimal efectivoDisponible,
		BigDecimal baseSiguienteJornada,
		BigDecimal retiroExcedente,
		BigDecimal excedenteEnCaja) {
}
