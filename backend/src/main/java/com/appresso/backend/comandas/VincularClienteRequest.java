package com.appresso.backend.comandas;

import jakarta.validation.constraints.NotBlank;

public record VincularClienteRequest(@NotBlank(message = "Indica el documento del cliente") String documento) {
}
