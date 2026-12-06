package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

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
 * Solicitudes de retiro de efectivo del cajero (6.3.2, RF-34). Aunque la ruta ya filtra por rol
 * ({@code PoliticaPermisos}), se vuelve a validar aquí.
 *
 * <p>Una solicitud nueva queda {@code PENDIENTE} y <b>no crea ningún movimiento</b>: el saldo, que se
 * calcula del libro de caja ({@link SaldoCajaService}), sigue igual hasta que el administrador la
 * apruebe.</p>
 *
 * <p>Se atiende una a la vez con el mismo bloqueo de los ingresos y retiros
 * ({@link JornadaRepository#bloquearApertura()}): así un reenvío con el mismo identificador encuentra
 * la solicitud ya guardada (RNF-11).</p>
 */
@Service
public class SolicitudRetiroService {

	/** Resultado de solicitar: {@code repetida} es true si era un reintento de una solicitud ya registrada. */
	public record Resultado(SolicitudRetiroRespuesta solicitud, boolean repetida) {
	}

	/** Cuántas solicitudes devuelve como máximo una consulta (las más recientes). */
	static final int LIMITE_CONSULTA = 100;

	private static final Set<Rol> PUEDEN_SOLICITAR = EnumSet.of(Rol.CAJERO, Rol.ADMINISTRADOR);

	private final SolicitudRetiroRepository solicitudes;
	private final UsuarioRepository usuarios;
	private final JornadaRepository jornadas;
	private final RegistroAuditoriaRepository auditoria;
	private final Clock reloj;

	public SolicitudRetiroService(SolicitudRetiroRepository solicitudes, UsuarioRepository usuarios,
			JornadaRepository jornadas, RegistroAuditoriaRepository auditoria, Clock reloj) {
		this.solicitudes = solicitudes;
		this.usuarios = usuarios;
		this.jornadas = jornadas;
		this.auditoria = auditoria;
		this.reloj = reloj;
	}

	/** Registra la solicitud del cajero como pendiente, sin tocar el saldo (RF-34). */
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
		return new Resultado(SolicitudRetiroRespuesta.de(nueva), false);
	}

	/**
	 * Las solicitudes más recientes, opcionalmente de un estado. El administrador ve las de todos los
	 * cajeros; el cajero, solo las suyas.
	 */
	@Transactional(readOnly = true)
	public List<SolicitudRetiroRespuesta> listar(EstadoSolicitudRetiro estado, Long actorId) {
		Usuario actor = exigirRol(actorId, PUEDEN_SOLICITAR);
		Limit limite = Limit.of(LIMITE_CONSULTA);
		List<SolicitudRetiro> encontradas;
		if (actor.getRol() == Rol.ADMINISTRADOR) {
			encontradas = estado == null ? solicitudes.findAllByOrderByFechaSolicitudDescIdDesc(limite)
					: solicitudes.findByEstadoOrderByFechaSolicitudDescIdDesc(estado, limite);
		} else {
			encontradas = estado == null
					? solicitudes.findByCajeroIdOrderByFechaSolicitudDescIdDesc(actor.getId(), limite)
					: solicitudes.findByCajeroIdAndEstadoOrderByFechaSolicitudDescIdDesc(actor.getId(), estado,
							limite);
		}
		return encontradas.stream().map(SolicitudRetiroRespuesta::de).toList();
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
