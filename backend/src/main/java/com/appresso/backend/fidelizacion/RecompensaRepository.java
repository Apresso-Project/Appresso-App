package com.appresso.backend.fidelizacion;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RecompensaRepository extends JpaRepository<Recompensa, Long> {

	@Query("""
			select r from Recompensa r left join fetch r.productoGratis
			where r.activa = true and r.puntosMinimos <= :puntos and r.costoPuntos <= :puntos
				and (r.vigenteDesde is null or r.vigenteDesde <= :hoy)
				and (r.vigenteHasta is null or r.vigenteHasta >= :hoy)
				and (r.usoUnico = false or not exists (
					select c.id from CanjeRecompensa c where c.cliente.id = :clienteId and c.recompensa = r
				))
			order by r.puntosMinimos, r.id
			""")
	List<Recompensa> listarDisponibles(@Param("clienteId") Long clienteId, @Param("puntos") int puntos,
			@Param("hoy") LocalDate hoy);

	/** Todos los niveles, del umbral más bajo al más alto (7.2.1). */
	@Query("select r from Recompensa r left join fetch r.productoGratis order by r.puntosMinimos, r.id")
	List<Recompensa> listarNiveles();

	/** Serializa los cambios de estado y umbral incluso cuando todavía no hay niveles. */
	@Query(value = "select id from control_escritura_recompensas where id = 1 for update", nativeQuery = true)
	int bloquearEscritura();

	/** ¿Hay un nivel activo con ese umbral? (RF-54: el umbral es único entre los activos). */
	boolean existsByActivaTrueAndPuntosMinimos(int puntosMinimos);

	/** Igual, sin contar el nivel {@code id} (al editarlo o reactivarlo). */
	boolean existsByActivaTrueAndPuntosMinimosAndIdNot(int puntosMinimos, Long id);
}
