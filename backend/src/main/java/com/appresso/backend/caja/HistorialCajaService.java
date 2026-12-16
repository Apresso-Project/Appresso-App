package com.appresso.backend.caja;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;

import jakarta.persistence.EntityNotFoundException;

/**
 * Historial de pagos, ingresos y retiros del libro de caja con su trazabilidad (6.3.2, RF-37). Solo
 * lectura: el libro no se edita.
 * <ul>
 * <li>El <b>administrador</b> ve todo el historial y puede filtrarlo por jornada y por tipo.</li>
 * <li>El <b>cajero</b> ve solo los movimientos de la jornada actual, para revisar lo registrado en su
 * turno; el filtro de jornada no aplica para él.</li>
 * </ul>
 */
@Service
public class HistorialCajaService {

	public static final int TAMANO_POR_DEFECTO = 50;
	public static final int TAMANO_MAXIMO = 200;

	private final MovimientoCajaRepository movimientos;
	private final JornadaRepository jornadas;
	private final UsuarioRepository usuarios;

	public HistorialCajaService(MovimientoCajaRepository movimientos, JornadaRepository jornadas,
			UsuarioRepository usuarios) {
		this.movimientos = movimientos;
		this.jornadas = jornadas;
		this.usuarios = usuarios;
	}

	@Transactional(readOnly = true)
	public HistorialCajaRespuesta consultar(int pagina, int tamano, TipoMovimientoCaja tipo, Long jornadaId,
			Long actorId) {
		if (pagina < 0) {
			throw new MovimientoInvalidoException("pagina", "La página no puede ser negativa");
		}
		if (tamano < 1 || tamano > TAMANO_MAXIMO) {
			throw new MovimientoInvalidoException("tamano", "El tamaño debe estar entre 1 y " + TAMANO_MAXIMO);
		}
		Usuario actor = usuarios.findById(actorId)
				.orElseThrow(() -> new EntityNotFoundException("Usuario " + actorId + " no existe"));
		Long jornada = switch (actor.getRol()) {
			case ADMINISTRADOR -> jornadaId;
			case CAJERO -> jornadaActual();
			default -> throw new AccessDeniedException("No tienes permiso para realizar esta acción.");
		};
		if (actor.getRol() == Rol.CAJERO && jornada == null) {
			return new HistorialCajaRespuesta(List.of(), pagina, tamano, 0, false);
		}

		Pageable paginacion = PageRequest.of(pagina, tamano);
		Page<MovimientoCaja> resultado;
		if (jornada == null) {
			resultado = tipo == null ? movimientos.findAllByOrderByFechaDescIdDesc(paginacion)
					: movimientos.findByTipoOrderByFechaDescIdDesc(tipo, paginacion);
		} else {
			resultado = tipo == null ? movimientos.findByJornadaIdOrderByFechaDescIdDesc(jornada, paginacion)
					: movimientos.findByJornadaIdAndTipoOrderByFechaDescIdDesc(jornada, tipo, paginacion);
		}
		return new HistorialCajaRespuesta(resultado.map(MovimientoHistorialRespuesta::de).getContent(), pagina, tamano,
				resultado.getTotalElements(), resultado.hasNext());
	}

	/** La jornada abierta; si no hay ninguna, la última que existió (igual que los saldos). */
	private Long jornadaActual() {
		return jornadas.findFirstByEstadoOrderByFechaAperturaDesc(EstadoJornada.ABIERTA)
				.or(jornadas::findFirstByOrderByFechaAperturaDesc).map(Jornada::getId).orElse(null);
	}

}
