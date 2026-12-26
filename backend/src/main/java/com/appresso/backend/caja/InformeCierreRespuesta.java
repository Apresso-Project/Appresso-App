package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Instant;

/** Informe de una jornada cerrada, tal como se guardó (6.5.2, RF-48). No se recalcula. */
public record InformeCierreRespuesta(
		Long jornadaId,
		Instant fechaApertura,
		Instant fechaCierre,
		String cerradaPorNombre,
		TotalesMedio efectivo,
		TotalesMedio transferencias,
		BigDecimal baseReservada,
		BigDecimal retiroExcedente,
		Instant fechaGeneracion) {

	static InformeCierreRespuesta de(InformeCierre i) {
		Jornada j = i.getJornada();
		return new InformeCierreRespuesta(j.getId(), j.getFechaApertura(), j.getFechaCierre(), i.getCerradaPorNombre(),
				new TotalesMedio(i.getSaldoInicialEfectivo(), i.getIngresosEfectivo(), i.getEgresosEfectivo(),
						i.getSaldoFinalEfectivo()),
				new TotalesMedio(i.getSaldoInicialTransferencias(), i.getIngresosTransferencias(),
						i.getEgresosTransferencias(), i.getSaldoFinalTransferencias()),
				i.getBaseReservada(), j.getRetiroExcedente(), i.getFechaGeneracion());
	}

}
