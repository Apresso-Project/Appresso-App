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
 * Errores de {@link JornadaController} con el formato de toda la API: {@code { "mensaje", "campos"? }}.
 * Los 401 y el 403 por rol los responde la seguridad antes de llegar aquí.
 */
@RestControllerAdvice(assignableTypes = JornadaController.class)
public class JornadaExceptionHandler {

	private static final String REVISA = "Revisa los datos ingresados.";

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ErrorRespuesta> datosInvalidos(MethodArgumentNotValidException e) {
		Map<String, String> campos = new LinkedHashMap<>();
		e.getBindingResult().getFieldErrors()
				.forEach(error -> campos.putIfAbsent(error.getField(), error.getDefaultMessage()));
		return ResponseEntity.badRequest().body(new ErrorRespuesta(REVISA, campos));
	}

	@ExceptionHandler(CierreJornadaException.class)
	public ResponseEntity<ErrorRespuesta> cierreNoPermitido(CierreJornadaException e) {
		return ResponseEntity.status(e.getEstado()).body(new ErrorRespuesta(e.getMessage(), e.getCampos()));
	}

	@ExceptionHandler({ HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class })
	public ResponseEntity<ErrorRespuesta> solicitudIlegible() {
		return ResponseEntity.badRequest().body(new ErrorRespuesta("La solicitud no tiene un formato válido."));
	}

	@ExceptionHandler(EntityNotFoundException.class)
	public ResponseEntity<ErrorRespuesta> noEncontrado(EntityNotFoundException e) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorRespuesta(e.getMessage()));
	}

}
