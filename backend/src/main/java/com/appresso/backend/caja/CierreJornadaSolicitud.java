package com.appresso.backend.caja;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

/**
 * Cuerpo de {@code POST /api/jornadas/cierre} (6.5.1). La fecha y el usuario los pone el servidor.
 *
 * <ul>
 * <li>{@code jornadaId}: la jornada cuyos totales vio quien confirma. Si ya se cerró, el cierre se
 * rechaza (así un segundo envío no cierra dos veces).</li>
 * <li>{@code baseSiguienteJornada}: efectivo que se deja para dar cambio en la siguiente jornada. Puede
 * ser 0.</li>
 * <li>{@code retiroExcedente}: efectivo que el administrador se lleva al cerrar. Opcional; el cajero no
 * lo envía (pide el retiro con una solicitud).</li>
 * </ul>
 */
public record CierreJornadaSolicitud(
		@NotNull(message = "Falta la jornada que se va a cerrar") Long jornadaId,
		@NotNull(message = "Ingresa la base para la siguiente jornada")
		@DecimalMin(value = "0", message = "La base no puede ser negativa")
		@Digits(integer = 12, fraction = 2, message = "La base admite hasta 12 enteros y 2 decimales")
		BigDecimal baseSiguienteJornada,
		@DecimalMin(value = "0", message = "El retiro no puede ser negativo")
		@Digits(integer = 12, fraction = 2, message = "El retiro admite hasta 12 enteros y 2 decimales")
		BigDecimal retiroExcedente) {
}
