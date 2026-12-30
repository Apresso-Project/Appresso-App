package com.appresso.backend.caja;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;

import org.springframework.data.jpa.repository.JpaRepository;

public interface InformeCierreRepository extends JpaRepository<InformeCierre, Long> {

	/** El informe que se guardó al cerrar esa jornada (uno por jornada). */
	Optional<InformeCierre> findByJornadaId(Long jornadaId);

	@EntityGraph(attributePaths = "jornada")
	List<InformeCierre> findAllByOrderByFechaGeneracionDescIdDesc(Limit limite);

}
