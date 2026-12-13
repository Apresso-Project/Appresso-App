package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.appresso.backend.fidelizacion.Cliente;

/**
 * Pago confirmado tal como lo ve el cliente de la API (RF-28).
 *
 * <p>{@code clienteId}, {@code clienteNombre} y {@code clientePuntos} (7.2.1) solo vienen si la
 * comanda tiene un cliente vinculado: {@code clientePuntos} es su saldo ya con el punto de este
 * pago, para que el personal se lo diga al cobrar. Si no hay cliente (o suprimió sus datos), null.</p>
 */
public record PagoRespuesta(
		Long id,
		Long comandaId,
		String mesa,
		BigDecimal valor,
		MedioPago medio,
		Instant fecha,
		Long confirmadoPorId,
		String confirmadoPorNombre,
		UUID identificadorOperacion,
		Long jornadaId,
		String comandaEstado,
		Long clienteId,
		String clienteNombre,
		Integer clientePuntos) {

	public static PagoRespuesta de(Pago p) {
		Cliente c = p.getComanda().getCliente();
		boolean conCliente = c != null && c.isAceptoTratamientoDatos();
		return new PagoRespuesta(p.getId(), p.getComanda().getId(), p.getComanda().getMesa().getNombre(),
				p.getValor(), p.getMedio(), p.getFecha(), p.getConfirmadoPor().getId(),
				p.getConfirmadoPor().getNombre(), p.getIdentificadorOperacion(), p.getJornada().getId(),
				p.getComanda().getEstado().name(),
				conCliente ? c.getId() : null,
				conCliente ? (c.getNombre() + " " + c.getApellido()).trim() : null,
				conCliente ? c.getPuntos() : null);
	}

}
