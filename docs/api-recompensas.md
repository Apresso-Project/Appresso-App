# Puntos de fidelidad y niveles de recompensa — Appresso

HU 7.2.1 (RF-52, RF-54, RF-60). SCRUM-157 a SCRUM-162.

## Acumulación de puntos (RF-52)

No hay un endpoint para sumar puntos: el punto se suma **solo** al confirmar el pago de una comanda vinculada a un cliente (`POST /api/pagos/efectivo` o `/transferencia`, ver [`api-pagos.md`](api-pagos.md)).

| Situación | Puntos del cliente |
|---|---|
| Pago confirmado (201) de una comanda con cliente | **+1**. La respuesta del pago trae `clientePuntos` con el saldo nuevo |
| Reintento del mismo pago (200, mismo `identificadorOperacion`) | Sin cambio: ya se sumó la primera vez |
| Pago rechazado (409, 403, 400…): comanda no lista, cancelada, ya pagada, total cambiado | Sin cambio |
| Comanda sin cliente vinculado | No se suma a nadie |
| Cliente que suprimió sus datos (Ley 1581) | No acumula, y el pago no muestra sus datos |
| Dos comandas del mismo cliente pagadas al mismo tiempo | **+2**: el cliente se bloquea antes de sumar |
| La misma comanda cobrada dos veces al mismo tiempo | **+1**: solo un pago se registra |

El punto se suma en la **misma transacción** del pago: si el pago no se guarda, el punto tampoco. Cada suma deja la auditoría `PUNTOS_SUMADOS` ("Pago de la comanda 17: 2 → 3 puntos").

El saldo nuevo se ve de inmediato en la respuesta del cobro, en `GET /api/clientes/{documento}` (personal) y en `GET /api/clientes/yo` (el cliente). No hay caché.

## Niveles de recompensa (RF-54, RF-60)

Un nivel es una recompensa con:

- **`puntosMinimos`** (el umbral): desde cuántos puntos el cliente puede acceder a ella.
- **`costoPuntos`**: cuántos puntos se descuentan al canjearla (7.3.1).

### Endpoints

| Método y ruta | Quién | Qué hace |
|---|---|---|
| `GET /api/recompensas` | Administrador, mesero, cliente | Niveles **activos y vigentes hoy**, del umbral más bajo al más alto |
| `GET /api/recompensas?todas=true` | Solo administrador (otros: 403) | Todos, también desactivados y vencidos |
| `GET /api/recompensas/{id}` | Administrador, mesero, cliente | Uno. Si está desactivado o vencido, 404 para quien no es administrador |
| `POST /api/recompensas` | Administrador | "Guardar nivel". 201 con `Location` |
| `PUT /api/recompensas/{id}` | Administrador | Edita todos los datos |
| `POST /api/recompensas/{id}/desactivar` | Administrador | Deja de aplicarse. Idempotente |
| `POST /api/recompensas/{id}/activar` | Administrador | Vuelve a aplicarse. Idempotente. 409 si otro nivel activo ya tiene su umbral |

Cajero y cocinero: 403. Sin sesión: 401. Las reglas están en `PoliticaPermisos` (ya existían desde 2.3.1).

### Cuerpo (crear y editar)

```json
{
  "nombre": "10 % de descuento",
  "descripcion": "Para clientes frecuentes",
  "tipo": "DESCUENTO_PORCENTAJE",
  "valor": 10,
  "productoGratisId": null,
  "puntosMinimos": 5,
  "costoPuntos": 5,
  "usoUnico": false,
  "activa": true,
  "vigenteDesde": null,
  "vigenteHasta": null
}
```

| Campo | Regla |
|---|---|
| `nombre` | Obligatorio, hasta 100 caracteres |
| `descripcion` | Opcional, hasta 255 |
| `tipo` | `DESCUENTO_PORCENTAJE`, `DESCUENTO_VALOR` o `PRODUCTO_GRATIS` |
| `valor` | Porcentaje de 1 a 100; descuento en pesos mayor que 0; en producto gratis se ignora y se guarda 0 |
| `productoGratisId` | Obligatorio en `PRODUCTO_GRATIS`: un producto que exista y esté activo |
| `puntosMinimos` | De 1 a 100000. **Único entre los niveles activos** |
| `costoPuntos` | De 0 a 100000, configurable independientemente del umbral |
| `usoUnico` | Opcional, por defecto `false` |
| `activa` | Opcional, por defecto `true`: el nivel se aplica en cuanto se guarda |
| `vigenteDesde`, `vigenteHasta` | Opcionales (`AAAA-MM-DD`). Fin antes del inicio: 400 |

La respuesta trae los mismos datos más `id` y `productoGratisNombre`.

### Errores

| Código | Mensaje | Cuándo |
|---|---|---|
| **400** | `Revisa los datos del nivel.` con `campos` | Falta un dato o tiene mal formato |
| **400** | El de la regla, con su campo | Porcentaje fuera de 1–100, descuento en 0, producto gratis sin producto o desactivado, costo fuera de rango |
| **400** | `La fecha de fin debe ser posterior a la de inicio.` (`campos.vigenteHasta`) | RF-60, criterio 3 |
| **400** | `La solicitud no tiene un formato válido.` | JSON roto o `tipo` desconocido |
| **404** | `La recompensa N no existe` | |
| **409** | `Ya existe un nivel para este umbral de puntos.` (`campos.puntosMinimos`) | RF-54, criterio 2: otro nivel **activo** ya tiene ese umbral |

### Decisiones

- **El umbral es único entre los niveles activos.** La migración V9.1 agrega una fila de control que el servicio bloquea antes de crear, editar, activar o desactivar un nivel. Así, un guardado simultáneo con el mismo umbral recibe **409**. Desactivar un nivel libera su umbral.
- **Nunca se borran:** las comandas y los canjes apuntan a ellos. Se desactivan.
- **Se publican de inmediato:** las recompensas disponibles de un cliente (`listarDisponibles`, usado al vincularlo a una comanda) se leen de la base en cada consulta y requieren saldo para el umbral y el costo. Aplicar una recompensa a la comanda y descontar sus puntos corresponde a 7.3.1. Hasta entonces, crear una comanda con `recompensaId` devuelve **400**.
- Cada cambio queda en la auditoría: `RECOMPENSA_CREADA`, `RECOMPENSA_EDITADA`, `RECOMPENSA_DESACTIVADA`, `RECOMPENSA_ACTIVADA`.

## Pruebas

`cd backend && ./gradlew test`:

| Clase | Qué cubre |
|---|---|
| `AcumulacionPuntosTest` (SCRUM-161) | +1 por pago en efectivo y transferencia; varias comandas suman cada una; saldo en la respuesta y al buscar al cliente en menos de 2 s; sin cliente; pagos rechazados (no lista, cancelada, total cambiado, rol sin permiso) no suman; reintento no suma; cliente anonimizado no acumula; auditoría |
| `PuntosConcurrenciaTest` (SCRUM-161) | Pagos simultáneos reales: dos comandas del mismo cliente suman 2; la misma comanda dos veces suma 1; reintentos simultáneos suman 1 |
| `RecompensaControllerTest` (SCRUM-158, 162) | Creación, publicación y desactivación de niveles, costo independiente del umbral, duplicados secuenciales y simultáneos, validación y permisos |
| `ComandasControllerTest` | Rechaza aplicar un descuento a una comanda nueva mientras el canje esté pendiente, incluso si la recompensa está vigente y el cliente tiene puntos suficientes |

## En la app Android

- **Cobros (SCRUM-160):** al confirmar el pago de una comanda con cliente, la pantalla muestra "Ana Pérez ahora tiene 3 puntos".
- **Recompensas y promociones → Niveles (SCRUM-159):** el administrador ve todos los niveles, crea y edita con un formulario ("Guardar nivel") y los activa o desactiva. Los errores del servidor salen junto al campo.
