-- 6.3.1 (RNF-11): identifica cada intento de ingreso o retiro para que un reenvío por fallo de red no
-- se registre dos veces. Queda nulo en los movimientos de pagos, que ya lo guardan en la tabla pagos.
alter table movimientos_caja add column identificador_operacion uuid;
alter table movimientos_caja add constraint uq_mov_caja_identificador unique (identificador_operacion);
