package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Cuerpo de {@code POST /api/caja/retiros} (RF-33). El usuario es el de la sesión y la fecha la pone
 * el servidor, porque el retiro ocurre al confirmarlo. El cliente genera
 * {@code identificadorOperacion} una vez por intento y lo reenvía igual si no supo si llegó (RNF-11).
 */
public record RetiroSolicitud(
		@NotNull(message = "Ingresa el valor")
		@DecimalMin(value = "0.01", message = "El valor debe ser mayor que cero")
		@Digits(integer = 12, fraction = 2, message = "El valor admite hasta 12 enteros y 2 decimales")
		BigDecimal valor,
		@NotBlank(message = "Ingresa el concepto")
		@Size(max = 255, message = "El concepto no puede superar 255 caracteres")
		String concepto,
		@NotNull(message = "Falta el identificador de la operación") UUID identificadorOperacion) {
}
