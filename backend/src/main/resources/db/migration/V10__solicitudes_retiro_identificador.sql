-- 6.3.2 (RNF-11): identifica cada intento de solicitud de retiro del cajero para que un reenvío por
-- fallo de red no cree dos solicitudes. Las filas anteriores quedan con el valor nulo.
alter table solicitudes_retiro add column identificador_operacion uuid;
alter table solicitudes_retiro add constraint uq_solicitud_retiro_identificador unique (identificador_operacion);
