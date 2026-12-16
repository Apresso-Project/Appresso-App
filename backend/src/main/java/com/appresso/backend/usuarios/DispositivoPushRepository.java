package com.appresso.backend.usuarios;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface DispositivoPushRepository extends JpaRepository<DispositivoPush, Long> {

	/** Borra los dispositivos de la cuenta. Vacía el contexto de persistencia: cargar después lo que se vaya a usar. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from DispositivoPush d where d.usuario.id = :usuarioId")
	int borrarDeCuenta(@Param("usuarioId") Long usuarioId);

	Optional<DispositivoPush> findByTokenFcm(String tokenFcm);

	/** Los dispositivos y sus cuentas activas, para identificar al destinatario de cada aviso. */
	@Query("select d from DispositivoPush d join fetch d.usuario u where u.rol = :rol and u.activo = true")
	List<DispositivoPush> dispositivosDeRolActivo(@Param("rol") Rol rol);

	/** Olvida un token que FCM ya no reconoce. */
	@Transactional
	@Modifying
	@Query("delete from DispositivoPush d where d.tokenFcm = :token")
	int borrarToken(@Param("token") String token);

	/** Da de baja el dispositivo solo si es de esa cuenta (al cerrar sesión). */
	@Modifying
	@Query("delete from DispositivoPush d where d.tokenFcm = :token and d.usuario.id = :usuarioId")
	int borrarTokenDe(@Param("token") String token, @Param("usuarioId") Long usuarioId);

}
