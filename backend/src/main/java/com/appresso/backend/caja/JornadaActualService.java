package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.appresso.backend.auditoria.RegistroAuditoria;
import com.appresso.backend.auditoria.RegistroAuditoriaRepository;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;

import jakarta.persistence.EntityNotFoundException;

/**
 * Jornada en la que se anotan los movimientos de caja. Hasta RF-49, el primer movimiento sin jornada
 * abierta abre una provisional que conserva el efectivo que mostraba caja. La primera parte de cero.
 */
@Service
public class JornadaActualService {

	private final JornadaRepository jornadas;
	private final SaldoCajaService saldos;
	private final RegistroAuditoriaRepository auditoria;

	private final MovimientoCajaRepository movimientos;
	private final UsuarioRepository usuarios;
	private final Clock reloj;

	public JornadaActualService(JornadaRepository jornadas, SaldoCajaService saldos,
			RegistroAuditoriaRepository auditoria, MovimientoCajaRepository movimientos, UsuarioRepository usuarios,
			Clock reloj) {
		this.movimientos = movimientos;
		this.usuarios = usuarios;
		this.reloj = reloj;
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

	static final String CONCEPTO_EXCEDENTE = "Excedente en caja de la jornada anterior";

	/** Apertura formal (6.5.2, RF-49): el saldo inicial de efectivo es la base del último cierre. */
	@Transactional
	public JornadaRespuesta abrir(Long actorId) {
		Usuario actor = usuarios.findById(actorId)
				.orElseThrow(() -> new EntityNotFoundException("Usuario " + actorId + " no existe"));
		jornadas.bloquearApertura();
		if (jornadas.findFirstByEstadoOrderByFechaAperturaDesc(EstadoJornada.ABIERTA).isPresent()) {
			throw CierreJornadaException.anteriorAbierta();
		}
		return abrirConBase(actor, "JORNADA_ABIERTA", "Apertura de jornada");
	}

	/**
	 * Abre la jornada con la base del cierre anterior. Lo que quedó en caja además de la base (cerró el
	 * cajero o el administrador no lo retiró todo) entra como ingreso, para que el dinero no desaparezca.
	 * Sin base registrada, parte del efectivo que mostraba caja. Quien llama ya bloqueó la apertura.
	 */
	private JornadaRespuesta abrirConBase(Usuario actor, String operacion, String detalle) {
		Jornada anterior = jornadas.findFirstByOrderByFechaAperturaDesc().orElse(null);
		BigDecimal enCaja = saldos.efectivoDe(anterior);
		BigDecimal base = anterior == null ? null : anterior.getBaseSiguienteJornada();
		BigDecimal inicial = base == null ? enCaja : base.min(enCaja);
		BigDecimal excedente = enCaja.subtract(inicial);
		Instant ahora = reloj.instant();

		Jornada nueva = new Jornada();
		nueva.setEstado(EstadoJornada.ABIERTA);
		nueva.setFechaApertura(ahora);
		nueva.setSaldoInicialEfectivo(inicial);
		nueva.setAbiertaPor(actor);
		Jornada guardada = jornadas.save(nueva);

		if (excedente.signum() > 0) {
			MovimientoCaja ingreso = new MovimientoCaja();
			ingreso.setJornada(guardada);
			ingreso.setTipo(TipoMovimientoCaja.INGRESO);
			ingreso.setMedio(MedioPago.EFECTIVO);
			ingreso.setValor(excedente);
			ingreso.setConcepto(CONCEPTO_EXCEDENTE);
			ingreso.setFecha(ahora);
			ingreso.setRegistradoPor(actor);
			movimientos.save(ingreso);
		}

		RegistroAuditoria r = new RegistroAuditoria();
		r.setUsuario(actor);
		r.setTipoOperacion(operacion);
		r.setEntidad("Jornada");
		r.setEntidadId(guardada.getId());
		r.setDetalle(detalle + ". Saldo inicial de efectivo: " + inicial + ", excedente: " + excedente);
		auditoria.save(r);
		return new JornadaRespuesta(guardada.getId(), ahora, actor.getNombre(), inicial, excedente);
	}

}
