package com.appresso.backend.caja;

import java.math.BigDecimal;

/**
 * Totales de un medio de pago en una jornada (6.5.1, RF-45): {@code saldoFinal = saldoInicial +
 * ingresos − egresos}. Los ingresos son pagos e ingresos manuales; los egresos, retiros.
 */
public record TotalesMedio(BigDecimal saldoInicial, BigDecimal ingresos, BigDecimal egresos, BigDecimal saldoFinal) {

	static TotalesMedio de(BigDecimal saldoInicial, BigDecimal ingresos, BigDecimal egresos) {
		return new TotalesMedio(saldoInicial, ingresos, egresos, saldoInicial.add(ingresos).subtract(egresos));
	}

}
