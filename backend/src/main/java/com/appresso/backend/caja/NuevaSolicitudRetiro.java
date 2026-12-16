package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Cuerpo de {@code POST /api/solicitudes-retiro} (RF-34). El cajero es el de la sesión y la fecha la
 * pone el servidor. El cliente genera {@code identificadorOperacion} una vez por intento y lo reenvía
 * igual si no supo si llegó (RNF-11). Las reglas del valor son las mismas de un retiro directo.
 */
public record NuevaSolicitudRetiro(
		@NotNull(message = "Ingresa el valor")
		@DecimalMin(value = "0.01", message = "El valor debe ser mayor que cero")
		@Digits(integer = 12, fraction = 2, message = "El valor admite hasta 12 enteros y 2 decimales")
		BigDecimal valor,
		@NotBlank(message = "Ingresa el motivo")
		@Size(max = 255, message = "El motivo no puede superar 255 caracteres")
		String motivo,
		@NotNull(message = "Falta el identificador de la operación") UUID identificadorOperacion) {
}
