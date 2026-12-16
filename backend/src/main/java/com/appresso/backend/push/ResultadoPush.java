package com.appresso.backend.push;

/** Qué pasó con una notificación. */
public enum ResultadoPush {

	/** FCM la aceptó; la entrega al teléfono la hace FCM (si está sin conexión, al reconectarse). */
	ENVIADO,
	/** El token ya no existe (la app se desinstaló o el token cambió): hay que olvidarlo. */
	TOKEN_INVALIDO,
	/** No se pudo enviar esta vez (red, credenciales, FCM caído). */
	FALLO,
	/** No hay credenciales de FCM configuradas: no se intentó. */
	SIN_CONFIGURAR

}
