package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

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
 *
 * <p>Se atienden uno tras otro ({@link JornadaRepository#bloquearApertura()}): así un reenvío con el
 * mismo identificador encuentra el movimiento ya guardado (RNF-11) y dos retiros simultáneos no
 * pueden gastar el mismo saldo.</p>
 */
@Service
public class MovimientoCajaService {

	/** Resultado de registrar: {@code repetido} es true si era un reintento de un movimiento ya registrado. */
	public record Resultado(MovimientoCajaRespuesta movimiento, boolean repetido) {
	}

	/** Margen para celulares con el reloj un poco adelantado. */
	private static final Duration TOLERANCIA_RELOJ = Duration.ofMinutes(5);

	private final MovimientoCajaRepository movimientos;
	private final UsuarioRepository usuarios;
	private final JornadaRepository jornadas;
	private final JornadaActualService jornadaActual;
	private final SaldoCajaService saldos;
	private final RegistroAuditoriaRepository auditoria;
	private final Clock reloj;

	public MovimientoCajaService(MovimientoCajaRepository movimientos, UsuarioRepository usuarios,
			JornadaRepository jornadas, JornadaActualService jornadaActual, SaldoCajaService saldos,
			RegistroAuditoriaRepository auditoria, Clock reloj) {
		this.movimientos = movimientos;
		this.usuarios = usuarios;
		this.jornadas = jornadas;
		this.jornadaActual = jornadaActual;
		this.saldos = saldos;
		this.auditoria = auditoria;
		this.reloj = reloj;
	}

	/** Registra un ingreso de efectivo (RF-32). */
	@Transactional
	public Resultado registrarIngreso(BigDecimal valor, Instant fecha, String concepto, UUID identificadorOperacion,
			Long actorId) {
		Usuario actor = exigirAdministrador(actorId);
		if (fecha.isAfter(reloj.instant().plus(TOLERANCIA_RELOJ))) {
			throw new MovimientoInvalidoException("fecha", "La fecha no puede ser futura");
		}
		// La base guarda microsegundos: sin esto, un reintento no coincidiría con lo guardado.
		MovimientoCaja ingreso = nuevoEnEfectivo(TipoMovimientoCaja.INGRESO, valor,
				fecha.truncatedTo(ChronoUnit.MICROS), concepto, identificadorOperacion, actor);
		jornadas.bloquearApertura();
		Optional<MovimientoCaja> previo = buscarPrevio(ingreso);
		if (previo.isPresent()) {
			if (!previo.get().getFecha().equals(ingreso.getFecha())) {
				throw new OperacionRepetidaException();
			}
			return new Resultado(MovimientoCajaRespuesta.de(previo.get()), true);
		}
		ingreso.setJornada(jornadaActual.obtenerOAbrir(actor, "registrar un ingreso"));
		return guardar(ingreso, "INGRESO_REGISTRADO", "Ingreso en efectivo");
	}

	/**
	 * Registra un retiro directo de efectivo (RF-33), sin solicitud previa: quien lo registra es quien
	 * lo autoriza. No puede superar el efectivo en caja.
	 */
	@Transactional
	public Resultado registrarRetiro(BigDecimal valor, String concepto, UUID identificadorOperacion, Long actorId) {
		Usuario actor = exigirAdministrador(actorId);
		MovimientoCaja retiro = nuevoEnEfectivo(TipoMovimientoCaja.RETIRO, valor, reloj.instant(), concepto,
				identificadorOperacion, actor);
		jornadas.bloquearApertura();
		// Antes de mirar el saldo: el retiro original ya lo descontó y el reintento podría no caber.
		Optional<MovimientoCaja> previo = buscarPrevio(retiro);
		if (previo.isPresent()) {
			return new Resultado(MovimientoCajaRespuesta.de(previo.get()), true);
		}
		Jornada jornada = jornadaActual.obtenerOAbrir(actor, "registrar un retiro");
		if (valor.compareTo(saldos.efectivoDe(jornada)) > 0) {
			throw new SaldoInsuficienteException();
		}
		retiro.setJornada(jornada);
		retiro.setAutorizadoPor(actor);
		return guardar(retiro, "RETIRO_REGISTRADO", "Retiro directo en efectivo");
	}

	/**
	 * El movimiento que ya creó este mismo intento, si existe. Reutilizar el identificador con otro
	 * tipo, valor, concepto o usuario no es un reintento y se rechaza.
	 */
	private Optional<MovimientoCaja> buscarPrevio(MovimientoCaja nuevo) {
		Optional<MovimientoCaja> previo = movimientos.findByIdentificadorOperacion(nuevo.getIdentificadorOperacion());
		previo.ifPresent(p -> {
			boolean mismoIntento = p.getTipo() == nuevo.getTipo() && p.getValor().compareTo(nuevo.getValor()) == 0
					&& p.getConcepto().equals(nuevo.getConcepto())
					&& p.getRegistradoPor().getId().equals(nuevo.getRegistradoPor().getId());
			if (!mismoIntento) {
				throw new OperacionRepetidaException();
			}
		});
		return previo;
	}

	private Usuario exigirAdministrador(Long actorId) {
		Usuario actor = usuarios.findById(actorId)
				.orElseThrow(() -> new EntityNotFoundException("Usuario " + actorId + " no existe"));
		if (actor.getRol() != Rol.ADMINISTRADOR) {
			throw new AccessDeniedException("No tienes permiso para realizar esta acción.");
		}
		return actor;
	}

	private static MovimientoCaja nuevoEnEfectivo(TipoMovimientoCaja tipo, BigDecimal valor, Instant fecha,
			String concepto, UUID identificadorOperacion, Usuario actor) {
		MovimientoCaja m = new MovimientoCaja();
		m.setTipo(tipo);
		m.setMedio(MedioPago.EFECTIVO);
		m.setValor(valor);
		m.setFecha(fecha);
		m.setConcepto(concepto.strip());
		m.setIdentificadorOperacion(identificadorOperacion);
		m.setRegistradoPor(actor);
		return m;
	}

	/** Guarda el movimiento y su registro de auditoría. */
	private Resultado guardar(MovimientoCaja movimiento, String operacion, String descripcion) {
		movimientos.save(movimiento);
		RegistroAuditoria r = new RegistroAuditoria();
		r.setUsuario(movimiento.getRegistradoPor());
		r.setTipoOperacion(operacion);
		r.setEntidad("MovimientoCaja");
		r.setEntidadId(movimiento.getId());
		r.setDetalle(descripcion + ", valor " + movimiento.getValor() + ", concepto: " + movimiento.getConcepto());
		auditoria.save(r);
		return new Resultado(MovimientoCajaRespuesta.de(movimiento), false);
	}

}
