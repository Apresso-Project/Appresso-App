package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Movimiento del libro de caja tal como lo ve el cliente de la API (RF-37). */
public record MovimientoCajaRespuesta(
		Long id,
		TipoMovimientoCaja tipo,
		MedioPago medio,
		BigDecimal valor,
		Instant fecha,
		String concepto,
		Long registradoPorId,
		String registradoPorNombre,
		Long jornadaId,
		UUID identificadorOperacion) {

	public static MovimientoCajaRespuesta de(MovimientoCaja m) {
		return new MovimientoCajaRespuesta(m.getId(), m.getTipo(), m.getMedio(), m.getValor(), m.getFecha(),
				m.getConcepto(), m.getRegistradoPor().getId(), m.getRegistradoPor().getNombre(),
				m.getJornada().getId(), m.getIdentificadorOperacion());
	}

}
