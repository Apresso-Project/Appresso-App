package com.appresso.backend.caja;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface InformeCierreRepository extends JpaRepository<InformeCierre, Long> {

	/** El informe que se guardó al cerrar esa jornada (uno por jornada). */
	Optional<InformeCierre> findByJornadaId(Long jornadaId);

}
