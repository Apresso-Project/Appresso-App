package com.appresso.backend.caja;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.appresso.backend.auth.ErrorRespuesta;

import jakarta.persistence.EntityNotFoundException;

/**
 * Errores de {@link CajaController} y {@link SolicitudRetiroController} con el formato de toda la API:
 * {@code { "mensaje", "campos"? }}.
 * Los 401 y 403 los responde la seguridad antes de llegar aquí.
 */
@RestControllerAdvice(assignableTypes = { CajaController.class, SolicitudRetiroController.class })
public class CajaExceptionHandler {

	private static final String REVISA = "Revisa los datos ingresados.";

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ErrorRespuesta> datosInvalidos(MethodArgumentNotValidException e) {
		Map<String, String> campos = new LinkedHashMap<>();
		e.getBindingResult().getFieldErrors()
				.forEach(error -> campos.putIfAbsent(error.getField(), error.getDefaultMessage()));
		return ResponseEntity.badRequest().body(new ErrorRespuesta(REVISA, campos));
	}

	@ExceptionHandler(MovimientoInvalidoException.class)
	public ResponseEntity<ErrorRespuesta> movimientoInvalido(MovimientoInvalidoException e) {
		return ResponseEntity.badRequest().body(new ErrorRespuesta(REVISA, Map.of(e.getCampo(), e.getMessage())));
	}

	@ExceptionHandler(SaldoInsuficienteException.class)
	public ResponseEntity<ErrorRespuesta> saldoInsuficiente(SaldoInsuficienteException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new ErrorRespuesta(e.getMessage(), Map.of("valor", e.getMessage())));
	}

	@ExceptionHandler(SolicitudResueltaException.class)
	public ResponseEntity<ErrorRespuesta> solicitudResuelta(SolicitudResueltaException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorRespuesta(e.getMessage()));
	}

	@ExceptionHandler(OperacionRepetidaException.class)
	public ResponseEntity<ErrorRespuesta> operacionRepetida(OperacionRepetidaException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorRespuesta(e.getMessage()));
	}

	/** Un parámetro con un valor que no existe, p. ej. {@code ?estado=OTRO} o un id que no es número. */
	@ExceptionHandler({ HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class })
	public ResponseEntity<ErrorRespuesta> solicitudIlegible() {
		return ResponseEntity.badRequest().body(new ErrorRespuesta("La solicitud no tiene un formato válido."));
	}

	@ExceptionHandler(EntityNotFoundException.class)
	public ResponseEntity<ErrorRespuesta> noEncontrado(EntityNotFoundException e) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorRespuesta(e.getMessage()));
	}

}
