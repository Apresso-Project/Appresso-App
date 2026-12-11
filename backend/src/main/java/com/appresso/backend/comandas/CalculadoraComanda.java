package com.appresso.backend.comandas;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;

import com.appresso.backend.fidelizacion.Recompensa;

/**
 * Cálculo de importes de una comanda (RF-17). Es lógica pura, sin base de datos: todo se hace con
 * {@link BigDecimal} a 2 decimales y redondeo HALF_UP, para que el resultado coincida exactamente
 * con el cálculo manual.
 *
 * <ul>
 * <li>subtotal de una línea = cantidad × precio unitario guardado;</li>
 * <li>subtotal de la comanda = suma de los subtotales de sus líneas;</li>
 * <li>descuento autorizado: {@code DESCUENTO_PORCENTAJE} = subtotal × valor / 100; {@code DESCUENTO_VALOR}
 * = valor, sin pasar del subtotal (el total nunca es negativo);</li>
 * <li>total = subtotal − descuento.</li>
 * </ul>
 */
public final class CalculadoraComanda {

	private static final BigDecimal CIEN = BigDecimal.valueOf(100);

	public record Importes(BigDecimal subtotal, BigDecimal descuento, BigDecimal total) {
	}

	private CalculadoraComanda() {
	}

	public static BigDecimal subtotalLinea(BigDecimal precioUnitario, int cantidad) {
		return precioUnitario.multiply(BigDecimal.valueOf(cantidad)).setScale(2, RoundingMode.HALF_UP);
	}

	/** Importes de las líneas con el descuento de {@code recompensa} (puede ser null: sin descuento). */
	public static Importes calcular(Collection<DetalleComanda> detalles, Recompensa recompensa) {
		BigDecimal subtotal = BigDecimal.ZERO.setScale(2);
		for (DetalleComanda d : detalles) {
			subtotal = subtotal.add(subtotalLinea(d.getPrecioUnitario(), d.getCantidad()));
		}
		BigDecimal descuento = descuento(subtotal, recompensa);
		return new Importes(subtotal, descuento, subtotal.subtract(descuento));
	}

	public static BigDecimal descuento(BigDecimal subtotal, Recompensa recompensa) {
		BigDecimal cero = BigDecimal.ZERO.setScale(2);
		if (recompensa == null) {
			return cero;
		}
		BigDecimal bruto = switch (recompensa.getTipo()) {
			case DESCUENTO_PORCENTAJE -> subtotal.multiply(recompensa.getValor()).divide(CIEN, 2, RoundingMode.HALF_UP);
			case DESCUENTO_VALOR -> recompensa.getValor().setScale(2, RoundingMode.HALF_UP);
			case PRODUCTO_GRATIS -> cero;
		};
		return bruto.min(subtotal).max(cero);
	}

}
