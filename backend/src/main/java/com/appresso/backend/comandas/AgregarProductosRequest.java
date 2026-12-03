package com.appresso.backend.comandas;

import java.util.List;

import com.appresso.backend.comandas.ComandaCrearRequest.Item;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

/**
 * Productos que se agregan a una comanda existente (4.2.2). Cada uno con las mismas reglas que al
 * crearla: producto obligatorio, cantidad de al menos 1 y observaciones de hasta 100 caracteres.
 */
public record AgregarProductosRequest(
		@NotEmpty(message = "Indica al menos un producto para agregar")
		List<@NotNull(message = "El producto es obligatorio") @Valid Item> items) {

	List<ComandaService.ItemSolicitado> aItemsSolicitados() {
		return items.stream()
				.map(i -> new ComandaService.ItemSolicitado(i.productoId(), i.cantidad(), i.observaciones()))
				.toList();
	}

}
