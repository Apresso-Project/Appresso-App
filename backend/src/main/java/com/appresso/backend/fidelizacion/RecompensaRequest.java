package com.appresso.backend.fidelizacion;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Datos de un nivel de recompensa (RF-54, RF-60, 7.2.1): qué se gana, desde cuántos puntos y
 * cuánto cuesta canjearlo. Las reglas que cruzan campos (fechas, producto
 * gratis, umbral repetido) las valida {@link RecompensaService}.
 */
public record RecompensaRequest(
		@NotBlank(message = "El nombre de la recompensa es obligatorio")
		@Size(max = 100, message = "El nombre no puede superar 100 caracteres")
		String nombre,

		@Size(max = 255, message = "La descripción no puede superar 255 caracteres")
		String descripcion,

		@NotNull(message = "Elige el tipo de recompensa")
		TipoRecompensa tipo,

		/** Porcentaje (1 a 100), valor en pesos, o 0 si es un producto gratis. */
		@NotNull(message = "El valor es obligatorio")
		@DecimalMin(value = "0.00", message = "El valor no puede ser negativo")
		@Digits(integer = 12, fraction = 2, message = "El valor admite hasta 2 decimales")
		BigDecimal valor,

		/** Solo para {@code PRODUCTO_GRATIS}. */
		Long productoGratisId,

		@NotNull(message = "Indica los puntos mínimos del nivel")
		@Min(value = 1, message = "Los puntos mínimos deben ser al menos 1")
		@Max(value = 100_000, message = "Los puntos mínimos no pueden superar 100000")
		Integer puntosMinimos,

		@NotNull(message = "Indica el costo en puntos")
		@Min(value = 0, message = "El costo en puntos no puede ser negativo")
		@Max(value = 100_000, message = "El costo en puntos no puede superar 100000")
		Integer costoPuntos,

		/** Si es null, false. */
		Boolean usoUnico,

		/** Si es null, true: un nivel nuevo se aplica de inmediato. */
		Boolean activa,

		LocalDate vigenteDesde,

		LocalDate vigenteHasta) {

}
