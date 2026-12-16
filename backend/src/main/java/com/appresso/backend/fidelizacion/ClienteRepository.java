package com.appresso.backend.fidelizacion;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface ClienteRepository extends JpaRepository<Cliente, Long> {

	// La proyección obtiene el saldo y los pagos en la misma lectura de la base.
	String RESPUESTA_CON_PUNTOS = """
			select new com.appresso.backend.fidelizacion.ClienteRespuesta(
				c.id, c.nombre, c.apellido, c.documento, c.puntos,
				(select count(p) from Pago p where p.comanda.cliente.id = c.id))
			from Cliente c
			""";

	Optional<Cliente> findByDocumento(String documento);

	boolean existsByDocumento(String documento);

	Optional<Cliente> findByUsuarioId(Long usuarioId);

	@Query(RESPUESTA_CON_PUNTOS + "where c.documento = :documento")
	Optional<ClienteRespuesta> respuestaPorDocumento(@Param("documento") String documento);

	@Query(RESPUESTA_CON_PUNTOS + "where c.usuario.id = :usuarioId")
	Optional<ClienteRespuesta> respuestaPorUsuario(@Param("usuarioId") Long usuarioId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from Cliente c where c.documento = :documento and c.aceptoTratamientoDatos = true")
	Optional<Cliente> bloquearRegistradoPorDocumento(@Param("documento") String documento);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from Cliente c where c.id = :id")
	Optional<Cliente> bloquearPorId(@Param("id") Long id);

	/** Comandas del cliente: son registros comerciales que se conservan (Ley 1581, art. 15). */
	@Query("select case when count(c) > 0 then true else false end from Comanda c where c.cliente.id = :id")
	boolean tieneComandas(@Param("id") Long clienteId);

	/** Canjes de recompensas del cliente: también son parte del historial comercial. */
	@Query("select case when count(c) > 0 then true else false end from CanjeRecompensa c where c.cliente.id = :id")
	boolean tieneCanjes(@Param("id") Long clienteId);

	/**
	 * Las notificaciones son solo mensajes para el cliente: se borran al suprimir sus datos.
	 * Es un borrado directo en la base: por eso vacía el contexto de persistencia al terminar
	 * ({@code clearAutomatically}), para que no queden en memoria notificaciones ya borradas que
	 * apunten al cliente. Quien la usa debe cargar el cliente <b>después</b> de llamarla.
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from Notificacion n where n.cliente.id = :id")
	int borrarNotificaciones(@Param("id") Long clienteId);

}
