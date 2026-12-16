package com.appresso.backend.caja;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface JornadaRepository extends JpaRepository<Jornada, Long> {

	/** La jornada abierta más reciente (normalmente hay una sola, RF-49). */
	Optional<Jornada> findFirstByEstadoOrderByFechaAperturaDesc(EstadoJornada estado);

	/** La última jornada, abierta o cerrada. */
	Optional<Jornada> findFirstByOrderByFechaAperturaDesc();

	/** Serializa la apertura provisional, aunque aún no haya ninguna jornada, y los ingresos y retiros manuales. */
	@Query(value = "select id from control_apertura_jornada where id = 1 for update", nativeQuery = true)
	int bloquearApertura();

}
