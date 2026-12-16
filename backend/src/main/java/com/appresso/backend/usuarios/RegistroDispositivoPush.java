package com.appresso.backend.usuarios;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Cuerpo de {@code PUT /api/dispositivos-push} y {@code POST /api/dispositivos-push/baja}: el token FCM del teléfono. */
public record RegistroDispositivoPush(
		@NotBlank(message = "Falta el token del dispositivo")
		@Size(max = 255, message = "El token del dispositivo no puede superar 255 caracteres")
		String token) {
}
