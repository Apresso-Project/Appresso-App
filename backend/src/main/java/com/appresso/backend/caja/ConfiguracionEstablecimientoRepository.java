package com.appresso.backend.caja;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface ConfiguracionEstablecimientoRepository extends JpaRepository<ConfiguracionEstablecimiento, Long> {

	/** Lee la configuración vigente y conserva la primera fila si ya existen datos. */
	Optional<ConfiguracionEstablecimiento> findFirstByOrderByIdAsc();

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<ConfiguracionEstablecimiento> findTopByOrderByIdAsc();

	/** Las primeras escrituras usan la misma clave primaria para crear una sola configuración. */
	@Modifying
	@Query(value = """
			insert into configuracion_establecimiento (id, nombre)
			values (1, :nombre)
			on conflict do nothing
			""", nativeQuery = true)
	void inicializar(@Param("nombre") String nombre);

}
