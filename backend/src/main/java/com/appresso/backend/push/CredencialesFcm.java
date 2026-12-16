package com.appresso.backend.push;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.text.ParseException;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Map;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.util.JSONObjectUtils;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

/**
 * Cuenta de servicio de Firebase (el JSON que se descarga en la consola de Firebase, en «Cuentas de
 * servicio»). Firma la aserción con la que Google entrega un token de acceso para FCM (OAuth 2.0 con
 * JWT, RFC 7523). Se usa nimbus-jose-jwt, que el backend ya tiene, en lugar del SDK de Firebase.
 */
record CredencialesFcm(String proyecto, String correoCuenta, String idClave, RSAPrivateKey clavePrivada,
		String urlToken) {

	/** Permiso que se pide a Google: enviar mensajes de FCM. */
	static final String ALCANCE = "https://www.googleapis.com/auth/firebase.messaging";

	private static final String URL_TOKEN_POR_DEFECTO = "https://oauth2.googleapis.com/token";

	/**
	 * Lee la cuenta de servicio. {@code valor} es el JSON completo (empieza por "{") o la ruta de su
	 * archivo. Si no es válida lanza {@link IllegalStateException}: es mejor que el backend no arranque
	 * a que las notificaciones fallen en silencio.
	 */
	static CredencialesFcm leer(String valor) {
		String json;
		try {
			json = valor.strip().startsWith("{") ? valor : Files.readString(Path.of(valor.strip()));
		} catch (IOException e) {
			throw new IllegalStateException("No se pudo leer el archivo de FCM_CREDENCIALES: " + valor.strip(), e);
		}
		try {
			Map<String, Object> datos = JSONObjectUtils.parse(json);
			String proyecto = texto(datos, "project_id");
			String correo = texto(datos, "client_email");
			String idClave = texto(datos, "private_key_id");
			RSAPrivateKey clave = leerClave(texto(datos, "private_key"));
			Object url = datos.get("token_uri");
			return new CredencialesFcm(proyecto, correo, idClave, clave,
					url instanceof String u && !u.isBlank() ? u : URL_TOKEN_POR_DEFECTO);
		} catch (ParseException | GeneralSecurityException | IllegalArgumentException e) {
			// El detalle podría incluir parte de la clave: no se agrega al mensaje.
			throw new IllegalStateException(
					"FCM_CREDENCIALES no es una cuenta de servicio de Firebase válida (" + e.getClass().getSimpleName()
							+ ")");
		}
	}

	/** La aserción firmada que se cambia por un token de acceso. Vale una hora. */
	String asercion(Instant ahora) throws JOSEException {
		JWSHeader cabecera = new JWSHeader.Builder(JWSAlgorithm.RS256).type(JOSEObjectType.JWT).keyID(idClave)
				.build();
		JWTClaimsSet datos = new JWTClaimsSet.Builder().issuer(correoCuenta).audience(urlToken)
				.claim("scope", ALCANCE).issueTime(Date.from(ahora)).expirationTime(Date.from(ahora.plusSeconds(3600)))
				.build();
		SignedJWT jwt = new SignedJWT(cabecera, datos);
		jwt.sign(new RSASSASigner(clavePrivada));
		return jwt.serialize();
	}

	/** Nunca muestra la clave privada (el toString de un record la incluiría). */
	@Override
	public String toString() {
		return "CredencialesFcm[proyecto=" + proyecto + ", correoCuenta=" + correoCuenta + "]";
	}

	/** Dirección de envío de la API HTTP v1 de FCM para este proyecto. */
	String urlEnvio() {
		return "https://fcm.googleapis.com/v1/projects/" + proyecto + "/messages:send";
	}

	private static String texto(Map<String, Object> datos, String campo) {
		if (datos.get(campo) instanceof String s && !s.isBlank()) {
			return s;
		}
		throw new IllegalArgumentException("Falta " + campo);
	}

	/** Las claves de las cuentas de servicio vienen en PEM PKCS#8 ("BEGIN PRIVATE KEY"). */
	private static RSAPrivateKey leerClave(String pem) throws GeneralSecurityException {
		String base64 = pem.replace("-----BEGIN PRIVATE KEY-----", "").replace("-----END PRIVATE KEY-----", "")
				.replaceAll("\\s", "");
		byte[] der = Base64.getDecoder().decode(base64);
		return (RSAPrivateKey) KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
	}

}
