package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MovimientoCajaRepository extends JpaRepository<MovimientoCaja, Long> {

	/** El movimiento que creó un intento anterior con el mismo identificador (RNF-11). */
	Optional<MovimientoCaja> findByIdentificadorOperacion(UUID identificadorOperacion);

	/**
	 * Suma de un medio en una jornada: pagos e ingresos suman, retiros restan (RF-31, RF-37).
	 * Devuelve {@code null} si no hay movimientos.
	 */
	@Query("""
			select sum(case when m.tipo = com.appresso.backend.caja.TipoMovimientoCaja.RETIRO
			                then -m.valor else m.valor end)
			from MovimientoCaja m
			where m.medio = :medio and m.jornada.id = :jornadaId
			""")
	BigDecimal sumarPorMedioEnJornada(@Param("medio") MedioPago medio, @Param("jornadaId") Long jornadaId);

	/** Igual que la anterior, pero de todo el historial. Devuelve {@code null} si no hay movimientos. */
	@Query("""
			select sum(case when m.tipo = com.appresso.backend.caja.TipoMovimientoCaja.RETIRO
			                then -m.valor else m.valor end)
			from MovimientoCaja m
			where m.medio = :medio
			""")
	BigDecimal sumarPorMedio(@Param("medio") MedioPago medio);

	// ---------------------------------------------------------------- historial (6.3.2, RF-37)
	// Del más reciente al más antiguo, con quién lo registró y quién lo autorizó en la misma consulta.

	@EntityGraph(attributePaths = { "jornada", "registradoPor", "autorizadoPor", "pago", "solicitudRetiro" })
	Page<MovimientoCaja> findAllByOrderByFechaDescIdDesc(Pageable paginacion);

	@EntityGraph(attributePaths = { "jornada", "registradoPor", "autorizadoPor", "pago", "solicitudRetiro" })
	Page<MovimientoCaja> findByTipoOrderByFechaDescIdDesc(TipoMovimientoCaja tipo, Pageable paginacion);

	@EntityGraph(attributePaths = { "jornada", "registradoPor", "autorizadoPor", "pago", "solicitudRetiro" })
	Page<MovimientoCaja> findByJornadaIdOrderByFechaDescIdDesc(Long jornadaId, Pageable paginacion);

	@EntityGraph(attributePaths = { "jornada", "registradoPor", "autorizadoPor", "pago", "solicitudRetiro" })
	Page<MovimientoCaja> findByJornadaIdAndTipoOrderByFechaDescIdDesc(Long jornadaId, TipoMovimientoCaja tipo,
			Pageable paginacion);

}
