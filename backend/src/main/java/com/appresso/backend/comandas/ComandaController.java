package com.appresso.backend.comandas;

import java.net.URI;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.appresso.backend.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/**
 * Comandas (4.1.1 y 4.2.1). Quién entra a cada ruta lo decide {@code PoliticaPermisos}; el rol que puede
 * ejecutar cada transición lo decide {@link PoliticaTransiciones} (si no corresponde, 400).
 * Contrato en docs/api-comandas.md.
 */
@RestController
@RequestMapping("/api/comandas")
public class ComandaController {

	private final ComandaApiService servicio;

	public ComandaController(ComandaApiService servicio) {
		this.servicio = servicio;
	}

	/**
	 * Crea la comanda (PENDIENTE) y devuelve las líneas con su subtotal, el subtotal, el descuento y el
	 * total, para que el mesero los vea antes de enviarla a cocina. Sin productos, 400; mesa ocupada o
	 * producto sin stock, 409; descuento no autorizado o vencido, 400 sin crear nada.
	 */
	@PostMapping
	public ResponseEntity<ComandaRespuesta> crear(@Valid @RequestBody ComandaCrearRequest solicitud,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		ComandaRespuesta creada = servicio.crear(solicitud, yo.id());
		return ResponseEntity.created(URI.create("/api/comandas/" + creada.id())).body(creada);
	}

	@GetMapping("/{id}")
	public ComandaRespuesta obtener(@PathVariable Long id) {
		return servicio.obtener(id);
	}

	@GetMapping
	public List<ComandaResumenRespuesta> listarDelDia(@RequestParam(required = false) EstadoComanda estado,
			@RequestParam(required = false) Long mesaId) {
		return servicio.listarDelDia(estado, mesaId);
	}

	/** Comandas listas para entregar, incluidas las de jornadas anteriores que siguen abiertas. */
	@GetMapping("/listas")
	public List<ComandaResumenRespuesta> listarListasParaEntrega() {
		return servicio.listarListasParaEntrega();
	}

	@PostMapping("/{id}/confirmar")
	public ComandaRespuesta confirmar(@PathVariable Long id, @AuthenticationPrincipal UsuarioAutenticado yo) {
		return servicio.cambiarEstado(id, EstadoComanda.ENVIADA, yo.id());
	}

	@PutMapping("/{id}/cliente")
	public VinculoClienteRespuesta vincularCliente(@PathVariable Long id, @Valid @RequestBody VincularClienteRequest solicitud,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		return servicio.vincularCliente(id, solicitud.documento(), yo.id());
	}

	/**
	 * Agrega productos a una comanda enviada o en preparación. Las líneas nuevas se marcan para Cocina
	 * y se descuentan del stock. Datos inválidos, 400. Estado o existencias incompatibles, 409.
	 */
	@PostMapping("/{id}/productos")
	public ComandaRespuesta agregarProductos(@PathVariable Long id, @Valid @RequestBody AgregarProductosRequest solicitud,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		return servicio.agregarProductos(id, solicitud, yo.id());
	}

	/**
	 * Retira una línea de una comanda enviada y abierta (4.2.2). Estado incompatible, 409.
	 * Línea o comanda inexistente, 404.
	 */
	@DeleteMapping("/{id}/lineas/{lineaId}")
	public ComandaRespuesta quitarLinea(@PathVariable Long id, @PathVariable Long lineaId,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		return servicio.quitarLinea(id, lineaId, yo.id());
	}

	/**
	 * Cancela la comanda (RF-63, 4.2.2): queda CERRADA, libera la mesa y devuelve el stock descontado.
	 * Ya cerrada, 409. El cuerpo con el motivo es opcional.
	 */
	@PostMapping("/{id}/cancelar")
	public ComandaRespuesta cancelar(@PathVariable Long id,
			@Valid @RequestBody(required = false) CancelarComandaRequest solicitud,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		return servicio.cancelar(id, solicitud == null ? null : solicitud.motivo(), yo.id());
	}

	/** Avanza la comanda un estado. Transición inválida o rol que no corresponde: 400. */
	@PatchMapping("/{id}/estado")
	public ComandaRespuesta cambiarEstado(@PathVariable Long id, @Valid @RequestBody CambioEstadoRequest solicitud,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		return servicio.cambiarEstado(id, solicitud.estado(), yo.id());
	}

	/**
	 * Cocina avanza la comanda (RF-25): {@code {"estado":"EN_PREPARACION"}} al iniciar y
	 * {@code {"estado":"LISTA"}} al terminar. Solo cocinero y administrador (403 a los demás); cualquier
	 * otra transición (enviar, cerrar, saltar o retroceder) responde 400.
	 */
	@PatchMapping("/{id}/preparacion")
	public ComandaRespuesta cambiarPreparacion(@PathVariable Long id, @Valid @RequestBody CambioEstadoRequest solicitud,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		return servicio.cambiarPreparacion(id, solicitud.estado(), yo.id());
	}

}
