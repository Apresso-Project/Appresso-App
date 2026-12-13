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
- Devuelve todas las pendientes y hasta las 100 resueltas más recientes. Si se filtra por un estado resuelto, devuelve hasta 100 de ese estado. El orden es de la solicitud más nueva a la más antigua y se conservan los campos de la respuesta anterior.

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

## Historial de movimientos de caja (SCRUM-165)

`GET /api/caja/movimientos` — administrador y cajero (RF-37). Los demás roles reciben 403.

| Parámetro | Por defecto | Qué hace |
|---|---|---|
| `pagina` | `0` | Número de página, desde 0 |
| `tamano` | `50` | Movimientos por página, de 1 a 200 |
| `tipo` | (todos) | `PAGO`, `INGRESO` o `RETIRO` |
| `jornadaId` | (todas) | Solo los de una jornada. **Solo el administrador**: el cajero siempre ve la jornada actual |

- El **administrador** ve todo el historial.
- El **cajero** ve solo los movimientos de la jornada actual (la abierta; si no hay, la última), para revisar lo registrado en su turno.
- Orden: del más reciente al más antiguo.

Respuesta **200**:

```json
{
  "movimientos": [
    {
      "id": 41,
      "tipo": "RETIRO",
      "medio": "EFECTIVO",
      "valor": 1000.00,
      "concepto": "Compra de hielo",
      "fecha": "2026-12-06T20:05:00Z",
      "jornadaId": 2,
      "registradoPorId": 3,
      "registradoPorNombre": "Carlos Cajero",
      "autorizadoPorId": 1,
      "autorizadoPorNombre": "Laura Administradora",
      "comandaId": null,
      "solicitudRetiroId": 7
    }
  ],
  "pagina": 0,
  "tamano": 50,
  "total": 1,
  "hayMas": false
}
```

Qué significa cada dato de trazabilidad según el tipo:

| Tipo | `registradoPor*` (solicitante) | `autorizadoPor*` | Enlace |
|---|---|---|---|
| `PAGO` | Quien confirmó el pago | `null` | `comandaId` |
| `INGRESO` | El administrador que lo registró | `null` | — |
| `RETIRO` directo | El administrador | El mismo administrador | — |
| `RETIRO` aprobado | El **cajero** que lo solicitó | El **administrador** que lo aprobó | `solicitudRetiroId` |

| Código | Mensaje | Cuándo |
|---|---|---|
| **400** | `Revisa los datos ingresados.` con `campos.pagina` o `campos.tamano` | Página negativa o tamaño fuera de 1 a 200 |
| **400** | `La solicitud no tiene un formato válido.` | `tipo` que no existe o un número mal escrito |

Las solicitudes rechazadas o pendientes no aparecen aquí porque no movieron dinero; se consultan en `GET /api/solicitudes-retiro`.

## Notificación push al administrador (SCRUM-166)

Cuando un cajero registra una solicitud **nueva** (no un reintento), el backend envía una notificación push a los teléfonos de **todas las cuentas de administrador activas** (RF-35). Usa Firebase Cloud Messaging (FCM), API HTTP v1.

- **Cuándo:** después del commit, en otro hilo (`AvisoSolicitudRetiro`). La respuesta al cajero no espera el envío.
- **Qué muestra el teléfono:** título `Solicitud de retiro` y cuerpo `Carlos Cajero pide $20.000. Motivo: Compra de hielo`. La app publica el aviso en el canal `solicitudes_retiro`, también en segundo plano, después de comprobar que la sesión vigente corresponde al administrador destinatario.
- **Datos que lee la app** (`data`): `tipo` = `SOLICITUD_RETIRO`, `solicitudId`, `destinatarioId`, `cajero`, `valor`, `motivo`, `fechaSolicitud`, `titulo` y `cuerpo`.
- **Sin conexión:** el mensaje de solo datos lleva prioridad alta y una vigencia de **24 horas**. FCM puede entregar por separado las solicitudes que se acumularon durante la desconexión.
- **Si no llega** (teléfono apagado más de 24 h, permiso de notificaciones negado, FCM caído): la solicitud sigue `PENDIENTE` y visible en la app hasta que se apruebe o se rechace. La notificación es un aviso, no el registro.
- Los tokens que FCM ya no reconoce (app desinstalada) se borran solos.

### Registrar el teléfono

`PUT /api/dispositivos-push` — cualquier cuenta con sesión (RF-35). La app lo llama al iniciar sesión y cada vez que FCM le entrega un token nuevo.

```json
{ "token": "<token FCM del teléfono>" }
```

Respuesta **204**. Repetirlo no duplica nada. Un token pertenece a **la última cuenta que inició sesión en ese teléfono**: si el cajero inicia sesión en el teléfono que usaba el administrador, ese teléfono deja de recibir los avisos del administrador.

`POST /api/dispositivos-push/baja` con el mismo cuerpo — al cerrar sesión. Solo borra el token si es de la cuenta de la sesión. Respuesta **204** (también si no existía). Si la baja falla, la sesión local termina de inmediato y los avisos recibidos para la cuenta anterior se descartan en el teléfono.

| Código | Mensaje | Cuándo |
|---|---|---|
| **400** | `Revisa los datos ingresados.` con `campos.token` | Token vacío o de más de 255 caracteres |
| **401** | | Sin sesión |

### Configuración en el backend

| Variable | Qué es |
|---|---|
| `FCM_CREDENCIALES` | Cuenta de servicio de Firebase: ruta de su JSON (p. ej. `secretos/firebase-cuenta-servicio.json`) o el JSON completo. **Nunca** al repositorio (`backend/secretos/` está en `.gitignore`) |

Para obtenerla: consola de Firebase → ⚙️ Configuración del proyecto → **Cuentas de servicio** → *Generar nueva clave privada*. Sin la variable no se envía nada; con el perfil `dev`, el contenido del aviso se escribe en la consola del backend (`[dev] Sin FCM_CREDENCIALES. Push no enviado: …`). Si la variable tiene un JSON inválido, el backend no arranca y lo dice.

## En la app Android

- **Formulario del cajero (SCRUM-167).** «Solicitudes de retiro» → *Nueva solicitud de retiro*. Usa el mismo formulario de «Caja» (`MovimientoScreen` con `TipoMovimiento.SOLICITUD_RETIRO`): valor y motivo, cada error debajo de su campo (también los que devuelve el servidor en `campos.motivo`) y una pregunta antes de enviar que recuerda que el saldo no cambia hasta la aprobación. El intento se guarda cifrado antes de enviarlo (`AlmacenMovimientosCaja`): si no hay respuesta clara, *Reintentar* reenvía los mismos datos con el mismo identificador y el servidor no crea otra solicitud. Llamada: `CajaApi.solicitarRetiro` y `CajaRepository.solicitarRetiro`.
- **Pendientes y decisión del administrador (SCRUM-168).** El administrador entra a «Solicitudes de retiro» y ve primero las **pendientes** de todos los cajeros, de la más antigua a la más nueva, cada una con valor, motivo, cajero, fecha y su estado escrito (no solo con color). *Aprobar* y *Rechazar* siempre preguntan antes («¿Aprobar el retiro de $20.000 que pidió Carlos?») y avisan que la decisión no se puede cambiar. Debajo están las **resueltas**, con quién decidió y cuándo. Si el servidor responde 409 (otro administrador ya la resolvió o el efectivo no alcanza), la app muestra su mensaje y vuelve a pedir la lista. Si no hay respuesta clara, avisa que no se sabe si se aplicó y recarga: decidir otra vez es seguro porque una solicitud resuelta responde 409 y no descuenta dos veces. El **cajero** ve en la misma sección el estado de las suyas. La lista se pide al entrar, al volver a la app y al volver del formulario. Código: `SolicitudesRetiroApi`, `SolicitudesRetiroRepository`, `SolicitudesRetiroViewModel` y `ListaSolicitudesRetiro`.
- **Aviso push e historial (SCRUM-169).**
  - *Aviso:* `AvisosFirebaseService` comprueba la cuenta antes de mostrar cada aviso, tanto en primer plano como en segundo plano. Si la lista está abierta, se actualiza. Al salir o cambiar de cuenta se retiran los avisos publicados. Tocar el aviso abre «Solicitudes de retiro» para el administrador. Firebase se configura sin el plugin `google-services` (ver `android/README.md`).
  - *Historial:* «Caja» → *Historial de movimientos* (`HistorialCajaScreen`, `GET /api/caja/movimientos`). Cada movimiento muestra tipo y medio, valor con su signo escrito (+ suma, − resta), concepto, fecha y hora y quién lo registró. En los retiros aprobados dice «Solicitado por» el cajero y «Autorizado por» el administrador. Tocar uno abre el detalle con todos sus datos, incluida la comanda del pago o la solicitud del retiro. Se carga por páginas de 30 con *Ver más*.

## Pruebas (SCRUM-170)

`cd backend && ./gradlew test` (seguridad real, H2 y las mismas migraciones de producción). En la app: `cd android && ./gradlew testDebugUnitTest`.

| Qué se verifica | Dónde |
|---|---|
| **Permisos:** solicitar y consultar, solo administrador y cajero; decidir, solo administrador; el cajero ve solo las suyas; sin sesión, 401. En la ruta **y** en el servicio | `SolicitudesRetiroContratoTest`, `DecisionSolicitudRetiroTest`, `HistorialCajaTest`, `PoliticaPermisosTest` (cada regla con los 5 roles), `DispositivoPushTest`; en la app, `PermisosTest` |
| **Saldos:** la solicitud pendiente no mueve nada; aprobar baja solo el efectivo; rechazar no mueve nada; el saldo es el inicial más lo que muestra el historial | `SolicitudesRetiroContratoTest`, `SolicitudRetiroTest`, `DecisionSolicitudRetiroTest` |
| **Decisiones duplicadas:** una solicitud resuelta responde 409 a cualquier decisión y no descuenta otra vez; 5 decisiones simultáneas sobre la misma solicitud aplican una sola; 5 aprobaciones simultáneas no dejan la caja en negativo; 5 reenvíos simultáneos crean una sola solicitud | `DecisionSolicitudRetiroTest`, `SolicitudesRetiroConcurrenciaTest`; en la app, `SolicitudesRetiroViewModelTest` (doble pulsación y 409) |
| **Contrato:** campos exactos de solicitudes, historial y errores | `SolicitudesRetiroContratoTest`, `HistorialCajaTest`; en la app, `CajaRepositoryRemotoTest` y `SolicitudesRetiroRepositoryRemotoTest` |
| **Aviso push:** llega a los administradores activos con cajero, valor y motivo; no al cajero ni a un administrador desactivado; un reenvío no avisa dos veces; los tokens inválidos se borran; firma y cuerpo de FCM | `AvisoSolicitudRetiroTest`, `EnvioPushFcmTest`, `DispositivoPushTest`; en la app, `AvisoSolicitudRetiroTest` y `RegistroDispositivoTest` |
