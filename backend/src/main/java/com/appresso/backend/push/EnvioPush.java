package com.appresso.backend.push;

/**
 * Envío de notificaciones push a un dispositivo. Es una interfaz para que las pruebas puedan
 * reemplazarla y ver qué se habría enviado sin Firebase.
 */
public interface EnvioPush {

	/** Envía la notificación al token FCM de un dispositivo. No lanza excepciones: devuelve el resultado. */
	ResultadoPush enviar(String tokenDispositivo, MensajePush mensaje);

}
