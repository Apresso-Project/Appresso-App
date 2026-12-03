package com.appresso.backend.comandas;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consulta de la pantalla de cocina (RF-23, RF-24, 5.1.1): las comandas confirmadas que aún no se
 * cierran, de la más antigua a la más reciente según su hora de envío (hora de llegada a cocina). Una
 * comanda sin enviar (PENDIENTE) no aparece; una cerrada, tampoco.
 *
 * <p>Cada comanda trae sus productos vigentes y, marcados, los eliminados después del envío. Son dos
 * consultas en total, sin importar cuántas comandas haya: una para las comandas con sus productos y otra
 * para todo lo eliminado de ellas.</p>
 *
 * <p>La pantalla se mantiene al día con los eventos {@code COMANDA_*} de {@code /topic/comandas}
 * (RF-26): al recibir uno vuelve a pedir esta lista. Los eventos los publica {@link ComandaService} al
 * hacer commit; ver docs/api-menu-cocina.md.</p>
 */
@Service
public class CocinaService {

	/** Los tres estados que cocina muestra (RF-COMANDA-ESTADO). */
	static final Set<EstadoComanda> ESTADOS_EN_COCINA =
			EnumSet.of(EstadoComanda.ENVIADA, EstadoComanda.EN_PREPARACION, EstadoComanda.LISTA);

	private final ComandaRepository comandas;
	private final ItemEliminadoComandaRepository eliminados;

	public CocinaService(ComandaRepository comandas, ItemEliminadoComandaRepository eliminados) {
		this.comandas = comandas;
		this.eliminados = eliminados;
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public List<ComandaCocinaRespuesta> comandasActivas() {
		List<Comanda> activas = comandas.findParaCocina(ESTADOS_EN_COCINA);
		if (activas.isEmpty()) {
			return List.of();
		}
		Map<Long, List<ItemEliminadoComanda>> porComanda = eliminados
				.findDeComandas(activas.stream().map(Comanda::getId).toList()).stream()
				.collect(Collectors.groupingBy(e -> e.getComanda().getId()));
		return activas.stream()
				.map(c -> ComandaCocinaRespuesta.de(c, porComanda.getOrDefault(c.getId(), List.of())))
				.toList();
	}

}
