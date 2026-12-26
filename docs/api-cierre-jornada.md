# API de cierre de jornada — Appresso

Contrato del entregable **6.5.1 · Cierre de caja y totales** (SCRUM-141; RF-44, RF-45, RF-47). El código está en `backend/src/main/java/com/appresso/backend/caja/` (`JornadaController`, `CierreJornadaService`) y las pruebas en `backend/src/test/java/com/appresso/backend/caja/CierreJornadaTest.java`.

**Cerrar la caja y cerrar el día son la misma acción.** La hacen el cajero y el administrador. Todas las peticiones llevan `Authorization: Bearer <token>` (ver [`api-auth.md`](api-auth.md)). Las reglas por rol ya estaban en `PoliticaPermisos` (ver [`permisos-por-rol.md`](permisos-por-rol.md)); el servicio vuelve a validar el rol.

| Código | Cuándo | Cuerpo |
|---|---|---|
| **401** | Sin sesión válida | `{ "mensaje": "Tu sesión no es válida o expiró. Inicia sesión de nuevo." }` |
| **403** | Mesero, cocinero o cliente | `{ "mensaje": "No tienes permiso para realizar esta acción." }` |

## Totales de la jornada abierta

`GET /api/jornadas/actual` — cajero y administrador. Sirve para revisar los totales antes de cerrar.

Respuesta **200**:

```json
{
  "jornadaId": 7,
  "fechaApertura": "2026-12-14T12:00:00Z",
  "abiertaPorNombre": "Ana Cajera",
  "efectivo":       { "saldoInicial": 50000.00, "ingresos": 320000.00, "egresos": 20000.00, "saldoFinal": 350000.00 },
  "transferencias": { "saldoInicial": 80000.00, "ingresos": 145000.00, "egresos": 0, "saldoFinal": 225000.00 },
  "efectivoDisponible": 350000.00,
  "calculadoEn": "2026-12-14T20:00:00Z"
}
```

Los totales no se guardan mientras la jornada está abierta: se suman del libro de caja (`MovimientoCaja`), **cada medio con sus propios movimientos** (RF-31):

- `ingresos` = pagos + ingresos manuales de la jornada; `egresos` = retiros de la jornada.
- `saldoFinal = saldoInicial + ingresos − egresos`.
- **Efectivo:** `saldoInicial` es el saldo inicial de la jornada.
- **Transferencias:** `saldoInicial` es el neto de las jornadas anteriores, porque las transferencias no se reinician al cerrar (igual que en `GET /api/caja/saldos`).
- `efectivoDisponible` es el efectivo que hay ahora en caja: lo máximo que pueden sumar la base y el retiro del cierre.

| Código | Mensaje | Cuándo |
|---|---|---|
| **404** | `No hay una jornada abierta. Se abre sola con el primer cobro, ingreso o retiro.` | No hay jornada abierta (ya se cerró y no ha habido movimientos) |

## Cerrar la jornada

`POST /api/jornadas/cierre` — cajero y administrador (RF-44).

```json
{ "jornadaId": 7, "baseSiguienteJornada": "50000.00", "retiroExcedente": "300000.00" }
```

- `jornadaId`: obligatorio. La jornada cuyos totales vio quien confirma. Si ya está cerrada, el cierre se rechaza: así un segundo envío nunca cierra (ni retira) dos veces.
- `baseSiguienteJornada`: obligatorio, **0 o más**, hasta 12 enteros y 2 decimales. Es el efectivo que se deja para dar cambio en la siguiente jornada (RF-47).
- `retiroExcedente`: opcional, 0 o más. **Solo el administrador** lo envía con un valor mayor que 0. El cajero que quiera retirar envía una **solicitud de retiro** (RF-34, entregable 6.3.2).
- **`baseSiguienteJornada + retiroExcedente` no puede superar `efectivoDisponible`.** Se puede usar exactamente todo.
- La fecha y el usuario los pone el servidor; no se envían.

Respuesta **200** (el informe del cierre):

```json
{
  "jornadaId": 7,
  "fechaApertura": "2026-12-14T12:00:00Z",
  "fechaCierre": "2026-12-15T03:00:00Z",
  "cerradaPorId": 1,
  "cerradaPorNombre": "Laura Administradora",
  "efectivo":       { "saldoInicial": 50000.00, "ingresos": 320000.00, "egresos": 320000.00, "saldoFinal": 50000.00 },
  "transferencias": { "saldoInicial": 80000.00, "ingresos": 145000.00, "egresos": 0, "saldoFinal": 225000.00 },
  "efectivoDisponible": 350000.00,
  "baseSiguienteJornada": 50000.00,
  "retiroExcedente": 300000.00,
  "excedenteEnCaja": 0.00
}
```

- `efectivo` ya incluye el retiro del cierre entre los `egresos` (aquí 20000 + 300000).
- `efectivoDisponible` es el efectivo que había **antes** del retiro.
- `excedenteEnCaja = efectivo.saldoFinal − baseSiguienteJornada`: lo que queda en caja además de la base. Si cerró el cajero, es lo que debe pedir con una solicitud de retiro.

### Errores

| Código | Mensaje | Cuándo |
|---|---|---|
| **400** | `Revisa los datos ingresados.` con `campos.jornadaId`, `campos.baseSiguienteJornada` o `campos.retiroExcedente` | Falta un campo, es negativo o tiene más de 2 decimales |
| **400** | `La solicitud no tiene un formato válido.` | JSON roto o un valor que no es número |
| **403** | `Solo el administrador retira efectivo al cerrar. Si necesitas retirar, envía una solicitud de retiro.` (también en `campos.retiroExcedente`) | El cajero envió un `retiroExcedente` mayor que 0 |
| **404** | `Jornada N no existe` | El `jornadaId` no existe |
| **409** | `Esta jornada ya fue cerrada.` | Segundo envío, o dos dispositivos cerrando a la vez |
| **409** | `La base y el retiro suman más que el efectivo disponible en caja.` (en `campos.baseSiguienteJornada` y, si se envió, `campos.retiroExcedente`) | `base + retiro > efectivoDisponible` |

Un cierre rechazado no deja rastro: la jornada sigue abierta, sin informe ni movimientos nuevos.

## Qué pasa al cerrar

Todo ocurre en una sola transacción:

1. Si hay retiro, se registra un movimiento `RETIRO` de `EFECTIVO` en la jornada, con el concepto «Retiro del excedente al cerrar la jornada», registrado y autorizado por el administrador (auditoría `RETIRO_CIERRE_REGISTRADO`). Así **los totales del informe coinciden con la suma de los movimientos del día**.
2. La jornada pasa a `CERRADA` con `fechaCierre`, `cerradaPor`, `baseSiguienteJornada` y `retiroExcedente`.
3. Se guarda el `InformeCierre` con los totales por medio de pago (efectivo y transferencias) y la base reservada.
4. Queda un registro de auditoría `JORNADA_CERRADA` con los saldos finales, la base y el retiro.

**La siguiente jornada** se abre sola con el primer cobro, ingreso o retiro (jornada provisional, ver [`api-pagos.md`](api-pagos.md#decisiones-tomadas)) y parte del efectivo que quedó en caja: el `efectivo.saldoFinal` del informe. Si el administrador retiró todo lo que sobraba, ese saldo es igual a la base. Si cerró el cajero, el excedente sigue en caja hasta que el administrador lo retire o apruebe una solicitud de retiro. La apertura formal con la base es del entregable 6.5.2.

### Concurrencia

El cierre se atiende uno tras otro con los ingresos y retiros manuales (`JornadaRepository.bloquearApertura`) y bloquea la fila de la jornada (`bloquearPorId`): dos cierres simultáneos de la misma jornada no pueden pasar los dos; el segundo recibe 409.

**Límite conocido:** un cobro (`POST /api/pagos/...`) que empieza justo mientras se cierra puede quedar anotado en la jornada que se está cerrando, porque `PagoService` toma la jornada abierta sin bloquearla. Para cerrarlo del todo, `JornadaActualService.obtenerOAbrir` debería bloquear la jornada; se dejó fuera para no tocar el módulo de pagos en este entregable.

## Relación con 6.3.2 (solicitudes de retiro)

El backend del cierre **no depende del código de 6.3.2**: no usa sus endpoints, tablas ni migraciones (no hay migración nueva; las columnas del cierre ya estaban en `V1`). Con 6.3.2 ya integrado en `main`:

- El cajero que quiera retirar usa la solicitud de retiro. En la app, la pantalla de cierre del cajero tiene el botón **«Enviar una solicitud de retiro»**, junto a la nota del formulario y en el resultado del cierre si queda excedente en caja; abre la sección «Solicitudes de retiro».
- Si el administrador aprueba la solicitud después del cierre, el retiro se descuenta del efectivo que quedó en caja (la jornada siguiente parte del saldo final, no solo de la base), así que no falla por saldo insuficiente.
- Una solicitud aprobada **antes** del cierre ya es un retiro de la jornada: aparece en los egresos del informe.

## Ejemplos

```bash
# Cajero revisa los totales y cierra con una base de 50000
curl http://localhost:8080/api/jornadas/actual -H "Authorization: Bearer $TOKEN_CAJERO"
curl -X POST http://localhost:8080/api/jornadas/cierre \
  -H "Authorization: Bearer $TOKEN_CAJERO" -H "Content-Type: application/json" \
  -d '{"jornadaId":7,"baseSiguienteJornada":"50000"}'

# Administrador cierra, deja 50000 de base y retira 300000
curl -X POST http://localhost:8080/api/jornadas/cierre \
  -H "Authorization: Bearer $TOKEN_ADMIN" -H "Content-Type: application/json" \
  -d '{"jornadaId":7,"baseSiguienteJornada":"50000","retiroExcedente":"300000"}'
```

## Pruebas

| Qué se verifica | Dónde |
|---|---|
| **Totales:** efectivo y transferencias separados; el informe coincide con la suma de los movimientos del día | `CierreJornadaTest` |
| **Cierre:** fecha, usuario, base, retiro, informe y auditoría; la siguiente jornada parte del efectivo que quedó | `CierreJornadaTest` |
| **Efectivo insuficiente:** base + retiro > disponible da 409 y no deja rastro; exactamente todo sí se puede | `CierreJornadaTest`; en la app, `CierreJornadaViewModelTest` |
| **Retiro solo del administrador:** el cajero recibe 403 con la indicación de la solicitud | `CierreJornadaTest`; en la app, el cajero no ve el campo ni lo envía |
| **Cierres duplicados:** el segundo cierre da 409 y no crea otro informe ni otro retiro | `CierreJornadaTest` |
| **Permisos:** mesero, cocinero y cliente reciben 403; sin sesión, 401 | `CierreJornadaTest`, `PoliticaPermisosTest` |
| **Contrato en la app:** rutas, cuerpo enviado, 404 sin jornada, 403 y 409 con campos, caída de red | `CierreJornadaRepositoryRemotoTest` |
| **Confirmación y cancelación:** nada se envía sin confirmar; cancelar conserva los datos; doble pulsación envía uno solo | `CierreJornadaViewModelTest` |

## En la app Android

- `JornadasApi` y `CierreJornadaRepository` (`data/remote`, `data/caja`). Los valores se leen como `BigDecimal`, nunca como `Double`.
- Pantalla `ui/caja/CierreJornadaScreen` con su `CierreJornadaViewModel`:
  - Muestra los totales de efectivo y de transferencias y el efectivo disponible.
  - **Cajero:** al entrar a «Caja» ve directamente el cierre. Solo escribe la base; se le indica que el retiro se pide con una solicitud.
  - **Administrador:** en «Caja» tiene el botón «Cerrar la jornada». Escribe la base y, si quiere, el retiro del excedente.
  - Antes de enviar valida lo mismo que el servidor (incluido base + retiro ≤ disponible) y pregunta «¿Cerrar la jornada?» con la base, el retiro y lo que quedará en caja. «Cancelar» no envía nada.
  - Si el servidor rechaza, cada error sale debajo de su campo y los totales se vuelven a pedir.
- Los textos están en `res/values/strings_cierre.xml`.

## Informes de cierre (6.5.2)

Administrador y cajero. Devuelven lo guardado al cerrar, sin recalcular.

- `GET /api/jornadas/informes`: los 100 más recientes.
- `GET /api/jornadas/{id}/informe`: el de una jornada. 404 `Esa jornada no tiene informe de cierre.`

Campos: `jornadaId`, `fechaApertura`, `fechaCierre`, `cerradaPorNombre`, `efectivo` y `transferencias` (`saldoInicial`, `ingresos`, `egresos`, `saldoFinal`), `baseReservada`, `retiroExcedente`, `fechaGeneracion`.

## Abrir la jornada (6.5.2)

`POST /api/jornadas`, sin cuerpo: administrador y cajero. Responde **201** con `jornadaId`, `fechaApertura`, `abiertaPorNombre`, `saldoInicialEfectivo` y `excedenteArrastrado`.

El saldo inicial es la **base** del cierre anterior. Si en caja quedó más que la base, la diferencia se anota como ingreso `Excedente en caja de la jornada anterior`, así el efectivo no cambia y queda trazado. Las transferencias no se reinician.

Si hay una jornada abierta responde **409** `Debes cerrar la jornada anterior antes de abrir una nueva.` y no crea nada.
