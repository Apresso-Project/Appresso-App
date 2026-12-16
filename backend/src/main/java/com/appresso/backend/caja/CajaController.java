package com.appresso.backend.caja;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.appresso.backend.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/**
 * Consulta de saldos (RF-39), ingresos (RF-32) y retiros directos (RF-33) de efectivo, solo del
 * administrador, e historial de movimientos (RF-37), del administrador y del cajero, según
 * {@code PoliticaPermisos}. Contratos en docs/api-pagos.md y docs/api-solicitudes-retiro.md.
 */
@RestController
@RequestMapping("/api/caja")
public class CajaController {

	private final SaldoCajaService saldos;
	private final MovimientoCajaService movimientos;
	private final HistorialCajaService historial;

	public CajaController(SaldoCajaService saldos, MovimientoCajaService movimientos, HistorialCajaService historial) {
		this.saldos = saldos;
		this.movimientos = movimientos;
		this.historial = historial;
	}

	@GetMapping("/saldos")
	public SaldosRespuesta saldos() {
		return saldos.saldos();
	}

	/** Historial de pagos, ingresos y retiros, del más reciente al más antiguo (6.3.2, RF-37). */
	@GetMapping("/movimientos")
	public HistorialCajaRespuesta consultarHistorial(@RequestParam(defaultValue = "0") int pagina,
			@RequestParam(defaultValue = "" + HistorialCajaService.TAMANO_POR_DEFECTO) int tamano,
			@RequestParam(required = false) TipoMovimientoCaja tipo,
			@RequestParam(required = false) Long jornadaId, @AuthenticationPrincipal UsuarioAutenticado yo) {
		return historial.consultar(pagina, tamano, tipo, jornadaId, yo.id());
	}

	@PostMapping("/ingresos")
	public ResponseEntity<MovimientoCajaRespuesta> registrarIngreso(@Valid @RequestBody IngresoSolicitud solicitud,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		return responder(movimientos.registrarIngreso(solicitud.valor(), solicitud.fecha(), solicitud.concepto(),
				solicitud.identificadorOperacion(), yo.id()));
	}

	@PostMapping("/retiros")
	public ResponseEntity<MovimientoCajaRespuesta> registrarRetiro(@Valid @RequestBody RetiroSolicitud solicitud,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		return responder(movimientos.registrarRetiro(solicitud.valor(), solicitud.concepto(),
				solicitud.identificadorOperacion(), yo.id()));
	}

	/** 201 si se registró; 200 si era el reintento de un movimiento ya registrado (no cuenta otra vez). */
	private static ResponseEntity<MovimientoCajaRespuesta> responder(MovimientoCajaService.Resultado resultado) {
		return resultado.repetido() ? ResponseEntity.ok(resultado.movimiento())
				: ResponseEntity.status(201).body(resultado.movimiento());
	}

}
