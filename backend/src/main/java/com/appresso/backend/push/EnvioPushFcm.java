package com.appresso.backend.push;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.util.JSONObjectUtils;

/**
 * Envía notificaciones con la API HTTP v1 de Firebase Cloud Messaging.
 * <p>
 * Sin credenciales ({@code FCM_CREDENCIALES} vacía) no se envía nada: con el perfil {@code dev} el
 * contenido se escribe en la consola para poder probar el flujo en local; en otro perfil solo se
 * registra un aviso.
 * <p>
 * Cada notificación lleva prioridad alta y vive 24 horas en FCM: si el teléfono está sin conexión, la
 * recibe al reconectarse (RF-35, RNF-23). Como trae título y cuerpo, Android la muestra aunque la app
 * esté cerrada.
 */
@Component
public class EnvioPushFcm implements EnvioPush {

	private static final Logger log = LoggerFactory.getLogger(EnvioPushFcm.class);

	/** Cuánto vive la notificación en FCM si el teléfono no está conectado. */
	static final String VIGENCIA = "86400s";

	/** Margen para renovar el token de acceso antes de que venza. */
	private static final Duration MARGEN_RENOVACION = Duration.ofMinutes(5);

	private final CredencialesFcm credenciales;
	private final boolean perfilDev;
	private final Clock reloj;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

	private String tokenAcceso;
	private Instant venceTokenAcceso = Instant.EPOCH;

	public EnvioPushFcm(PushProperties propiedades, Environment entorno, Clock reloj) {
		this.credenciales = propiedades.configurado() ? CredencialesFcm.leer(propiedades.credenciales()) : null;
		this.perfilDev = entorno.acceptsProfiles(Profiles.of("dev"));
		this.reloj = reloj;
		if (credenciales != null) {
			log.info("Notificaciones push activas con el proyecto de Firebase {}", credenciales.proyecto());
		}
	}

	@Override
	public ResultadoPush enviar(String tokenDispositivo, MensajePush mensaje) {
		if (credenciales == null) {
			if (perfilDev) {
				log.info("[dev] Sin FCM_CREDENCIALES. Push no enviado: {} — {} {}", mensaje.titulo(), mensaje.cuerpo(),
						mensaje.datos());
			} else {
				log.warn("No hay credenciales de FCM (FCM_CREDENCIALES): no se envió la notificación push.");
			}
			return ResultadoPush.SIN_CONFIGURAR;
		}
		try {
			HttpResponse<String> respuesta = publicar(tokenDispositivo, mensaje, tokenDeAcceso(false));
			if (respuesta.statusCode() == 401) {
				respuesta = publicar(tokenDispositivo, mensaje, tokenDeAcceso(true));
			}
			return interpretar(respuesta.statusCode(), respuesta.body());
		} catch (IOException | JOSEException | ParseException | IllegalStateException e) {
			// Sin el mensaje: podría traer datos de la respuesta de Google.
			log.error("No se pudo enviar la notificación push: {}", e.getClass().getSimpleName());
			return ResultadoPush.FALLO;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return ResultadoPush.FALLO;
		}
	}

	/** Traduce la respuesta de FCM. Los tokens que FCM ya no reconoce se reportan para borrarlos. */
	static ResultadoPush interpretar(int codigo, String cuerpo) {
		if (codigo >= 200 && codigo < 300) {
			return ResultadoPush.ENVIADO;
		}
		String texto = cuerpo == null ? "" : cuerpo;
		if (codigo == 404 || texto.contains("UNREGISTERED")
				|| (codigo == 400 && texto.contains("registration token"))) {
			return ResultadoPush.TOKEN_INVALIDO;
		}
		log.warn("FCM respondió {} al enviar una notificación push", codigo);
		return ResultadoPush.FALLO;
	}

	/** El cuerpo de la petición de envío de la API HTTP v1. */
	static String cuerpoEnvio(String tokenDispositivo, MensajePush m) {
		Map<String, Object> notificacionAndroid = new LinkedHashMap<>();
		notificacionAndroid.put("channel_id", m.canal());
		if (m.etiqueta() != null) {
			notificacionAndroid.put("tag", m.etiqueta());
		}
		Map<String, Object> android = new LinkedHashMap<>();
		android.put("priority", "high");
		android.put("ttl", VIGENCIA);
		android.put("notification", notificacionAndroid);

		Map<String, Object> mensaje = new LinkedHashMap<>();
		mensaje.put("token", tokenDispositivo);
		mensaje.put("notification", Map.of("title", m.titulo(), "body", m.cuerpo()));
		mensaje.put("data", m.datos());
		mensaje.put("android", android);
		return JSONObjectUtils.toJSONString(Map.of("message", mensaje));
	}

	private HttpResponse<String> publicar(String tokenDispositivo, MensajePush mensaje, String acceso)
			throws IOException, InterruptedException {
		HttpRequest peticion = HttpRequest.newBuilder(URI.create(credenciales.urlEnvio()))
				.timeout(Duration.ofSeconds(10))
				.header("Authorization", "Bearer " + acceso)
				.header("Content-Type", "application/json; charset=UTF-8")
				.POST(HttpRequest.BodyPublishers.ofString(cuerpoEnvio(tokenDispositivo, mensaje)))
				.build();
		return http.send(peticion, HttpResponse.BodyHandlers.ofString());
	}

	/** Token de acceso de Google, guardado hasta poco antes de que venza (dura una hora). */
	private synchronized String tokenDeAcceso(boolean renovar)
			throws IOException, InterruptedException, JOSEException, ParseException {
		Instant ahora = reloj.instant();
		if (!renovar && tokenAcceso != null && ahora.isBefore(venceTokenAcceso.minus(MARGEN_RENOVACION))) {
			return tokenAcceso;
		}
		String cuerpo = "grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer",
				StandardCharsets.UTF_8) + "&assertion=" + URLEncoder.encode(credenciales.asercion(ahora),
						StandardCharsets.UTF_8);
		HttpRequest peticion = HttpRequest.newBuilder(URI.create(credenciales.urlToken()))
				.timeout(Duration.ofSeconds(10))
				.header("Content-Type", "application/x-www-form-urlencoded")
				.POST(HttpRequest.BodyPublishers.ofString(cuerpo))
				.build();
		HttpResponse<String> respuesta = http.send(peticion, HttpResponse.BodyHandlers.ofString());
		if (respuesta.statusCode() != 200) {
			throw new IllegalStateException("Google respondió " + respuesta.statusCode() + " al pedir el token de FCM");
		}
		Map<String, Object> datos = JSONObjectUtils.parse(respuesta.body());
		if (!(datos.get("access_token") instanceof String acceso)) {
			throw new IllegalStateException("La respuesta de Google no trae access_token");
		}
		long segundos = datos.get("expires_in") instanceof Number n ? n.longValue() : 3600;
		tokenAcceso = acceso;
		venceTokenAcceso = ahora.plusSeconds(segundos);
		return tokenAcceso;
	}

}
