# API de solicitudes de retiro y trazabilidad de caja (6.3.2)

Entregable 6.3.2: el cajero pide un retiro de efectivo, el administrador lo aprueba o lo rechaza, y todos los movimientos de caja quedan consultables con su trazabilidad. Requisitos: RF-34, RF-35, RF-36 y RF-37 (y RNF-11, RNF-12 y RNF-23).

Las reglas de quién usa cada ruta están en [`permisos-por-rol.md`](permisos-por-rol.md). Los errores siguen el formato de toda la API: `{ "mensaje", "campos"? }`. Los saldos y el libro de caja se explican en [`api-pagos.md`](api-pagos.md).

## Enviar una solicitud de retiro (SCRUM-163)

`POST /api/solicitudes-retiro` — cajero (y administrador). Los demás roles reciben 403 (RF-34).

```json
{ "valor": "20000.00", "motivo": "Compra de hielo",
  "identificadorOperacion": "9a1c2b3d-4e5f-4a6b-8c7d-0e1f2a3b4c5d" }
```

- `valor`: obligatorio, mayor que cero, hasta 12 enteros y 2 decimales.
- `motivo`: obligatorio, hasta 255 caracteres. Se guarda sin espacios al inicio ni al final.
- `identificadorOperacion` (UUID): **obligatorio**. La app lo genera una vez por intento y lo reenvía igual, con los mismos datos, si no supo si la petición llegó (RNF-11).
- El cajero es el de la sesión y la fecha la pone el servidor; no se envían.

Respuesta **201**:

```json
{
  "id": 7,
  "valor": 20000.00,
  "motivo": "Compra de hielo",
  "estado": "PENDIENTE",
  "fechaSolicitud": "2026-12-06T19:30:00Z",
  "cajeroId": 3,
  "cajeroNombre": "Carlos Cajero",
  "resueltaPorId": null,
  "resueltaPorNombre": null,
  "fechaResolucion": null,
  "identificadorOperacion": "9a1c2b3d-4e5f-4a6b-8c7d-0e1f2a3b4c5d"
}
```

| Código | Mensaje | Cuándo |
|---|---|---|
| **200** | (la solicitud ya registrada) | Reintento con el **mismo** `identificadorOperacion` y los mismos datos: no crea otra |
| **400** | `Revisa los datos ingresados.` con `campos.valor`, `campos.motivo` o `campos.identificadorOperacion` | Falta un campo o no es válido |
| **400** | `La solicitud no tiene un formato válido.` | JSON roto, valor que no es número o UUID inválido |
| **409** | `Ese identificador de operación ya se usó en otro movimiento.` | El identificador pertenece a una solicitud con otros datos u otro cajero |

**La solicitud no toca el saldo.** Queda `PENDIENTE` y no crea ningún movimiento en el libro de caja: el efectivo de `GET /api/caja/saldos` sigue igual hasta que el administrador la apruebe. Se puede pedir más de lo que hay en caja; el saldo se valida al aprobar. Queda en la auditoría como `SOLICITUD_RETIRO_REGISTRADA`.

## Consultar solicitudes

`GET /api/solicitudes-retiro` — administrador y cajero.

- `?estado=PENDIENTE` (opcional): `PENDIENTE`, `APROBADA` o `RECHAZADA`. Otro valor responde 400 `La solicitud no tiene un formato válido.`
- El **administrador** ve las de todos los cajeros; el **cajero**, solo las suyas.
- Devuelve las 100 más recientes, de la más nueva a la más antigua, con los mismos campos de la respuesta anterior.

## Aprobar o rechazar una solicitud (SCRUM-164)

`PATCH /api/solicitudes-retiro/{id}/decision` — solo administrador (RF-36). Los demás roles reciben 403.

```json
{ "decision": "APROBADA" }
```

`decision`: `APROBADA` o `RECHAZADA`. El administrador es el de la sesión y la fecha la pone el servidor.

Respuesta **200**: la solicitud con su nuevo estado, `resueltaPorId`, `resueltaPorNombre` y `fechaResolucion`.

| Código | Mensaje | Cuándo |
|---|---|---|
| **400** | `Revisa los datos ingresados.` con `campos.decision` | Falta la decisión o es `PENDIENTE` |
| **400** | `La solicitud no tiene un formato válido.` | JSON roto, decisión que no existe o id que no es número |
| **404** | `La solicitud de retiro no existe.` | No hay una solicitud con ese id |
| **409** | `Esta solicitud ya fue aprobada y no se puede cambiar.` / `Esta solicitud ya fue rechazada y no se puede cambiar.` | Ya estaba resuelta: una solicitud se decide **una sola vez** |
| **409** | `El retiro supera el efectivo disponible en caja.` (también en `campos.valor`) | Al aprobar, el valor es mayor que el efectivo en caja. La solicitud **sigue pendiente** |

**Qué pasa al aprobar.** En una sola transacción:

1. Se anota en la jornada actual un movimiento `RETIRO` de `EFECTIVO` por el valor pedido, con el motivo como concepto, el **cajero en `registradoPor`** y el **administrador en `autorizadoPor`**, ligado a la solicitud. El efectivo de `GET /api/caja/saldos` baja de inmediato; las transferencias no cambian.
2. La solicitud pasa a `APROBADA` con el administrador y la fecha de la decisión.
3. Queda la auditoría `SOLICITUD_RETIRO_APROBADA`.

**Qué pasa al rechazar.** La solicitud pasa a `RECHAZADA` con el administrador y la fecha, y queda la auditoría `SOLICITUD_RETIRO_RECHAZADA`. No se crea ningún movimiento y el saldo queda igual.

Las decisiones se atienden una a la vez, con el mismo bloqueo de los ingresos y retiros directos: si dos administradores deciden la misma solicitud al mismo tiempo, solo gana el primero y el segundo recibe 409; una aprobación tampoco puede gastar el efectivo que ya usó otro retiro.
