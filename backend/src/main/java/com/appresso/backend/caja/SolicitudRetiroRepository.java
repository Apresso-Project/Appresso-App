package com.appresso.backend.caja;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SolicitudRetiroRepository extends JpaRepository<SolicitudRetiro, Long> {

	/** La solicitud que creó un intento anterior con el mismo identificador (RNF-11). */
	Optional<SolicitudRetiro> findByIdentificadorOperacion(UUID identificadorOperacion);

	/** Las más recientes primero; el administrador ve las de todos los cajeros. */
	List<SolicitudRetiro> findByEstadoNotOrderByFechaSolicitudDescIdDesc(EstadoSolicitudRetiro estado, Limit limite);

	List<SolicitudRetiro> findByEstadoOrderByFechaSolicitudDescIdDesc(EstadoSolicitudRetiro estado, Limit limite);

	/** El cajero solo ve las suyas. */
	List<SolicitudRetiro> findByCajeroIdAndEstadoNotOrderByFechaSolicitudDescIdDesc(Long cajeroId,
			EstadoSolicitudRetiro estado, Limit limite);

	List<SolicitudRetiro> findByCajeroIdAndEstadoOrderByFechaSolicitudDescIdDesc(Long cajeroId,
			EstadoSolicitudRetiro estado, Limit limite);

}
