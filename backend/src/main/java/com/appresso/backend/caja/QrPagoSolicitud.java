package com.appresso.backend.caja;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Cuerpo de {@code PUT /api/caja/qr} (solo administrador). La imagen del QR se guarda como dirección,
 * igual que la imagen de un producto (docs/modelo-de-datos.md). Solo se acepta HTTPS: si la imagen
 * viajara sin cifrar, alguien en la red podría cambiarla por el QR de otra cuenta y desviar los pagos.
 */
public record QrPagoSolicitud(
		@NotBlank(message = "Escribe el nombre del establecimiento")
		@Size(max = 120, message = "El nombre admite hasta 120 caracteres") String nombre,
		@NotBlank(message = "Escribe la dirección de la imagen del QR")
		@Size(max = 500, message = "La dirección admite hasta 500 caracteres")
		@Pattern(regexp = "^\\s*https://[A-Za-z0-9.-]+(:\\d{1,5})?(/\\S*)?\\s*$",
				message = "La dirección debe empezar por https://") String qrPagoUrl) {
}
