package com.appresso.backend.fidelizacion;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.appresso.backend.auth.ErrorRespuesta;
import com.appresso.backend.fidelizacion.RecompensaService.ConflictoRecompensaException;
import com.appresso.backend.fidelizacion.RecompensaService.RecompensaInvalidaException;

import jakarta.persistence.EntityNotFoundException;

/** Errores de los niveles de recompensa con el formato de toda la API: {@code { "mensaje", "campos"? }}. */
@RestControllerAdvice(assignableTypes = RecompensaController.class)
public class RecompensaExceptionHandler {

	private static final String REVISA = "Revisa los datos del nivel.";

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ErrorRespuesta> datosInvalidos(MethodArgumentNotValidException e) {
		Map<String, String> campos = new LinkedHashMap<>();
		for (FieldError error : e.getBindingResult().getFieldErrors()) {
			campos.putIfAbsent(error.getField(), error.getDefaultMessage());
		}
		return ResponseEntity.badRequest().body(new ErrorRespuesta(REVISA, campos));
	}

	@ExceptionHandler(RecompensaInvalidaException.class)
	public ResponseEntity<ErrorRespuesta> invalida(RecompensaInvalidaException e) {
		return ResponseEntity.badRequest().body(new ErrorRespuesta(e.getMessage(), Map.of(e.getCampo(), e.getMessage())));
	}

	@ExceptionHandler(ConflictoRecompensaException.class)
	public ResponseEntity<ErrorRespuesta> conflicto(ConflictoRecompensaException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new ErrorRespuesta(e.getMessage(), Map.of(e.getCampo(), e.getMessage())));
	}

	@ExceptionHandler({ HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class })
	public ResponseEntity<ErrorRespuesta> ilegible() {
		return ResponseEntity.badRequest().body(new ErrorRespuesta("La solicitud no tiene un formato válido."));
	}

	@ExceptionHandler(EntityNotFoundException.class)
	public ResponseEntity<ErrorRespuesta> noEncontrada(EntityNotFoundException e) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorRespuesta(e.getMessage()));
	}

}
