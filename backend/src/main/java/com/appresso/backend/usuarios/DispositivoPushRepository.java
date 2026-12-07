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

	/** Los tokens de los dispositivos de las cuentas activas con ese rol (p. ej. los administradores, RF-35). */
	@Query("select d.tokenFcm from DispositivoPush d where d.usuario.rol = :rol and d.usuario.activo = true")
	List<String> tokensDeRolActivo(@Param("rol") Rol rol);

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
