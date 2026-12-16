package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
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
 * Solicitudes de retiro de efectivo del cajero (6.3.2, RF-34 y RF-36). Aunque la ruta ya filtra por
 * rol ({@code PoliticaPermisos}), se vuelve a validar aquí.
 *
 * <p>Una solicitud nueva queda {@code PENDIENTE} y <b>no crea ningún movimiento</b>: el saldo, que se
 * calcula del libro de caja ({@link SaldoCajaService}), sigue igual hasta que el administrador la
 * apruebe. Al aprobarla se anota el {@code RETIRO} de efectivo en el libro, con el cajero como
 * solicitante y el administrador como quien lo autorizó (RF-37). Rechazarla no toca el libro. Una
 * solicitud resuelta ya no cambia.</p>
 *
 * <p>Todo se atiende una operación a la vez con el mismo bloqueo de los ingresos y retiros
 * ({@link JornadaRepository#bloquearApertura()}): un reenvío encuentra la solicitud ya guardada
 * (RNF-11), dos decisiones simultáneas sobre la misma solicitud no pueden ganar las dos y una
 * aprobación no puede gastar el efectivo que ya usó otro retiro.</p>
 */
@Service
public class SolicitudRetiroService {

	/** Resultado de solicitar: {@code repetida} es true si era un reintento de una solicitud ya registrada. */
	public record Resultado(SolicitudRetiroRespuesta solicitud, boolean repetida) {
	}

	/** Cuántas solicitudes resueltas recientes devuelve una consulta. */
	static final int LIMITE_RESUELTAS = 100;

	private static final Set<Rol> PUEDEN_SOLICITAR = EnumSet.of(Rol.CAJERO, Rol.ADMINISTRADOR);

	private final SolicitudRetiroRepository solicitudes;
	private final MovimientoCajaRepository movimientos;
	private final UsuarioRepository usuarios;
	private final JornadaRepository jornadas;
	private final JornadaActualService jornadaActual;
	private final SaldoCajaService saldos;
	private final RegistroAuditoriaRepository auditoria;
	private final ApplicationEventPublisher eventos;
	private final Clock reloj;

	public SolicitudRetiroService(SolicitudRetiroRepository solicitudes, MovimientoCajaRepository movimientos,
			UsuarioRepository usuarios, JornadaRepository jornadas, JornadaActualService jornadaActual,
			SaldoCajaService saldos, RegistroAuditoriaRepository auditoria, ApplicationEventPublisher eventos,
			Clock reloj) {
		this.solicitudes = solicitudes;
		this.movimientos = movimientos;
		this.usuarios = usuarios;
		this.jornadas = jornadas;
		this.jornadaActual = jornadaActual;
		this.saldos = saldos;
		this.auditoria = auditoria;
		this.eventos = eventos;
		this.reloj = reloj;
	}

	/**
	 * Registra la solicitud del cajero como pendiente, sin tocar el saldo (RF-34), y avisa a los
	 * administradores con una notificación push (RF-35). Un reintento no vuelve a avisar.
	 */
	@Transactional
	public Resultado solicitar(BigDecimal valor, String motivo, UUID identificadorOperacion, Long actorId) {
		Usuario cajero = exigirRol(actorId, PUEDEN_SOLICITAR);
		String motivoLimpio = motivo.strip();
		jornadas.bloquearApertura();
		Optional<SolicitudRetiro> previa = solicitudes.findByIdentificadorOperacion(identificadorOperacion);
		if (previa.isPresent()) {
			SolicitudRetiro p = previa.get();
			boolean mismoIntento = p.getValor().compareTo(valor) == 0 && p.getMotivo().equals(motivoLimpio)
					&& p.getCajero().getId().equals(cajero.getId());
			if (!mismoIntento) {
				throw new OperacionRepetidaException();
			}
			return new Resultado(SolicitudRetiroRespuesta.de(p), true);
		}

		SolicitudRetiro nueva = new SolicitudRetiro();
		nueva.setCajero(cajero);
		nueva.setValor(valor);
		nueva.setMotivo(motivoLimpio);
		nueva.setEstado(EstadoSolicitudRetiro.PENDIENTE);
		nueva.setFechaSolicitud(reloj.instant());
		nueva.setIdentificadorOperacion(identificadorOperacion);
		solicitudes.save(nueva);
		auditar(cajero, "SOLICITUD_RETIRO_REGISTRADA", nueva,
				"Solicitud de retiro pendiente, valor " + valor + ", motivo: " + motivoLimpio);
		// El aviso push al administrador sale después del commit (AvisoSolicitudRetiro, RF-35).
		eventos.publishEvent(new SolicitudRetiroRegistrada(nueva.getId(), cajero.getNombre(), nueva.getValor(),
				nueva.getMotivo(), nueva.getFechaSolicitud()));
		return new Resultado(SolicitudRetiroRespuesta.de(nueva), false);
	}

	/**
	 * Aprueba o rechaza una solicitud pendiente (RF-36), una sola vez.
	 * <ul>
	 * <li><b>Aprobar</b> anota en la jornada actual un {@code RETIRO} de efectivo por el valor pedido: el
	 * saldo baja de inmediato. Si el efectivo no alcanza, no se aprueba y la solicitud sigue pendiente.</li>
	 * <li><b>Rechazar</b> solo cambia el estado: el saldo queda igual.</li>
	 * </ul>
	 * En ambos casos quedan el administrador y la fecha de la decisión.
	 */
	@Transactional
	public SolicitudRetiroRespuesta decidir(Long solicitudId, EstadoSolicitudRetiro decision, Long actorId) {
		Usuario admin = exigirRol(actorId, EnumSet.of(Rol.ADMINISTRADOR));
		if (decision == null || decision == EstadoSolicitudRetiro.PENDIENTE) {
			throw new MovimientoInvalidoException("decision", "La decisión debe ser APROBADA o RECHAZADA");
		}
		// Primero el bloqueo y después la lectura: así se ve la decisión de quien llegó antes.
		jornadas.bloquearApertura();
		SolicitudRetiro solicitud = solicitudes.findById(solicitudId)
				.orElseThrow(() -> new EntityNotFoundException("La solicitud de retiro no existe."));
		if (solicitud.resuelta()) {
			throw new SolicitudResueltaException(solicitud.getEstado());
		}

		if (decision == EstadoSolicitudRetiro.APROBADA) {
			Jornada jornada = jornadaActual.obtenerOAbrir(admin, "aprobar una solicitud de retiro");
			if (solicitud.getValor().compareTo(saldos.efectivoDe(jornada)) > 0) {
				throw new SaldoInsuficienteException();
			}
			MovimientoCaja retiro = new MovimientoCaja();
			retiro.setJornada(jornada);
			retiro.setTipo(TipoMovimientoCaja.RETIRO);
			retiro.setMedio(MedioPago.EFECTIVO);
			retiro.setValor(solicitud.getValor());
			retiro.setConcepto(solicitud.getMotivo());
			retiro.setFecha(reloj.instant());
			retiro.setRegistradoPor(solicitud.getCajero());
			retiro.setAutorizadoPor(admin);
			retiro.setSolicitudRetiro(solicitud);
			movimientos.save(retiro);
			resolver(solicitud, EstadoSolicitudRetiro.APROBADA, admin);
			auditar(admin, "SOLICITUD_RETIRO_APROBADA", solicitud, "Retiro aprobado, valor " + solicitud.getValor()
					+ ", solicitado por " + solicitud.getCajero().getNombre() + ", movimiento " + retiro.getId());
		} else {
			resolver(solicitud, EstadoSolicitudRetiro.RECHAZADA, admin);
			auditar(admin, "SOLICITUD_RETIRO_RECHAZADA", solicitud, "Retiro rechazado, valor "
					+ solicitud.getValor() + ", solicitado por " + solicitud.getCajero().getNombre());
		}
		return SolicitudRetiroRespuesta.de(solicitud);
	}

	private void resolver(SolicitudRetiro solicitud, EstadoSolicitudRetiro estado, Usuario admin) {
		solicitud.setEstado(estado);
		solicitud.setResueltaPor(admin);
		solicitud.setFechaResolucion(reloj.instant());
	}

	/**
	 * Todas las pendientes y las últimas resueltas, opcionalmente filtradas por estado.
	 * El administrador ve las de todos los cajeros; el cajero, solo las suyas.
	 */
	@Transactional(readOnly = true)
	public List<SolicitudRetiroRespuesta> listar(EstadoSolicitudRetiro estado, Long actorId) {
		Usuario actor = exigirRol(actorId, PUEDEN_SOLICITAR);
		if (estado != null) {
			return porEstado(actor, estado).stream().map(SolicitudRetiroRespuesta::de).toList();
		}
		// Leer primero las resueltas. Así una decisión concurrente no puede duplicar una solicitud
		// entre ambas consultas.
		Limit limite = Limit.of(LIMITE_RESUELTAS);
		var pendientes = EstadoSolicitudRetiro.PENDIENTE;
		var encontradas = new ArrayList<>(actor.getRol() == Rol.ADMINISTRADOR
				? solicitudes.findByEstadoNotOrderByFechaSolicitudDescIdDesc(pendientes, limite)
				: solicitudes.findByCajeroIdAndEstadoNotOrderByFechaSolicitudDescIdDesc(actor.getId(), pendientes, limite));
		encontradas.addAll(porEstado(actor, pendientes));
		encontradas.sort(Comparator.comparing(SolicitudRetiro::getFechaSolicitud)
				.thenComparing(SolicitudRetiro::getId).reversed());
		return encontradas.stream().map(SolicitudRetiroRespuesta::de).toList();
	}

	private List<SolicitudRetiro> porEstado(Usuario actor, EstadoSolicitudRetiro estado) {
		Limit limite = estado == EstadoSolicitudRetiro.PENDIENTE ? Limit.unlimited() : Limit.of(LIMITE_RESUELTAS);
		return actor.getRol() == Rol.ADMINISTRADOR
				? solicitudes.findByEstadoOrderByFechaSolicitudDescIdDesc(estado, limite)
				: solicitudes.findByCajeroIdAndEstadoOrderByFechaSolicitudDescIdDesc(actor.getId(), estado, limite);
	}

	private Usuario exigirRol(Long actorId, Set<Rol> permitidos) {
		Usuario actor = usuarios.findById(actorId)
				.orElseThrow(() -> new EntityNotFoundException("Usuario " + actorId + " no existe"));
		if (!permitidos.contains(actor.getRol())) {
			throw new AccessDeniedException("No tienes permiso para realizar esta acción.");
		}
		return actor;
	}

	private void auditar(Usuario quien, String operacion, SolicitudRetiro solicitud, String detalle) {
		RegistroAuditoria r = new RegistroAuditoria();
		r.setUsuario(quien);
		r.setTipoOperacion(operacion);
		r.setEntidad("SolicitudRetiro");
		r.setEntidadId(solicitud.getId());
		r.setDetalle(detalle);
		auditoria.save(r);
	}

}
