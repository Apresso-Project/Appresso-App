package com.appresso.backend.caja;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ConfiguracionEstablecimientoRepository extends JpaRepository<ConfiguracionEstablecimiento, Long> {

	/** La configuración del local. La tabla tiene una sola fila; si hubiera más, manda la primera. */
	Optional<ConfiguracionEstablecimiento> findFirstByOrderByIdAsc();

}
