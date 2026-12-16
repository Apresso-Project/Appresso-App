package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Solicitud de retiro tal como la ve el cliente de la API (RF-34, RF-36). Los campos de la
 * resolución son nulos mientras está pendiente.
 */
public record SolicitudRetiroRespuesta(
		Long id,
		BigDecimal valor,
		String motivo,
		EstadoSolicitudRetiro estado,
		Instant fechaSolicitud,
		Long cajeroId,
		String cajeroNombre,
		Long resueltaPorId,
		String resueltaPorNombre,
		Instant fechaResolucion,
		UUID identificadorOperacion) {

	public static SolicitudRetiroRespuesta de(SolicitudRetiro s) {
		var resolvio = s.getResueltaPor();
		return new SolicitudRetiroRespuesta(s.getId(), s.getValor(), s.getMotivo(), s.getEstado(),
				s.getFechaSolicitud(), s.getCajero().getId(), s.getCajero().getNombre(),
				resolvio == null ? null : resolvio.getId(), resolvio == null ? null : resolvio.getNombre(),
				s.getFechaResolucion(), s.getIdentificadorOperacion());
	}

}
