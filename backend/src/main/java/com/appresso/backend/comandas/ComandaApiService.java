package com.appresso.backend.comandas;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.appresso.backend.fidelizacion.Cliente;
import com.appresso.backend.fidelizacion.RecompensaRepository;

import jakarta.persistence.EntityNotFoundException;

/**
 * Capa entre los controladores y {@link ComandaService}: abre la transacción en la que se arma la
 * respuesta (el proyecto no usa open-in-view, así que las líneas se leen aquí).
 */
@Service
public class ComandaApiService {

	private final ComandaService comandas;
	private final ComandaRepository repositorio;
	private final RecompensaRepository recompensas;
	private final Clock reloj;

	public ComandaApiService(ComandaService comandas, ComandaRepository repositorio, RecompensaRepository recompensas,
			Clock reloj) {
		this.comandas = comandas;
		this.repositorio = repositorio;
		this.recompensas = recompensas;
		this.reloj = reloj;
	}

	@Transactional
	public ComandaRespuesta crear(ComandaCrearRequest solicitud, Long meseroId) {
		return ComandaRespuesta.de(comandas.crear(solicitud.mesaId(), meseroId, solicitud.clienteId(),
				solicitud.recompensaId(), solicitud.aItemsSolicitados(), solicitud.totalEsperado()));
	}

	@Transactional
	public ComandaRespuesta cambiarEstado(Long comandaId, EstadoComanda nuevo, Long usuarioId) {
		return ComandaRespuesta.de(comandas.cambiarEstado(comandaId, nuevo, usuarioId));
	}

	@Transactional
	public ComandaRespuesta cambiarPreparacion(Long comandaId, EstadoComanda nuevo, Long usuarioId) {
		return ComandaRespuesta.de(comandas.cambiarPreparacion(comandaId, nuevo, usuarioId));
	}

	@Transactional
	public ComandaRespuesta agregarProductos(Long comandaId, AgregarProductosRequest solicitud, Long usuarioId) {
		return ComandaRespuesta.de(comandas.agregarProductos(comandaId, solicitud.aItemsSolicitados(), usuarioId));
	}

	@Transactional
	public ComandaRespuesta quitarLinea(Long comandaId, Long lineaId, Long usuarioId) {
		return ComandaRespuesta.de(comandas.quitarLinea(comandaId, lineaId, usuarioId));
	}

	@Transactional
	public ComandaRespuesta cancelar(Long comandaId, String motivo, Long usuarioId) {
		return ComandaRespuesta.de(comandas.cancelar(comandaId, motivo, usuarioId));
	}

	@Transactional(readOnly = true)
	public ComandaRespuesta obtener(Long id) {
		return ComandaRespuesta.de(repositorio.findById(id)
				.orElseThrow(() -> new EntityNotFoundException("Comanda " + id + " no existe")));
	}

	@Transactional(readOnly = true)
	public List<ComandaResumenRespuesta> listarDelDia(EstadoComanda estado, Long mesaId) {
		if (mesaId != null && mesaId <= 0) {
			throw new SolicitudComandaInvalidaException("mesaId", "El identificador de mesa debe ser mayor que cero");
		}
		LocalDate hoy = LocalDate.now(reloj);
		Instant desde = hoy.atStartOfDay(reloj.getZone()).toInstant();
		Instant hasta = hoy.plusDays(1).atStartOfDay(reloj.getZone()).toInstant();
		return repositorio.listarDelDia(desde, hasta, estado, mesaId);
	}

	@Transactional(readOnly = true)
	public List<ComandaResumenRespuesta> listarListasParaEntrega() {
		return repositorio.listarPorEstado(EstadoComanda.LISTA);
	}

	@Transactional
	public VinculoClienteRespuesta vincularCliente(Long comandaId, String documento, Long usuarioId) {
		Cliente cliente = comandas.vincularCliente(comandaId, documento, usuarioId);
		var disponibles = recompensas.listarDisponibles(cliente.getId(), cliente.getPuntos(), LocalDate.now(reloj))
				.stream().map(VinculoClienteRespuesta.RecompensaDisponible::de).toList();
		return new VinculoClienteRespuesta(comandaId, cliente.getId(), cliente.getNombre(), cliente.getApellido(),
				cliente.getPuntos(), disponibles);
	}

}
