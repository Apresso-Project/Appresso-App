package com.appresso.backend.caja;

import jakarta.validation.constraints.NotNull;

/**
 * Cuerpo de {@code PATCH /api/solicitudes-retiro/{id}/decision} (RF-36): {@code APROBADA} o
 * {@code RECHAZADA}. El administrador es el de la sesión y la fecha la pone el servidor.
 */
public record DecisionSolicitudRetiro(
		@NotNull(message = "Indica si apruebas o rechazas la solicitud") EstadoSolicitudRetiro decision) {
}
