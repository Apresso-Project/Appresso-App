# API de comandas y mesas (4.1.1 y 4.2.1)

Base: `/api`. Autenticación: `Authorization: Bearer <JWT>`. Quién entra a cada ruta lo define `PoliticaPermisos` (ver `permisos-por-rol.md`). Errores con el formato de siempre: `{"mensaje", "campos"?}`.

## Ciclo de vida

Una comanda pasa por **cinco estados** y solo avanza **un paso por vez** (sin saltos ni retrocesos):

```
PENDIENTE → ENVIADA → EN_PREPARACION → LISTA → CERRADA
```

| Transición | Quién la ejecuta | Qué pasa además |
|---|---|---|
| `PENDIENTE → ENVIADA` | Mesero | Debe tener al menos un producto. Descuenta el inventario (RF-18) y guarda la hora de envío |
| `ENVIADA → EN_PREPARACION` | Cocinero | |
| `EN_PREPARACION → LISTA` | Cocinero | |
| `LISTA → CERRADA` por pago | Cajero (efectivo o transferencia), mesero (transferencia) o administrador | Confirma el cobro y libera la mesa |
| Estado abierto → `CERRADA` por cancelación | Mesero o administrador | Registra la cancelación, devuelve el stock descontado y libera la mesa |

El **administrador** puede ejecutar los avances de estado. Cada cambio queda en `historial_comanda` y se publica por [tiempo real](tiempo-real.md).

El pedido se entrega al cliente cuando está listo. El [pago](api-pagos.md) cierra la comanda al cobrarla. Si se anula sin pago, se usa [Cancelar](#modificar-y-cancelar-una-comanda-422).

### `PATCH /comandas/{id}/estado`

Cuerpo `{"estado": "ENVIADA"}`. La ruta admite los avances a `ENVIADA`, `EN_PREPARACION` y `LISTA`, según el rol. Para cerrar se registra un pago o se usa la ruta de cancelación.

| Resultado | Cuándo |
|---|---|
| **200** `ComandaRespuesta` | Transición válida |
| **400** | Transición a `CERRADA`, estado inválido o faltante, avance fuera de secuencia, rol incorrecto o envío de comanda vacía |
| **404** | La comanda no existe |

### `GET /comandas/{id}`

Detalle (`ComandaRespuesta`). Lo pueden consultar administrador, cajero, mesero y cocinero.

`ComandaRespuesta`: `id, mesaId, mesaNombre, meseroId, clienteId, estado, lineas[{id, productoId, productoNombre, cantidad, precioUnitario, subtotal, observaciones, agregadoDespuesDeEnvio}], subtotal, descuento, total, fechaCreacion, fechaEnvio`.

## Crear comanda (RF-15, RF-16, RF-17)

### `POST /comandas`

Administrador y mesero. El mesero queda registrado como autor. Cuerpo:

```json
{
  "mesaId": 3,
  "items": [ {"productoId": 7, "cantidad": 2, "observaciones": "sin azúcar"} ],
  "clienteId": 12,
  "recompensaId": 4,
  "totalEsperado": "6500.00"
}
```

`clienteId` y `recompensaId` son opcionales (el descuento exige cliente). Android envía `totalEsperado` con el importe que vio el mesero. Si difiere del cálculo vigente, el servidor devuelve **409** con `campos.totalEsperado`. La app actualiza el resumen para que el mesero decida si quiere guardar con el precio nuevo. Los consumidores que omiten el campo reciben el cálculo vigente del servidor.

Al guardar, la comanda nace `PENDIENTE`, la mesa pasa a `OCUPADA` y la respuesta (`201` + `Location`) trae los subtotales, el descuento y el total oficiales. La creación bloquea la fila de la mesa mientras comprueba si tiene una comanda activa. El envío a cocina usa la confirmación descrita abajo.

### Cómo se calcula (`CalculadoraComanda`)

- Subtotal de la línea = cantidad × precio unitario. El precio queda guardado en la línea: cambiar el precio del producto después no altera la comanda.
- Subtotal = suma de los subtotales de las líneas. Total = subtotal − descuento. Todo en pesos con 2 decimales, redondeo HALF_UP.
- Descuento autorizado = el de una **recompensa** de fidelización (RF-54, RF-58): `DESCUENTO_PORCENTAJE` → subtotal × valor / 100; `DESCUENTO_VALOR` → el valor, sin pasar del subtotal (el total nunca es negativo). La recompensa se guarda en la comanda (`recompensa_id`, migración V4), así que subtotal, descuento y total se **recalculan** cada vez que se agrega un producto.
- Una recompensa **no autorizada** (no existe, no es de tipo descuento, está inactiva, fuera de su vigencia, o el cliente no tiene los puntos mínimos) o un descuento sin cliente se rechaza con **400** (`campos.recompensaId`) y no se crea la comanda: el total nunca se modifica.
- El canje de puntos y la aplicación de una recompensa a una comanda ya creada corresponden al módulo de fidelización (7.x, RF-58/RF-59).

### Errores

| Código | Cuándo |
|---|---|
| **400** | Sin productos o `items` vacío (`campos.items`), cantidad < 1, observaciones > 100, `mesaId` / `clienteId` / producto / recompensa inexistente, descuento no autorizado |
| **409** | La mesa ya tiene una comanda abierta (RF-15), producto desactivado o con stock insuficiente (RF-16), o el total vigente difiere del revisado |
| **401 / 403** | Sin sesión / rol sin permiso (cajero, cocinero, cliente) |

## Envío, consulta y vinculación de clientes (4.2.1)

Las tres operaciones de esta sección requieren un JWT de administrador o mesero. Sin sesión devuelven **401**. Cajero, cocinero y cliente reciben **403**.

### Confirmar el envío a cocina (SCRUM-125, RF-18)

`POST /comandas/{id}/confirmar` sin cuerpo. Responde **200** con `ComandaRespuesta` en estado `ENVIADA` y con `fechaEnvio` en UTC.

La confirmación usa la misma transición que `PATCH /comandas/{id}/estado`. Guarda el cambio y el historial junto con el descuento de inventario. Después del commit se emite `COMANDA_ESTADO_CAMBIADO` en `/topic/comandas`, con `estadoAnterior: PENDIENTE` y `estado: ENVIADA`. `GET /comandas/cocina` incluye entonces la comanda bajo la etiqueta **Pendiente** de la pantalla de cocina.

| Resultado | Cuándo |
|---|---|
| **400** | La comanda está vacía o ya salió de `PENDIENTE`. Repetir la confirmación no descuenta stock otra vez. |
| **404** | La comanda no existe. |
| **409** | Hay un producto sin existencias suficientes o que dejó de estar disponible. `campos.items` identifica el producto. Se revierten todos los descuentos y no se publica el cambio. |

### Consultar las comandas del día (SCRUM-126, RF-19)

`GET /comandas` devuelve **200** con un arreglo de resúmenes `[{id, mesaId, mesaNombre, estado, total, fechaCreacion}]`. Incluye las creadas desde las 00:00 de hoy hasta antes de las 00:00 de mañana en la zona del negocio, `America/Bogota` por defecto. Ambos roles ven las comandas de todas las mesas, incluidas las cerradas, de la más reciente a la más antigua. `GET /comandas/{id}` conserva el detalle con sus productos.

- `estado` filtra por uno de los cinco valores del ciclo de vida, en mayúsculas.
- `mesaId` filtra por identificador positivo de la mesa (ver `GET /mesas`).
- Ambos son opcionales y se combinan. Ejemplo `GET /comandas?estado=ENVIADA&mesaId=3`. Un filtro inválido devuelve **400** y una consulta sin coincidencias devuelve `[]`.

### Vincular un cliente por documento (SCRUM-127, RF-22)

`PUT /comandas/{id}/cliente` recibe `{"documento":"1.234.567"}`. Usa la misma normalización que el registro de clientes (quita espacios, puntos y guiones y convierte a mayúsculas). Se permite en los cuatro estados activos, incluida `LISTA` antes del pago.

Devuelve **200** con `{comandaId, clienteId, nombre, apellido, puntos, recompensas}`. Cada recompensa disponible incluye `{id, nombre, descripcion, tipo, valor, productoGratisId, puntosMinimos, costoPuntos}`. El servidor devuelve recompensas activas y vigentes, cuyo mínimo y costo cubre el saldo, y excluye las de un solo uso que ese cliente ya canjeó. Sin recompensas, la respuesta incluye los puntos y `recompensas: []`. Los valores opcionales `descripcion` y `productoGratisId` pueden ser nulos.

Repetir el mismo documento solo vuelve a consultar la ficha. En una comanda activa sin recompensa aplicada, enviar otro documento válido corrige la vinculación. El historial registra el usuario que vinculó al cliente. La operación guarda `clienteId` para que el módulo de fidelización identifique al beneficiario cuando se confirme el pago. La acumulación de puntos y el canje corresponden a sus entregables de fidelización.

| Resultado | Cuándo |
|---|---|
| **400** | Falta el documento o su formato es inválido (`campos.documento`). |
| **404** | Comanda inexistente o «Cliente no encontrado». Si la comanda existe y el cliente no, la comanda conserva su vínculo previo, si lo había. |
| **409** | Comanda cerrada o cambio de cliente en una comanda que ya tiene una recompensa aplicada. |

### Integración con Android

- Usar `POST /comandas/{id}/confirmar` y actualizar el estado local con su respuesta. Ante falla de red, avisar y conservar el estado de pantalla hasta consultar `GET /comandas/{id}`. La respuesta HTTP podría perderse después de que el servidor haya confirmado el envío.
- Cargar `GET /comandas` con los filtros seleccionados. Los eventos de `/topic/comandas` permiten volver a consultar el listado con los mismos filtros. Al tocar una fila, solicitar el detalle mediante su `id`.
- Enviar el documento al `PUT` y mostrar la ficha devuelta. Con «Cliente no encontrado», permitir continuar con la comanda sin asociar y ofrecer el registro según el flujo de clientes. Con `recompensas: []`, mostrar el saldo y el estado vacío.
- Las pruebas unitarias de Android cubren el manejo de pérdida de conexión al confirmar, la consulta posterior del estado, los filtros del listado y la vinculación por documento. La prueba del servidor cubre la entrega por STOMP y la consulta de cocina en menos de 3 segundos en local. Para medir el plazo en el dispositivo de cocina, usa el registro de la prueba piloto.

## Modificar y cancelar una comanda (4.2.2)

Administrador y mesero (los demás, 403; sin sesión, 401). Las tres operaciones responden `200` con la `ComandaRespuesta` actualizada (importes ya recalculados), dejan constancia en `historial_comanda` y avisan por tiempo real.

| Estado de la comanda | Agregar productos | Quitar un producto | Cancelar |
|---|:-:|:-:|:-:|
| `PENDIENTE` | ❌ 409 | ❌ 409 | ✅ (el stock aún no se descontó) |
| `ENVIADA`, `EN_PREPARACION` | ✅ marcados para Cocina | ✅ devuelve el stock | ✅ devuelve el stock |
| `LISTA` | ❌ 409 | ✅ devuelve el stock | ✅ devuelve el stock |
| `CERRADA` (pagada o cancelada) | ❌ 409 | ❌ 409 | ❌ 409 |

### `POST /comandas/{id}/productos` — agregar

Cuerpo: `{"items": [{"productoId": 7, "cantidad": 1, "observaciones": "tibio"}]}`. Todo o nada: si un producto no se puede agregar, no se agrega ninguno.

- Las líneas que ya estaban **no cambian**.
- Cada línea nueva llega con `agregadoDespuesDeEnvio: true` (Cocina la resalta, RF-21) y se **descuenta del stock** de inmediato.
- Publica `COMANDA_MODIFICADA` con los productos agregados.
- Devuelve **400** ante datos inválidos, **409** si la comanda está pendiente, lista o cerrada o si el producto no está disponible, y **404** si la comanda no existe.

### `DELETE /comandas/{id}/lineas/{lineaId}` — quitar un producto

`lineaId` es el `id` de la línea en `ComandaRespuesta.lineas`.

- En una comanda enviada y abierta, las unidades **vuelven al inventario**. Si se retira la última línea, el total queda en cero. Se puede cancelar, o agregar productos mientras siga enviada o en preparación.
- Publica `COMANDA_MODIFICADA` con `itemsEliminados`. El detalle de Cocina conserva la línea retirada con `eliminado: true`.
- Devuelve **409** para una comanda pendiente o cerrada y **404** si la comanda o la línea no existe o la línea pertenece a otra comanda.

### `POST /comandas/{id}/cancelar` — cancelar (RF-63)

Cuerpo opcional: `{"motivo": "El cliente se fue"}` (hasta 200 caracteres; queda en el historial).

- La comanda queda **`CERRADA`** y la mesa vuelve a **`DISPONIBLE`**.
- Si ya se había enviado, **todo lo descontado vuelve al inventario** (movimientos `ENTRADA_MANUAL` ligados a la comanda, con la justificación "Cancelación de la comanda N").
- Publica `COMANDA_CANCELADA` con `estadoAnterior`. Cocina retira la comanda y Android recarga las vistas de Mesas, Listado, Detalle y Cobros.
- Errores: ya cerrada (pagada o cancelada) → **409**; motivo de más de 200 caracteres → **400**; inexistente → **404**.

El historial registra el estado anterior, la fecha, el usuario y el motivo, si se indicó. Una comanda cancelada queda cerrada sin pago y el servidor rechaza cualquier cobro posterior.

## Cocina: iniciar y terminar la preparación (RF-25)

### `PATCH /api/comandas/{id}/preparacion` (SCRUM-148, HU 5.2.1)

Endpoint de la pantalla de cocina. Solo **cocinero** y **administrador**; mesero, cajero y cliente reciben `403`, y sin sesión `401`.

```json
{ "estado": "EN_PREPARACION" }   // o "LISTA"
```

| Estado actual | Destino pedido | Resultado |
|---|---|---|
| ENVIADA | EN_PREPARACION | 200, devuelve la comanda |
| EN_PREPARACION | LISTA | 200, devuelve la comanda |
| cualquier otro par (saltar pasos, repetir, retroceder, PENDIENTE, ENVIADA, CERRADA) | | 400 `{mensaje}`, no cambia nada y no se publica evento |

- Estado ausente o inventado: 400. Comanda inexistente: 404.
- El genérico `PATCH /comandas/{id}/estado` sigue existiendo (lo usa el mesero para enviar), pero la pantalla de cocina usa solo este endpoint.
- **Registro (RF-27):** cada cambio guarda en `HistorialComanda` el estado anterior y el nuevo, la descripción ("Preparación iniciada" / "Comanda lista"), el **usuario** y la **fecha y hora**.
- **Tiempo real (RF-26):** tras confirmar la transacción se publica `COMANDA_ESTADO_CAMBIADO` en `/topic/comandas`, que recibe el dispositivo del mesero sin recargar.
- Pruebas: `PreparacionCocinaTest`.

### `GET /api/comandas/listas` (aviso al mesero, RF-26)

**Mesero y administrador**. Devuelve **200** con los resúmenes `[{id, mesaId, mesaNombre, estado, total, fechaCreacion}]` de todas las comandas en `LISTA`, de la más reciente a la más antigua por fecha de creación, con el identificador como desempate. Incluye comandas de jornadas anteriores que sigan listas. Devuelve `[]` si no hay coincidencias, **401** sin sesión y **403** para los demás roles.

El aviso usa esta consulta al abrir la app, al reconectar y cuando llega un cambio relevante de `/topic/comandas`. Las comandas pagadas o canceladas salen del resultado. La acción «Atendida» se guarda en el dispositivo.

## Mesas (RF-64)

| Método y ruta | Quién | Descripción | Respuesta |
|---|---|---|---|
| `POST /mesas` `{"nombre"}` | Solo administrador | Crea la mesa; queda `DISPONIBLE` | 201 + `Location` |
| `GET /mesas` | Administrador y mesero | Mapa de mesas, ordenado por nombre sin distinguir mayúsculas | 200 |

`MesaRespuesta`: `id, nombre, estado, comandaActivaId`. La referencia es nula si la mesa está libre. Si hay una comanda activa, Android usa su ID para consultarla con `GET /comandas/{id}`, incluso tras un error de conexión al guardar. La mesa pasa a `OCUPADA` al crear la comanda y vuelve a `DISPONIBLE` al cerrarla.

Nombre: obligatorio (vacío o solo espacios → **400** con `campos.nombre`), ≤30 caracteres (400), **único** sin distinguir mayúsculas ni espacios de los extremos (repetido → **409** con `campos.nombre`). Mesero, cajero, cocinero o cliente que intenten crear → **403**; sin sesión → **401**. Crear queda en la auditoría como `MESA_CREADA` (RNF-12). Las mesas no se editan ni se borran en esta historia.

La migración V5 guarda el nombre normalizado con una restricción única. Si una base existente ya contiene nombres que coinciden al normalizarse, deben resolverse antes de aplicar la migración.

## Pruebas que cubren la historia (SCRUM-96)

Todas corren con `cd backend && ./gradlew test` (H2, mismas migraciones de Flyway que producción):

| Clase | Qué prueba |
|---|---|
| `CalculadoraComandaTest` | Subtotal por línea, suma, descuento por porcentaje y valor fijo, redondeo, total nunca negativo, total = subtotal − descuento y la validación del descuento autorizado (activo, vigente, puntos mínimos), contra cálculos hechos a mano |
| `PoliticaTransicionesTest` | Los cinco estados; cada transición con cada uno de los cinco roles; ningún salto, retroceso ni repetición |
| `ComandasControllerTest` | De punta a punta con la seguridad real: mesas (crear, nombre repetido/vacío/largo, 401/403, mapa), crear comanda (totales, descuentos válidos y rechazados sin crear nada, mesa ocupada, stock), ciclo completo con cada rol, transiciones inválidas con 400 sin cambiar el estado, comanda vacía, y el **contrato** (campos exactos del JSON y formato de error) |
| `ComandasConcurrenciaTest` | Dos solicitudes simultáneas dejan una sola comanda activa por mesa y una sola mesa por nombre normalizado. |
| `ServiciosTiempoRealTest` (existente) | Cada operación publica su evento de tiempo real |
| `ModificacionCancelacionTest` (4.2.2, SCRUM-121) | Modificaciones durante los estados enviados, retiro hasta la última línea, reposición, marca en Cocina, cancelación, permisos, cierre genérico rechazado y cobro rechazado tras cancelar. |


## Pruebas de backend de 4.2.1 (SCRUM-128)

| Clase | Cobertura |
|---|---|
| `ComandasControllerTest` | Listado por jornada y sus límites, filtros, acceso, vinculación persistida por documento normalizado, auditoría, recompensas elegibles y errores sin alterar la comanda. |
| `CocinaTiempoRealTest` | Confirmación por API, entrega real por STOMP, aparición en el listado de cocina, reintento sin descuento duplicado y reversión completa por stock insuficiente. |
| `InventarioTest` y `PoliticaPermisosTest` | Envíos concurrentes con bloqueo de inventario y matriz de permisos de los endpoints. |
