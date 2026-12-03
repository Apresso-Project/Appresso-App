package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.appresso.backend.auditoria.RegistroAuditoria;
import com.appresso.backend.auditoria.RegistroAuditoriaRepository;
import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;

import jakarta.persistence.EntityNotFoundException;

/**
 * Movimientos manuales de efectivo, exclusivos del administrador (6.3.1). Aunque la ruta ya filtra
 * por rol ({@code PoliticaPermisos}), se vuelve a validar aquí.
 *
 * <p>El saldo no se guarda: {@link SaldoCajaService} lo calcula del libro, así que el movimiento
 * cuenta desde que se registra. Siempre va a la jornada actual, aunque su fecha sea anterior.</p>
 */
@Service
public class MovimientoCajaService {

	/** Margen para celulares con el reloj un poco adelantado. */
	private static final Duration TOLERANCIA_RELOJ = Duration.ofMinutes(5);

	private final MovimientoCajaRepository movimientos;
	private final UsuarioRepository usuarios;
	private final JornadaActualService jornadaActual;
	private final RegistroAuditoriaRepository auditoria;
	private final Clock reloj;

	public MovimientoCajaService(MovimientoCajaRepository movimientos, UsuarioRepository usuarios,
			JornadaActualService jornadaActual, RegistroAuditoriaRepository auditoria, Clock reloj) {
		this.movimientos = movimientos;
		this.usuarios = usuarios;
		this.jornadaActual = jornadaActual;
		this.auditoria = auditoria;
		this.reloj = reloj;
	}

	/** Registra un ingreso de efectivo (RF-32). */
	@Transactional
	public MovimientoCajaRespuesta registrarIngreso(BigDecimal valor, Instant fecha, String concepto, Long actorId) {
		Usuario actor = usuarios.findById(actorId)
				.orElseThrow(() -> new EntityNotFoundException("Usuario " + actorId + " no existe"));
		if (actor.getRol() != Rol.ADMINISTRADOR) {
			throw new AccessDeniedException("No tienes permiso para realizar esta acción.");
		}
		if (fecha.isAfter(reloj.instant().plus(TOLERANCIA_RELOJ))) {
			throw new MovimientoInvalidoException("fecha", "La fecha no puede ser futura");
		}

		MovimientoCaja ingreso = new MovimientoCaja();
		ingreso.setJornada(jornadaActual.obtenerOAbrir(actor, "registrar un ingreso"));
		ingreso.setTipo(TipoMovimientoCaja.INGRESO);
		ingreso.setMedio(MedioPago.EFECTIVO);
		ingreso.setValor(valor);
		ingreso.setFecha(fecha);
		ingreso.setConcepto(concepto.strip());
		ingreso.setRegistradoPor(actor);
		movimientos.save(ingreso);

		RegistroAuditoria r = new RegistroAuditoria();
		r.setUsuario(actor);
		r.setTipoOperacion("INGRESO_REGISTRADO");
		r.setEntidad("MovimientoCaja");
		r.setEntidadId(ingreso.getId());
		r.setDetalle("Ingreso en efectivo, valor " + valor + ", concepto: " + ingreso.getConcepto());
		auditoria.save(r);
		return MovimientoCajaRespuesta.de(ingreso);
	}

}
