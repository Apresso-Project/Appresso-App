package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.util.Collection;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Sumas del libro de caja que necesita el cierre de jornada (6.5.1, SCRUM-176). Va aparte de
 * {@link MovimientoCajaRepository} porque solo lee: los totales salen siempre de los movimientos.
 */
public interface TotalesJornadaRepository extends Repository<MovimientoCaja, Long> {

	/**
	 * Suma de los movimientos de una jornada con ese medio y alguno de esos tipos. Devuelve
	 * {@code null} si no hay ninguno.
	 */
	@Query("""
			select sum(m.valor) from MovimientoCaja m
			where m.jornada.id = :jornadaId and m.medio = :medio and m.tipo in :tipos
			""")
	BigDecimal sumar(@Param("jornadaId") Long jornadaId, @Param("medio") MedioPago medio,
			@Param("tipos") Collection<TipoMovimientoCaja> tipos);

	/**
	 * Neto de un medio en las jornadas anteriores (pagos e ingresos suman, retiros restan). Es el saldo
	 * con el que empiezan las transferencias, que no se reinician al cerrar. Devuelve {@code null} si
	 * no hay movimientos.
	 */
	@Query("""
			select sum(case when m.tipo = com.appresso.backend.caja.TipoMovimientoCaja.RETIRO
			                then -m.valor else m.valor end)
			from MovimientoCaja m
			where m.medio = :medio and m.jornada.id < :jornadaId
			""")
	BigDecimal netoAntesDe(@Param("jornadaId") Long jornadaId, @Param("medio") MedioPago medio);

}
