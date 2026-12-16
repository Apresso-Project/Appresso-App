package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.appresso.backend.auditoria.RegistroAuditoria;
import com.appresso.backend.auditoria.RegistroAuditoriaRepository;
import com.appresso.backend.usuarios.Usuario;

/**
 * Jornada en la que se anotan los movimientos de caja. Hasta RF-49, el primer movimiento sin jornada
 * abierta abre una provisional que conserva el efectivo que mostraba caja. La primera parte de cero.
 */
@Service
public class JornadaActualService {

	private final JornadaRepository jornadas;
	private final SaldoCajaService saldos;
	private final RegistroAuditoriaRepository auditoria;

	public JornadaActualService(JornadaRepository jornadas, SaldoCajaService saldos,
			RegistroAuditoriaRepository auditoria) {
		this.jornadas = jornadas;
		this.saldos = saldos;
		this.auditoria = auditoria;
	}

	/**
	 * Devuelve la jornada abierta o abre la provisional, dentro de la transacción del movimiento.
	 * {@code motivo} completa el detalle de auditoría, p. ej. "registrar un pago".
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public Jornada obtenerOAbrir(Usuario actor, String motivo) {
		var abierta = jornadas.findFirstByEstadoOrderByFechaAperturaDesc(EstadoJornada.ABIERTA);
		if (abierta.isPresent()) {
			return abierta.get();
		}
		jornadas.bloquearApertura();
		return jornadas.findFirstByEstadoOrderByFechaAperturaDesc(EstadoJornada.ABIERTA).orElseGet(() -> {
			BigDecimal efectivo = saldos.efectivoDe(jornadas.findFirstByOrderByFechaAperturaDesc().orElse(null));
			Jornada nueva = new Jornada();
			nueva.setEstado(EstadoJornada.ABIERTA);
			nueva.setFechaApertura(Instant.now());
			nueva.setSaldoInicialEfectivo(efectivo);
			nueva.setAbiertaPor(actor);
			Jornada guardada = jornadas.save(nueva);
			RegistroAuditoria r = new RegistroAuditoria();
			r.setUsuario(actor);
			r.setTipoOperacion("JORNADA_ABIERTA_AUTOMATICA");
			r.setEntidad("Jornada");
			r.setEntidadId(guardada.getId());
			r.setDetalle("Jornada provisional abierta al " + motivo + ". Saldo inicial de efectivo: " + efectivo);
			auditoria.save(r);
			return guardada;
		});
	}

}
