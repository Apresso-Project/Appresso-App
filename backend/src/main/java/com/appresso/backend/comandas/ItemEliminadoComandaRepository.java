package com.appresso.backend.comandas;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ItemEliminadoComandaRepository extends JpaRepository<ItemEliminadoComanda, Long> {

	/**
	 * Lo eliminado de varias comandas, con el nombre del producto, en una sola consulta (la pantalla de
	 * cocina la hace una vez por lista, no una por comanda). En el orden en que se eliminó.
	 */
	@Query("""
			select i from ItemEliminadoComanda i
			join fetch i.producto
			where i.comanda.id in :comandas
			order by i.id asc
			""")
	List<ItemEliminadoComanda> findDeComandas(@Param("comandas") Collection<Long> comandas);

}
