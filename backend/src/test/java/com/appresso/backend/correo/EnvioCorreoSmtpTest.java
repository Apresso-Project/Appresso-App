package com.appresso.backend.correo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.ResourcePropertySource;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(OutputCaptureExtension.class)
class EnvioCorreoSmtpTest {

	@Test
	void configuraElServidorExternoConStarttlsObligatorioYVerificacionDeIdentidad() throws Exception {
		MockEnvironment entorno = new MockEnvironment()
				.withProperty("CORREO_HOST", "smtp.appresso.invalid")
				.withProperty("CORREO_PUERTO", "2525")
				.withProperty("CORREO_REMITENTE", "envios@appresso.invalid");
		entorno.setActiveProfiles("internal");
		entorno.getPropertySources().addLast(new ResourcePropertySource(
				new FileSystemResource("src/main/resources/application.properties")));
		CorreoProperties propiedades = Binder.get(entorno).bindOrCreate("appresso.correo", CorreoProperties.class);
		EnvioCorreoSmtp correo = new EnvioCorreoSmtp(propiedades, entorno);
		JavaMailSenderImpl remitente = (JavaMailSenderImpl) ReflectionTestUtils.getField(correo, "remitente");

		assertThat(remitente).isNotNull();
		assertThat(remitente.getHost()).isEqualTo("smtp.appresso.invalid");
		assertThat(remitente.getPort()).isEqualTo(2525);
		assertThat(propiedades.remitente()).isEqualTo("envios@appresso.invalid");
		assertThat(remitente.getJavaMailProperties())
				.containsEntry("mail.smtp.starttls.enable", "true")
				.containsEntry("mail.smtp.starttls.required", "true")
				.containsEntry("mail.smtp.ssl.checkserveridentity", "true")
				.containsEntry("mail.smtp.connectiontimeout", "10000")
				.containsEntry("mail.smtp.timeout", "10000")
				.containsEntry("mail.smtp.writetimeout", "10000")
				.doesNotContainKeys("mail.smtp.ssl.enable", "mail.smtp.ssl.trust");
	}

	@Test
	void entregaElMensajeDeRecuperacionAlRemitenteConfigurado() {
		JavaMailSenderImpl remitente = mock(JavaMailSenderImpl.class);
		EnvioCorreoSmtp correo = correoConRemitenteSimulado(remitente);

		correo.enviarCodigoRecuperacion("cliente@appresso.invalid", "Cliente", "123456", 15);

		ArgumentCaptor<SimpleMailMessage> mensaje = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(remitente).send(mensaje.capture());
		assertThat(mensaje.getValue().getFrom()).isEqualTo("envios@appresso.invalid");
		assertThat(mensaje.getValue().getTo()).containsExactly("cliente@appresso.invalid");
		assertThat(mensaje.getValue().getText()).contains("123456", "15 minutos");
	}

	@Test
	void manejaElFalloSmtpSinRegistrarLaRespuestaDelServidor(CapturedOutput salida) {
		JavaMailSenderImpl remitente = mock(JavaMailSenderImpl.class);
		doThrow(new MailAuthenticationException("Detalle de autenticación del servidor"))
				.when(remitente).send(any(SimpleMailMessage.class));
		EnvioCorreoSmtp correo = correoConRemitenteSimulado(remitente);

		correo.enviarCodigoRecuperacion("cliente@appresso.invalid", "Cliente", "123456", 15);

		assertThat(salida.getAll()).contains("MailAuthenticationException")
				.doesNotContain("Detalle de autenticación del servidor", "cliente@appresso.invalid", "123456");
	}

	private EnvioCorreoSmtp correoConRemitenteSimulado(JavaMailSenderImpl remitente) {
		CorreoProperties propiedades = new CorreoProperties("smtp.appresso.invalid", 2525, null, null,
				"envios@appresso.invalid");
		EnvioCorreoSmtp correo = new EnvioCorreoSmtp(propiedades, new MockEnvironment());
		ReflectionTestUtils.setField(correo, "remitente", remitente);
		return correo;
	}

}
