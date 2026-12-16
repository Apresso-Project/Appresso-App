package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Se registró una solicitud de retiro nueva (no un reintento). Se publica dentro de la transacción y
 * {@link AvisoSolicitudRetiro} avisa al administrador cuando ya quedó guardada (RF-35).
 */
public record SolicitudRetiroRegistrada(Long solicitudId, String cajeroNombre, BigDecimal valor, String motivo,
		Instant fechaSolicitud) {
}
