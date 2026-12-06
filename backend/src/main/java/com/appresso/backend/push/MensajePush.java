package com.appresso.backend.push;

import java.util.Map;

/**
 * Una notificación push. {@code titulo} y {@code cuerpo} los muestra el sistema aunque la app esté
 * cerrada; {@code datos} los lee la app; {@code canal} es el canal de notificaciones de Android;
 * {@code etiqueta} hace que una notificación nueva con la misma etiqueta reemplace a la anterior.
 */
public record MensajePush(String titulo, String cuerpo, Map<String, String> datos, String canal, String etiqueta) {
}
