package com.appresso.backend.comandas;

import jakarta.validation.constraints.Size;

/** Motivo opcional de la cancelación (4.2.2); queda en el historial de la comanda. */
public record CancelarComandaRequest(
		@Size(max = 200, message = "El motivo no puede superar 200 caracteres") String motivo) {
}
