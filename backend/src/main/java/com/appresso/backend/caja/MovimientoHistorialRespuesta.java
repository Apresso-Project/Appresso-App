package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Instant;

import com.appresso.backend.usuarios.Usuario;

/**
 * Un movimiento del historial de caja con su trazabilidad (6.3.2, RF-37).
 * <ul>
 * <li>{@code registradoPor*}: quien originó el movimiento. En un pago, quien lo confirmó; en un ingreso
 * o retiro directo, el administrador; en un retiro aprobado, el cajero que lo solicitó.</li>
 * <li>{@code autorizadoPor*}: el administrador que autorizó el retiro. Nulo en pagos e ingresos.</li>
 * <li>{@code comandaId}: la comanda cobrada, solo en los pagos.</li>
 * <li>{@code solicitudRetiroId}: la solicitud que originó el retiro, solo en los retiros aprobados.</li>
 * </ul>
 */
public record MovimientoHistorialRespuesta(
		Long id,
		TipoMovimientoCaja tipo,
		MedioPago medio,
		BigDecimal valor,
		String concepto,
		Instant fecha,
		Long jornadaId,
		Long registradoPorId,
		String registradoPorNombre,
		Long autorizadoPorId,
		String autorizadoPorNombre,
		Long comandaId,
		Long solicitudRetiroId) {

	public static MovimientoHistorialRespuesta de(MovimientoCaja m) {
		Usuario registro = m.getRegistradoPor();
		Usuario autorizo = m.getAutorizadoPor();
		return new MovimientoHistorialRespuesta(m.getId(), m.getTipo(), m.getMedio(), m.getValor(), m.getConcepto(),
				m.getFecha(), m.getJornada().getId(), registro.getId(), registro.getNombre(),
				autorizo == null ? null : autorizo.getId(), autorizo == null ? null : autorizo.getNombre(),
				m.getPago() == null ? null : m.getPago().getComanda().getId(),
				m.getSolicitudRetiro() == null ? null : m.getSolicitudRetiro().getId());
	}

}
