package com.appresso.backend.push;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Credenciales de Firebase Cloud Messaging ({@code appresso.push.*} en application.properties).
 * {@code credenciales} es la cuenta de servicio de Firebase: la ruta de su archivo JSON o el JSON
 * completo. Va en {@code backend/.env} o en las variables del servidor (FCM_CREDENCIALES), nunca en el
 * repositorio. Vacía: no se envía ninguna notificación (ver {@link EnvioPushFcm}).
 */
@ConfigurationProperties(prefix = "appresso.push")
public record PushProperties(String credenciales) {

	public boolean configurado() {
		return credenciales != null && !credenciales.isBlank();
	}

}
