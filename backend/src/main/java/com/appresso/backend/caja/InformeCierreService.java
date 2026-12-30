package com.appresso.backend.caja;

import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityNotFoundException;

/** Consulta de informes de cierre guardados (6.5.2). Solo lectura; la ruta filtra el rol. */
@Service
public class InformeCierreService {

	/** Cuántos informes devuelve como máximo la lista (los más recientes). */
	static final int LIMITE = 100;

	private final InformeCierreRepository informes;

	public InformeCierreService(InformeCierreRepository informes) {
		this.informes = informes;
	}

	@Transactional(readOnly = true)
	public List<InformeCierreRespuesta> listar() {
		return informes.findAllByOrderByFechaGeneracionDescIdDesc(Limit.of(LIMITE)).stream()
				.map(InformeCierreRespuesta::de).toList();
	}

	@Transactional(readOnly = true)
	public InformeCierreRespuesta deJornada(Long jornadaId) {
		return informes.findByJornadaId(jornadaId).map(InformeCierreRespuesta::de)
				.orElseThrow(() -> new EntityNotFoundException("Esa jornada no tiene informe de cierre."));
	}

}
