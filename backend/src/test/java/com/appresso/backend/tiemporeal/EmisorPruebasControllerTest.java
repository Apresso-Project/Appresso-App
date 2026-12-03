package com.appresso.backend.tiemporeal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class EmisorPruebasControllerTest {

	@Test
	void alternaEventosDeComandasYCatalogo() {
		PublicadorTiempoReal publicador = mock(PublicadorTiempoReal.class);
		new EmisorPruebasController(publicador).emitirAhora(10, 0);

		verify(publicador, times(5)).publicarComanda(eq(TipoEvento.COMANDA_CREADA), any());
		verify(publicador, times(5)).publicarProducto(eq(TipoEvento.EXISTENCIAS_ACTUALIZADAS), any());
	}

	@Test
	void emiteEventosQueMuevenLaPantallaDeCocina() {
		PublicadorTiempoReal publicador = mock(PublicadorTiempoReal.class);
		new EmisorPruebasController(publicador).emitirCocinaAhora(9, 0);

		// Ciclo de tres: cambio de estado, producto agregado y producto eliminado (5.1.1).
		verify(publicador, times(3)).publicarComanda(eq(TipoEvento.COMANDA_ESTADO_CAMBIADO), any());
		ArgumentCaptor<ComandaEventoDatos> modificadas = ArgumentCaptor.forClass(ComandaEventoDatos.class);
		verify(publicador, times(6)).publicarComanda(eq(TipoEvento.COMANDA_MODIFICADA), modificadas.capture());
		assertThat(modificadas.getAllValues()).filteredOn(d -> !d.itemsAgregados().isEmpty()).hasSize(3);
		assertThat(modificadas.getAllValues()).filteredOn(d -> !d.itemsEliminados().isEmpty()).hasSize(3);
		verify(publicador, never()).publicarComanda(eq(TipoEvento.COMANDA_CREADA), any());
	}

}
