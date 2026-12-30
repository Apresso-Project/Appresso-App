# API de pagos y saldos — Appresso

Contrato del entregable 6.1.1 (RF-28, RF-29, RF-30, RF-31, RF-41, RF-43) para quien lo consuma desde la app Android. El código está en `backend/src/main/java/com/appresso/backend/caja/` y las pruebas en `backend/src/test/java/com/appresso/backend/caja/PagoControllerTest.java`.

Todas las peticiones llevan `Authorization: Bearer <token>` (ver [`api-auth.md`](api-auth.md)). Quién puede usar cada ruta lo decide `PoliticaPermisos` (ver [`permisos-por-rol.md`](permisos-por-rol.md)); el servicio vuelve a validar el rol del medio de pago.

| Código | Cuándo | Cuerpo |
|---|---|---|
| **401** | Sin sesión válida | `{ "mensaje": "Tu sesión no es válida o expiró. Inicia sesión de nuevo." }` |
| **403** | El rol no puede usar esa ruta | `{ "mensaje": "No tienes permiso para realizar esta acción." }` |

## Confirmar un pago

| Método y ruta | Quién | Regla |
|---|---|---|
| `POST /api/pagos/efectivo` | Cajero y administrador | RF-29. El mesero, el cocinero y el cliente reciben 403 |
| `POST /api/pagos/transferencia` | Mesero, cajero y administrador | RF-30, RF-41 |

Cuerpo:

```json
{ "comandaId": 17, "identificadorOperacion": "3f2b6c1e-8d4a-4c55-9a0b-1d2e3f4a5b6c", "totalEsperado": "12500.00" }
```

- `comandaId` es obligatorio.
- El servidor toma el valor del total vigente de la comanda. Android envía `totalEsperado` con el importe mostrado al confirmar. Los clientes anteriores pueden omitirlo.
- `identificadorOperacion` (UUID) es opcional pero **la app debe enviarlo**: se genera una vez por intento de pago y se reenvía igual si no se supo si la petición llegó (RNF-11). Así un reintento no se confunde con un segundo pago.

Respuesta **201** (pago registrado):

```json
{
  "id": 5,
  "comandaId": 17,
  "mesa": "Mesa 3",
  "valor": 12500.00,
  "medio": "EFECTIVO",
  "fecha": "2026-11-18T15:42:10.123Z",
  "confirmadoPorId": 4,
  "confirmadoPorNombre": "Ana Cajera",
  "identificadorOperacion": "3f2b6c1e-8d4a-4c55-9a0b-1d2e3f4a5b6c",
  "jornadaId": 2,
  "comandaEstado": "CERRADA",
  "clienteId": 8,
  "clienteNombre": "Ana Pérez",
  "clientePuntos": 3
}
```

`medio` es `EFECTIVO` o `TRANSFERENCIA`. `fecha` está en UTC.

`clienteId`, `clienteNombre` y `clientePuntos` (7.2.1) solo traen valor si la comanda tiene un cliente vinculado. `clientePuntos` es su saldo **ya con el punto de este pago**, para que el personal se lo diga al cobrar. Sin cliente, o si el cliente suprimió sus datos (Ley 1581), los tres vienen en `null`. En un reintento (200) vienen igual, con el saldo vigente.

### Errores

| Código | Mensaje | Cuándo |
|---|---|---|
| **200** | (el pago ya registrado) | Reintento con el **mismo** `identificadorOperacion`, comanda y medio: devuelve el pago de antes y **no suma otra vez** |
| **400** | `Revisa los datos ingresados.` con `campos.comandaId` | Falta `comandaId` |
| **400** | `La solicitud no tiene un formato válido.` | JSON roto, `comandaId` que no es número o UUID inválido |
| **404** | `Comanda N no existe` | La comanda no existe |
| **409** | `Esta comanda ya fue pagada.` | Ya tiene pago, por cualquier medio o usuario (RF-28, RF-43). También si dos solicitudes llegan a la vez |
| **409** | `Ese identificador de operación ya se usó en otro pago.` | El `identificadorOperacion` pertenece al pago de otra comanda: genera uno nuevo por cada comanda |
| **409** | `La comanda fue cancelada y no admite pagos.` | Está `CERRADA` sin pago: una comanda cerrada sin pago es una cancelada (RF-63) |
| **409** | `La comanda aún no está lista para pagar.` | Su estado no es `LISTA` |
| **409** | `La comanda no tiene un valor por cobrar.` | El total es 0 o menos |
| **409** | `El total de la comanda cambió. Revisa el nuevo importe antes de confirmar.` | El total vigente difiere de `totalEsperado`. Android recarga la comanda y requiere otra confirmación |

La app muestra el `mensaje` del servidor y refresca el detalle de la comanda después de un 409. Si otro dispositivo ya cobró, el estado `CERRADA` impide otro intento.

## Qué pasa al confirmar

1. Se crea el `Pago` (medio, valor, fecha y hora, usuario que lo confirmó). Una comanda solo admite un pago.
2. Se crea un movimiento `PAGO` en el libro de caja con el **mismo medio** y valor.
3. La comanda pasa a `CERRADA`, la mesa queda `DISPONIBLE` y se publica `COMANDA_ESTADO_CAMBIADO` por `/topic/comandas` (ver [`tiempo-real.md`](tiempo-real.md)), que ya trae el estado nuevo y el estado anterior.
4. Si la comanda tiene un cliente vinculado, **le suma 1 punto de fidelidad** (RF-52, 7.2.1) y deja la auditoría `PUNTOS_SUMADOS` con el saldo anterior y el nuevo. Ver [`api-recompensas.md`](api-recompensas.md#acumulación-de-puntos-rf-52).
5. Queda un registro de auditoría `PAGO_REGISTRADO`.

Todo ocurre en una sola transacción: si algo falla, no queda nada a medias.

> Mostrar el código QR no crea ningún registro: el pago existe solo cuando se confirma. El QR y su pantalla son del entregable 6.2.1 ([api-qr-transferencia.md](api-qr-transferencia.md)).

## Saldos

`GET /api/caja/saldos` — solo administrador. Consulta técnica de saldos separados (RF-31).

```json
{ "efectivo": 62500.00, "transferencias": 37500.00, "jornadaId": 2, "calculadoEn": "2026-11-18T15:45:00Z" }
```

Los saldos no se guardan: se calculan sumando el libro de caja (`MovimientoCaja`), cada medio con **sus propios** movimientos, así no se cruzan (RF-31):

- **Efectivo** = saldo inicial de la jornada actual + pagos e ingresos − retiros de esa jornada.
- **Transferencias** = pagos confirmados e ingresos − retiros de todo el historial (no se reinician al cerrar la jornada).

La jornada actual es la abierta; si no hay ninguna, la última que existió (o `jornadaId: null` y efectivo 0 si nunca hubo).

## Registrar un ingreso de efectivo (6.3.1)

`POST /api/caja/ingresos` — solo administrador (RF-32). Los demás roles reciben 403.

```json
{ "valor": "50000.00", "fecha": "2026-12-03T15:00:00Z", "concepto": "Base adicional para cambio",
  "identificadorOperacion": "9a1c2b3d-4e5f-4a6b-8c7d-0e1f2a3b4c5d" }
```

- `valor`: obligatorio, mayor que cero, hasta 12 enteros y 2 decimales.
- `fecha`: obligatoria, fecha y hora ISO-8601 con zona (`Z` o `-05:00`). Puede ser pasada, no futura (se toleran 5 minutos por relojes adelantados).
- `concepto`: obligatorio, hasta 255 caracteres. Se guarda sin espacios al inicio ni al final.
- `identificadorOperacion` (UUID): **obligatorio**. La app lo genera una vez por intento y lo reenvía igual, con los mismos datos, si no supo si la petición llegó (RNF-11).
- El usuario es el de la sesión; no se envía.

Respuesta **201**:

```json
{
  "id": 31,
  "tipo": "INGRESO",
  "medio": "EFECTIVO",
  "valor": 50000.00,
  "fecha": "2026-12-03T15:00:00Z",
  "concepto": "Base adicional para cambio",
  "registradoPorId": 1,
  "registradoPorNombre": "Laura Administradora",
  "jornadaId": 2,
  "identificadorOperacion": "9a1c2b3d-4e5f-4a6b-8c7d-0e1f2a3b4c5d"
}
```

| Código | Mensaje | Cuándo |
|---|---|---|
| **200** | (el movimiento ya registrado) | Reintento con el **mismo** `identificadorOperacion` y los mismos datos: no cuenta otra vez |
| **400** | `Revisa los datos ingresados.` con `campos.valor`, `campos.fecha`, `campos.concepto` o `campos.identificadorOperacion` | Falta un campo o no es válido |
| **400** | `La solicitud no tiene un formato válido.` | JSON roto, valor que no es número, UUID inválido o fecha que no es ISO-8601 con zona |
| **409** | `Ese identificador de operación ya se usó en otro movimiento.` | El identificador pertenece a un movimiento con otros datos, otro tipo u otro usuario |

El ingreso queda como movimiento `INGRESO` de `EFECTIVO` en el libro de caja y como `INGRESO_REGISTRADO` en la auditoría, en una sola transacción. Suma de inmediato al efectivo de `GET /api/caja/saldos` y no toca las transferencias. Se anota siempre en la jornada actual, aunque su fecha sea anterior; si no hay jornada abierta, abre la provisional igual que un pago.

## Registrar un retiro directo de efectivo (6.3.1)

`POST /api/caja/retiros` — solo administrador (RF-33). Los demás roles reciben 403. El cajero usa las solicitudes de retiro (RF-34).

```json
{ "valor": "20000.00", "concepto": "Pago al proveedor de leche",
  "identificadorOperacion": "9a1c2b3d-4e5f-4a6b-8c7d-0e1f2a3b4c5d" }
```

- `valor`, `concepto` e `identificadorOperacion`: las mismas reglas que en un ingreso.
- La fecha la pone el servidor y el usuario es el de la sesión; no se envían.

Respuesta **201**: los mismos campos que un ingreso, con `"tipo": "RETIRO"`. `valor` sigue siendo positivo: el tipo indica que resta.

| Código | Mensaje | Cuándo |
|---|---|---|
| **200** | (el movimiento ya registrado) | Reintento con el **mismo** `identificadorOperacion` y los mismos datos: no cuenta otra vez |
| **400** | `Revisa los datos ingresados.` con `campos.valor`, `campos.concepto` o `campos.identificadorOperacion` | Falta un campo o no es válido |
| **400** | `La solicitud no tiene un formato válido.` | JSON roto, valor que no es número o UUID inválido |
| **409** | `Ese identificador de operación ya se usó en otro movimiento.` | El identificador pertenece a un movimiento con otros datos, otro tipo u otro usuario |
| **409** | `El retiro supera el efectivo disponible en caja.` (también en `campos.valor`) | El valor es mayor que el saldo en efectivo. Se puede retirar exactamente todo el saldo |

El retiro queda en el libro de caja y como `RETIRO_REGISTRADO` en la auditoría, en una sola transacción. Baja de inmediato el efectivo de `GET /api/caja/saldos` y no toca las transferencias. Los retiros se procesan uno tras otro, así dos simultáneos no dejan la caja en negativo. Usa la jornada actual igual que un ingreso.

## Decisiones tomadas

- **Jornada provisional.** El primer cobro, ingreso o retiro sin jornada abierta conserva el efectivo de la última jornada. La primera jornada parte de cero. Se usa un bloqueo en la base de datos para que los cobros simultáneos compartan la jornada provisional. La apertura se audita como `JORNADA_ABIERTA_AUTOMATICA`.
- **El valor lo pone el servidor**, para que el cliente no pueda cobrar otra cantidad.
- Al confirmar el pago, la comanda `LISTA` pasa a `CERRADA` por `ComandaService.cerrarPorPago`. Para anularla se usa el [flujo de cancelación](api-comandas.md#modificar-y-cancelar-una-comanda-422). El cambio genérico a `CERRADA` devuelve **400**.
- El QR corresponde a 6.2.1, la apertura formal a 6.5.2 y los puntos por pago a 7.2.1. CC-03 retiró las vistas financieras de RF-38 y RF-39.
- El cierre de la jornada (totales, base y retiro del excedente) es el entregable 6.5.1: ver [`api-cierre-jornada.md`](api-cierre-jornada.md).

## Ejemplos

```bash
# Administrador consulta los saldos
curl http://localhost:8080/api/caja/saldos -H "Authorization: Bearer $TOKEN_ADMIN"

# Cajero cobra en efectivo
curl -X POST http://localhost:8080/api/pagos/efectivo \
  -H "Authorization: Bearer $TOKEN_CAJERO" -H "Content-Type: application/json" \
  -d '{"comandaId":17,"identificadorOperacion":"3f2b6c1e-8d4a-4c55-9a0b-1d2e3f4a5b6c"}'

# Mesero confirma una transferencia
curl -X POST http://localhost:8080/api/pagos/transferencia \
  -H "Authorization: Bearer $TOKEN_MESERO" -H "Content-Type: application/json" \
  -d '{"comandaId":18}'

# Administrador registra un ingreso y un retiro de efectivo (un identificador nuevo por intento)
curl -X POST http://localhost:8080/api/caja/ingresos   -H "Authorization: Bearer $TOKEN_ADMIN" -H "Content-Type: application/json"   -d '{"valor":"50000.00","fecha":"2026-12-03T15:00:00Z","concepto":"Base","identificadorOperacion":"9a1c2b3d-4e5f-4a6b-8c7d-0e1f2a3b4c5d"}'
curl -X POST http://localhost:8080/api/caja/retiros   -H "Authorization: Bearer $TOKEN_ADMIN" -H "Content-Type: application/json"   -d '{"valor":"20000.00","concepto":"Proveedor","identificadorOperacion":"0b7e6c5d-1a2b-4c3d-9e8f-7a6b5c4d3e2f"}'
```

## Pruebas (SCRUM-108)

`cd backend && ./gradlew test` ejecuta `PagoControllerTest` (seguridad real, H2 y las mismas migraciones de producción). Cubre:

- **Quién confirma qué:** el cajero y el administrador, efectivo y transferencia; el mesero, solo transferencia (403 en efectivo); cocinero y cliente, ninguno (403); sin sesión, 401.
- **Un solo pago por comanda:** el segundo intento responde 409 aunque cambie el medio o el usuario, y no cambia ningún saldo; el reintento con el mismo identificador de operación devuelve el pago de antes sin sumar otra vez.
- **Los saldos no se cruzan:** cada pago suma a su medio, incluso cuando la primera transferencia abre una jornada tras un cierre. `PagosConcurrenciaTest` verifica que los primeros cobros simultáneos comparten una jornada.
- **Contrato:** campos exactos de la respuesta, formato de los errores (400, 404, 409) y quién consulta `GET /api/caja/saldos`.
- **Efectos:** la comanda queda `CERRADA`, la mesa `DISPONIBLE`, se publica el evento de tiempo real y el pago queda en el libro de caja y en la auditoría.

## Pruebas de ingresos y retiros (6.3.1)

| Qué se verifica | Dónde |
|---|---|
| **Permisos:** solo el administrador (los otros cuatro roles, 403; sin sesión, 401), en la ruta y en el servicio | `IngresoEfectivoTest`, `RetiroDirectoTest`, `PoliticaPermisosTest`; en la app, `PermisosTest` |
| **Importes positivos:** 0, negativos y más de 2 decimales dan 400 con `campos.valor`; el libro solo guarda valores positivos | Las mismas y `CajaContratoTest`; en la app, `MovimientoViewModelTest` |
| **Registro de movimientos:** valor, fecha, concepto, usuario y auditoría; lo rechazado no deja rastro; no se puede editar ni borrar | `IngresoEfectivoTest`, `RetiroDirectoTest`, `CajaContratoTest` |
| **Separación de saldos:** pagos, ingresos y retiros mezclados mueven solo su saldo; un retiro no puede usar el dinero de las transferencias; el cliente no puede elegir el medio | `CajaContratoTest` |
| **Contrato:** campos exactos de respuestas y errores | `CajaContratoTest`; en la app, `CajaRepositoryRemotoTest` |
| **Simultáneos y reenvíos:** la caja no queda en negativo y un reenvío cuenta una sola vez | `RetirosConcurrenciaTest` |

**Verificación en PostgreSQL 17 (3 de diciembre de 2026).** Las pruebas de caja y de permisos pasaron también sobre PostgreSQL, con la migración `V9` aplicada (las de concurrencia fijan H2). Con el backend real sobre PostgreSQL, por HTTP: 10 reenvíos simultáneos del mismo ingreso o retiro lo registraron una sola vez, y de 10 retiros simultáneos de 7000 con 10000 en caja se aceptó uno y los otros 9 recibieron 409.

## En la app Android

- `PagosApi` y `PagosRepository` (`data/remote`, `data/pagos`): cada código de este contrato se traduce a un `ResultadoPago`. El valor se lee como `BigDecimal`, nunca como `Double`.
- Pantalla de confirmación (`ui/pagos`): resumen de la comanda, elección del medio y una pregunta «¿Confirmar pago por …?» antes de enviar. Efectivo solo aparece para cajero y administrador; al mesero solo se le ofrece transferencia (ya elegida). El backend igual lo valida (403).
- Si el resultado es incierto, la pantalla conserva el identificador, el medio y el importe revisado. El reintento envía los mismos datos y devuelve el pago anterior si ya estaba registrado.
- Una doble pulsación no envía dos pagos (el botón se deshabilita y el ViewModel ignora la segunda llamada).
- «Cobros» consulta la comanda por número mediante `GET /api/comandas/{id}`. Cuando está `LISTA` y tiene un importe positivo, la pantalla y el diálogo muestran el importe revisado y permiten confirmar.
- Al elegir transferencia, la pantalla muestra el QR del establecimiento antes de confirmar (6.2.1). Ver [api-qr-transferencia.md](api-qr-transferencia.md).
- **Ingresos y retiros directos (6.3.1):** `CajaApi`, `CajaRepository` (`data/caja`) y los formularios de «Caja» (`ui/caja`). La sección muestra el saldo en efectivo (`GET /api/caja/saldos`) y lo vuelve a pedir al entrar y al regresar de un formulario. Solo la ve así el administrador; el cajero que entra a «Caja» sigue viendo la sección provisional. Cada error, de la app o del servidor (`campos`), sale debajo de su campo. La fecha del ingreso se elige en un calendario sin días futuros y viaja con la hora actual. Android guarda el intento cifrado antes del envío. Si el resultado es incierto, el mismo administrador puede reintentar con los datos y el identificador originales después de volver a iniciar sesión o reiniciar la app.
