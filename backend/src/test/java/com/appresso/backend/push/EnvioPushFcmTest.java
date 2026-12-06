package com.appresso.backend.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.util.JSONObjectUtils;
import com.nimbusds.jwt.SignedJWT;

/** Firma de la aserción de Google, cuerpo del envío a FCM y lectura de sus respuestas (6.3.2, SCRUM-166), sin red. */
class EnvioPushFcmTest {

	static KeyPair claves;
	static String cuentaDeServicio;

	@BeforeAll
	static void crearCuentaDeServicioDePrueba() throws Exception {
		KeyPairGenerator generador = KeyPairGenerator.getInstance("RSA");
		generador.initialize(2048);
		claves = generador.generateKeyPair();
		String pem = "-----BEGIN PRIVATE KEY-----\n"
				+ Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(claves.getPrivate().getEncoded())
				+ "\n-----END PRIVATE KEY-----\n";
		cuentaDeServicio = JSONObjectUtils.toJSONString(Map.of(
				"type", "service_account",
				"project_id", "appresso-pruebas",
				"private_key_id", "clave-1",
				"private_key", pem,
				"client_email", "fcm@appresso-pruebas.iam.gserviceaccount.com",
				"token_uri", "https://oauth2.googleapis.com/token"));
	}

	@Test
	void leeLaCuentaDeServicioYFirmaUnaAsercionQueGoogleAcepta() throws Exception {
		CredencialesFcm credenciales = CredencialesFcm.leer(cuentaDeServicio);
		assertThat(credenciales.proyecto()).isEqualTo("appresso-pruebas");
		assertThat(credenciales.urlEnvio())
				.isEqualTo("https://fcm.googleapis.com/v1/projects/appresso-pruebas/messages:send");
		assertThat(credenciales.toString()).doesNotContain("PRIVATE").doesNotContain("clave-1");

		Instant ahora = Instant.parse("2026-12-06T20:00:00Z");
		SignedJWT jwt = SignedJWT.parse(credenciales.asercion(ahora));

		assertThat(jwt.verify(new RSASSAVerifier((RSAPublicKey) claves.getPublic()))).isTrue();
		assertThat(jwt.getHeader().getKeyID()).isEqualTo("clave-1");
		assertThat(jwt.getJWTClaimsSet().getIssuer()).isEqualTo("fcm@appresso-pruebas.iam.gserviceaccount.com");
		assertThat(jwt.getJWTClaimsSet().getAudience()).containsExactly("https://oauth2.googleapis.com/token");
		assertThat(jwt.getJWTClaimsSet().getStringClaim("scope")).isEqualTo(CredencialesFcm.ALCANCE);
		assertThat(jwt.getJWTClaimsSet().getExpirationTime().toInstant()).isEqualTo(ahora.plusSeconds(3600));
	}

	@Test
	void unaCuentaDeServicioInvalidaNoDejaArrancarYNoMuestraLaClave() {
		assertThatThrownBy(() -> CredencialesFcm.leer("{\"project_id\":\"x\"}"))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("FCM_CREDENCIALES");
		assertThatThrownBy(() -> CredencialesFcm.leer("no-existe/cuenta.json"))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("No se pudo leer");
	}

	@Test
	@SuppressWarnings("unchecked")
	void elCuerpoLlevaPrioridadAltaVigenciaDe24HorasCanalYDatos() throws Exception {
		MensajePush mensaje = new MensajePush("Solicitud de retiro", "Carlos pide $20.000. Motivo: Hielo",
				Map.of("tipo", "SOLICITUD_RETIRO", "valor", "20000"), "solicitudes_retiro", "solicitud-retiro-7");

		Map<String, Object> cuerpo = JSONObjectUtils.parse(EnvioPushFcm.cuerpoEnvio("token-123", mensaje));
		Map<String, Object> m = (Map<String, Object>) cuerpo.get("message");

		assertThat(m.get("token")).isEqualTo("token-123");
		assertThat((Map<String, Object>) m.get("notification")).containsEntry("title", "Solicitud de retiro")
				.containsEntry("body", "Carlos pide $20.000. Motivo: Hielo");
		assertThat((Map<String, Object>) m.get("data")).containsEntry("tipo", "SOLICITUD_RETIRO")
				.containsEntry("valor", "20000");
		Map<String, Object> android = (Map<String, Object>) m.get("android");
		assertThat(android).containsEntry("priority", "high").containsEntry("ttl", "86400s");
		assertThat((Map<String, Object>) android.get("notification")).containsEntry("channel_id", "solicitudes_retiro")
				.containsEntry("tag", "solicitud-retiro-7");
	}

	@Test
	void distingueLosTokensQueFcmYaNoReconoce() {
		assertThat(EnvioPushFcm.interpretar(200, "{\"name\":\"projects/x/messages/1\"}")).isEqualTo(ResultadoPush.ENVIADO);
		assertThat(EnvioPushFcm.interpretar(404, "{\"error\":{\"status\":\"NOT_FOUND\"}}"))
				.isEqualTo(ResultadoPush.TOKEN_INVALIDO);
		assertThat(EnvioPushFcm.interpretar(400, "{\"error\":{\"details\":[{\"errorCode\":\"UNREGISTERED\"}]}}"))
				.isEqualTo(ResultadoPush.TOKEN_INVALIDO);
		assertThat(EnvioPushFcm.interpretar(400,
				"{\"error\":{\"message\":\"The registration token is not a valid FCM registration token\"}}"))
				.isEqualTo(ResultadoPush.TOKEN_INVALIDO);
		assertThat(EnvioPushFcm.interpretar(500, "")).isEqualTo(ResultadoPush.FALLO);
		assertThat(EnvioPushFcm.interpretar(403, null)).isEqualTo(ResultadoPush.FALLO);
	}

}
