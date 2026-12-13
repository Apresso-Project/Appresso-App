# Permisos por rol — Appresso

Política de control de acceso del backend (entregable 2.3.1, SCRUM-47). Dice qué rol puede usar cada endpoint. Sale de los requerimientos funcionales (columna **RF**).

> **Fuente de verdad:** `backend/src/main/java/com/appresso/backend/seguridad/PoliticaPermisos.java`. Este documento es su versión legible: si cambias una regla allá, actualízala aquí en el mismo Pull Request. `PoliticaPermisosTest` prueba cada fila con los cinco roles (SCRUM-45).
>
> **En la app Android** la misma política está en `android/app/src/main/java/com/appresso/app/permisos/Permisos.kt` (SCRUM-48): decide qué opciones ve cada rol en su inicio y qué botones mostrar. Si cambias una regla aquí, cámbiala también allá. La acción `VER_MENU` / opción `MENU` (administrador, mesero y cliente) corresponde a `GET /api/menu`.

## Cómo funciona

- Cada solicitud protegida lleva `Authorization: Bearer <token>` (el token del login, ver [`api-auth.md`](api-auth.md)).
- El rol se lee de la **base de datos** en cada solicitud, no del token: si el administrador desactiva una cuenta o le cambia el rol, aplica de inmediato.
- **Sin token, o con token vencido, alterado o de una cuenta desactivada → `401`** `{"mensaje": "Tu sesión no es válida o expiró. Inicia sesión de nuevo."}`. La app debe volver al login.
- **Con token válido pero sin el rol necesario → `403`** `{"mensaje": "No tienes permiso para realizar esta acción."}`. La app muestra el mensaje y se queda donde está.
- **Públicos (sin token):** `POST /api/auth/login`, `POST /api/auth/registro` (el cliente crea su cuenta), `POST /api/auth/recuperar` y `POST /api/auth/restablecer` (recuperación de la contraseña del cliente), `GET /api/health`, `GET /actuator/health`. Contratos en [`api-auth.md`](api-auth.md) y [`api-clientes.md`](api-clientes.md).
- **WebSocket de tiempo real (`/ws/**`):** el marco `CONNECT` de STOMP exige `Authorization: Bearer <token>`. El servidor también autoriza cada `SUBSCRIBE`: catálogo para administrador, mesero y cliente, y comandas para administrador, mesero, cajero y cocinero. Una suscripción denegada devuelve `ERROR` (`AutenticacionStomp`).
- **Emisor de pruebas (`/api/dev/**`, solo perfil `dev`):** solo el administrador (`@PreAuthorize`).
- Las reglas se evalúan **en orden** y gana la primera que coincide.
- Cada módulo termina con una regla **"cualquier otra operación → nadie"**: un endpoint nuevo que no esté en la política responde `403` en vez de quedar abierto.
- Un endpoint fuera de todos los módulos de la tabla solo exige sesión iniciada (cualquier rol).

`*` = un tramo de la ruta (por ejemplo, un id); `**` = cualquier cosa debajo, incluida la ruta base.

## Matriz

✅ = permitido · vacío = `403`

### Usuarios

| Método | Ruta | Admin | Cajero | Mesero | Cocinero | Cliente | RF |
|---|---|:-:|:-:|:-:|:-:|:-:|---|
| Cualquiera | `/api/usuarios/**` | ✅ | | | | | RF-02 |

### Notificaciones push

| Método | Ruta | Admin | Cajero | Mesero | Cocinero | Cliente | RF |
|---|---|:-:|:-:|:-:|:-:|:-:|---|
| Cualquiera | `/api/dispositivos-push/**` ([registrar y dar de baja el teléfono propio](api-solicitudes-retiro.md#notificación-push-al-administrador-scrum-166)) | ✅ | ✅ | ✅ | ✅ | ✅ | RF-35 |

### Inventario

| Método | Ruta | Admin | Cajero | Mesero | Cocinero | Cliente | RF |
|---|---|:-:|:-:|:-:|:-:|:-:|---|
| GET | `/api/categorias/**` | ✅ | | ✅ | | | RF-06, RF-11 |
| Otros | `/api/categorias/**` | ✅ | | | | | RF-06 |
| GET | `/api/productos/**` | ✅ | | ✅ | | | RF-06, RF-11, RF-13 |
| Otros | `/api/productos/**` (incluye umbral mínimo) | ✅ | | | | | RF-06, RF-09 |
| Cualquiera | `/api/inventario/**` ([ajustes, movimientos y alertas](api-inventario.md)) | ✅ | | | | | RF-07, RF-10, RF-14 |

### Menú

| Método | Ruta | Admin | Cajero | Mesero | Cocinero | Cliente | RF |
|---|---|:-:|:-:|:-:|:-:|:-:|---|
| GET | `/api/menu/**` | ✅ | | ✅ | | ✅ | RF-11, RF-13 |
| Otros | `/api/menu/**` | | | | | | — |

### Comandas y cocina

| Método | Ruta | Admin | Cajero | Mesero | Cocinero | Cliente | RF |
|---|---|:-:|:-:|:-:|:-:|:-:|---|
| GET | `/api/mesas/**` | ✅ | | ✅ | | | RF-15, RF-64 |
| POST | `/api/mesas` (crear mesa) | ✅ | | | | | RF-64 |
| Otros | `/api/mesas/**` | | | | | | — |
| PATCH | `/api/comandas/*/preparacion` (cocina: iniciar y terminar, [5.2.1](api-comandas.md#cocina-iniciar-y-terminar-la-preparación-rf-25)) | ✅ | | | ✅ | | RF-25 |
| PATCH | `/api/comandas/*/estado` ([qué estado pone cada rol](api-comandas.md#ciclo-de-vida)) | ✅ | ✅ | ✅ | ✅ | | RF-25, RF-COMANDA-ESTADO |
| POST | `/api/comandas` | ✅ | | ✅ | | | RF-15 |
| POST | `/api/comandas/*/productos` (agregar productos) | ✅ | | ✅ | | | RF-16, RF-20 |
| DELETE | `/api/comandas/*/lineas/*` (quitar un producto) | ✅ | | ✅ | | | RF-20, 4.2.2 |
| POST | `/api/comandas/*/cancelar` | ✅ | | ✅ | | | RF-63 |
| POST | `/api/comandas/*/confirmar` | ✅ | | ✅ | | | RF-18 |
| PUT | `/api/comandas/*/cliente` | ✅ | | ✅ | | | RF-22 |
| POST | `/api/comandas/*/recompensa` | ✅ | | ✅ | | | RF-58 |
| GET | `/api/comandas` (listado del día) | ✅ | | ✅ | | | RF-19 |
| GET | `/api/comandas/listas` (aviso de comandas listas) | ✅ | | ✅ | | | RF-26, 5.2.1 |
| GET | `/api/comandas/**` | ✅ | ✅ | ✅ | ✅ | | RF-19, RF-23 |
| Otros | `/api/comandas/**` | | | | | | — |

### Caja y pagos

| Método | Ruta | Admin | Cajero | Mesero | Cocinero | Cliente | RF |
|---|---|:-:|:-:|:-:|:-:|:-:|---|
| POST | `/api/pagos/efectivo` | ✅ | ✅ | | | | RF-29 |
| POST | `/api/pagos/transferencia` | ✅ | ✅ | ✅ | | | RF-30, RF-41, RF-43 |
| GET | `/api/pagos/**` | ✅ | ✅ | | | | RF-38, RF-39 |
| Otros | `/api/pagos/**` | | | | | | — |
| GET | `/api/caja/qr` | ✅ | ✅ | ✅ | | | RF-40 |
| PUT | `/api/caja/qr` (configurar el QR) | ✅ | | | | | RF-40, 6.2.1 |
| GET | `/api/caja/saldos` | ✅ | | | | | RF-39 |
| GET | `/api/caja/movimientos` ([historial con trazabilidad](api-solicitudes-retiro.md#historial-de-movimientos-de-caja-scrum-165); el cajero, solo la jornada actual) | ✅ | ✅ | | | | RF-37, RF-38, RF-39 |
| POST | `/api/caja/ingresos` | ✅ | | | | | RF-32 |
| POST | `/api/caja/retiros` | ✅ | | | | | RF-33 |
| Otros | `/api/caja/**` | | | | | | — |
| PATCH | `/api/solicitudes-retiro/*/decision` ([aprobar o rechazar](api-solicitudes-retiro.md)) | ✅ | | | | | RF-36 |
| POST | `/api/solicitudes-retiro` | ✅ | ✅ | | | | RF-34 |
| GET | `/api/solicitudes-retiro/**` (el cajero, solo las suyas) | ✅ | ✅ | | | | RF-36 |
| Otros | `/api/solicitudes-retiro/**` | | | | | | — |
| POST | `/api/jornadas/cierre` | ✅ | ✅ | | | | RF-44 |
| PATCH | `/api/jornadas/*/base` | ✅ | | | | | RF-47 |
| POST | `/api/jornadas` (abrir jornada) | ✅ | ✅ | | | | RF-49 |
| GET | `/api/jornadas/**` (informes de cierre) | ✅ | ✅ | | | | RF-45, RF-48 |
| Otros | `/api/jornadas/**` | | | | | | — |

### Fidelización

| Método | Ruta | Admin | Cajero | Mesero | Cocinero | Cliente | RF |
|---|---|:-:|:-:|:-:|:-:|:-:|---|
| GET | `/api/clientes/yo` (mis puntos) | | | | | ✅ | RF-55 |
| POST | `/api/clientes/yo/eliminacion` (el cliente pide eliminar sus datos) | | | | | ✅ | Ley 1581 |
| GET | `/api/clientes/*/consentimiento` (historial de consentimiento) | ✅ | | | | | Ley 1581 |
| GET | `/api/clientes/**` (buscar por documento) | ✅ | | ✅ | | | RF-51, RF-57 |
| Otros | `/api/clientes/**` (el personal no registra, edita ni elimina clientes) | | | | | | — |
| GET | `/api/recompensas/**` | ✅ | | ✅ | | ✅ | RF-56, RF-57, RF-58 |
| Otros | `/api/recompensas/**` | ✅ | | | | | RF-54, RF-60 |
| GET | `/api/promociones/**` | ✅ | | | | ✅ | RF-62 |
| Otros | `/api/promociones/**` | ✅ | | | | | RF-60 |

## Decisiones pendientes del equipo

La matriz sigue los requerimientos, con la decisión del punto 1 (el administrador entra a todo). Estos puntos no están claros en los RF y hay que confirmarlos:

1. ~~¿El administrador puede hacer las tareas operativas de otros roles?~~ **Resuelta:** sí. El administrador puede hacer lo que hace cualquier otro rol (crear comandas, cobrar en efectivo, cambiar el estado de preparación…). Única excepción: `/api/clientes/yo` (los puntos de un cliente y la eliminación de sus datos), porque su cuenta no tiene registro de cliente. Ojo: el RF-29 ("exclusivamente a los cajeros") y el RF-25 quedan **desactualizados** frente a esta decisión; conviene corregirlos en el documento de requerimientos.
2. ~~Registro de clientes (RF-50)~~ **Resuelta:** el cliente crea su cuenta desde la app con `POST /api/auth/registro`, que es público. El personal (incluido el administrador) no registra, edita ni elimina clientes; el mesero y el administrador solo los buscan por documento. Las cuentas de cliente tampoco se gestionan en `/api/usuarios`.
3. **¿Quién abre la jornada (RF-49)?** Hoy: administrador y cajero.
4. **¿El cajero y el cocinero necesitan ver el catálogo de productos?** Hoy solo administrador y mesero.
5. **Endpoints no declarados:** fuera de los módulos de la tabla, hoy basta con iniciar sesión. Se podría cambiar a "denegar todo lo no declarado" para que nada quede abierto por olvido.
6. **Rutas:** son una propuesta. Quien implemente cada módulo debe usarlas o actualizar la regla y esta tabla.
