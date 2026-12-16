package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import com.appresso.backend.push.EnvioPush;
import com.appresso.backend.push.MensajePush;
import com.appresso.backend.push.ResultadoPush;
import com.appresso.backend.usuarios.DispositivoPush;
import com.appresso.backend.usuarios.DispositivoPushRepository;
import com.appresso.backend.usuarios.Rol;

/**
 * Notificación push al administrador cuando un cajero envía una solicitud de retiro (6.3.2, RF-35):
 * llega a los teléfonos de todas las cuentas de administrador activas, con el cajero, el valor y el
 * motivo, aunque la app esté cerrada.
 * <p>
 * Se envía después del commit (la solicitud ya existe si el administrador abre la app) y en otro hilo,
 * para no demorar la respuesta al cajero. Si un envío falla, la solicitud igual queda pendiente y
 * visible en la app hasta que se resuelva. Los tokens que FCM ya no reconoce se borran.
 */
@Component
public class AvisoSolicitudRetiro {

	private static final Logger log = LoggerFactory.getLogger(AvisoSolicitudRetiro.class);

	/** Valor de {@code datos.tipo}: la app decide con él qué hacer con la notificación. */
	public static final String TIPO = "SOLICITUD_RETIRO";

	private final DispositivoPushRepository dispositivos;
	private final EnvioPush envio;
	private final Clock reloj;

	public AvisoSolicitudRetiro(DispositivoPushRepository dispositivos, EnvioPush envio, Clock reloj) {
		this.dispositivos = dispositivos;
		this.envio = envio;
		this.reloj = reloj;
	}

	@Async
	@TransactionalEventListener
	public void avisar(SolicitudRetiroRegistrada evento) {
		List<DispositivoPush> destinos = dispositivos.dispositivosDeRolActivo(Rol.ADMINISTRADOR);
		if (destinos.isEmpty()) {
			log.info("Solicitud de retiro {}: ningún administrador tiene un teléfono registrado para avisos.",
					evento.solicitudId());
			return;
		}
		int enviados = 0;
		for (DispositivoPush destino : destinos) {
			String token = destino.getTokenFcm();
			ResultadoPush resultado = envio.enviar(token, mensaje(evento, destino.getUsuario().getId()));
			if (resultado == ResultadoPush.ENVIADO) {
				enviados++;
			} else if (resultado == ResultadoPush.TOKEN_INVALIDO) {
				dispositivos.borrarToken(token);
			}
		}
		// La demora del lado del servidor, para la medición de SCRUM-171 (docs/medicion-push.md).
		log.info("Solicitud de retiro {}: aviso aceptado por FCM para {} de {} teléfono(s) de administrador, {} ms "
				+ "después de registrarla.", evento.solicitudId(), enviados, destinos.size(),
				Duration.between(evento.fechaSolicitud(), reloj.instant()).toMillis());
	}

	/** El destinatario permite validar la cuenta local antes de mostrar el aviso. */
	MensajePush mensaje(SolicitudRetiroRegistrada e, Long destinatarioId) {
		Map<String, String> datos = new LinkedHashMap<>();
		datos.put("tipo", TIPO);
		datos.put("solicitudId", String.valueOf(e.solicitudId()));
		datos.put("destinatarioId", String.valueOf(destinatarioId));
		datos.put("cajero", e.cajeroNombre());
		datos.put("valor", e.valor().toPlainString());
		datos.put("motivo", e.motivo());
		datos.put("fechaSolicitud", e.fechaSolicitud().toString());
		String cuerpo = e.cajeroNombre() + " pide " + pesos(e.valor()) + ". Motivo: " + e.motivo();
		return new MensajePush("Solicitud de retiro", cuerpo, datos);
	}

	/** Formato colombiano: $20.000 o $20.000,50. */
	static String pesos(BigDecimal valor) {
		DecimalFormatSymbols simbolos = new DecimalFormatSymbols();
		simbolos.setGroupingSeparator('.');
		simbolos.setDecimalSeparator(',');
		DecimalFormat formato = new DecimalFormat(valor.stripTrailingZeros().scale() > 0 ? "#,##0.00" : "#,##0",
				simbolos);
		formato.setRoundingMode(RoundingMode.HALF_UP);
		return "$" + formato.format(valor);
	}

}
