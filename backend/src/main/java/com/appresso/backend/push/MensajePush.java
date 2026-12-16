package com.appresso.backend.push;

import java.util.Map;

/** La app valida el destinatario antes de mostrar el título y el cuerpo. */
public record MensajePush(String titulo, String cuerpo, Map<String, String> datos) {
}
