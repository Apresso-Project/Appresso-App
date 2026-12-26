-- 6.5.2: el informe guarda el nombre de quien cerró, para que no cambie si después se edita la cuenta.
alter table informes_cierre add column cerrada_por_nombre varchar(120);

update informes_cierre set cerrada_por_nombre = (
    select u.nombre from jornadas j join usuarios u on u.id = j.cerrada_por_id
    where j.id = informes_cierre.jornada_id);
