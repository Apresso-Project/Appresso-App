# API del menú y de la vista de cocina (HU 3.3.1)

Base: `/api`. Autenticación: `Authorization: Bearer <JWT>`. Permisos definidos en `PoliticaPermisos` (ver `permisos-por-rol.md`).

## Menú (SCRUM-87)

`GET /api/menu`: lo que se puede pedir ahora, agrupado por categoría. Solo lectura (RF-11).

| Quién | Resultado |
|---|---|
| `ADMINISTRADOR`, `MESERO`, `CLIENTE` | 200 |
| `CAJERO`, `COCINERO` | 403 |
| Sin sesión | 401 |

Un producto aparece **solo si** cumple las tres condiciones (RF-11, RF-13):

1. el producto está activo,
2. su categoría está activa,
3. le queda al menos una unidad.

Una categoría sin productos disponibles no aparece. Las categorías van por nombre y, dentro de cada una, los productos por nombre (sin distinguir mayúsculas). Se calcula en cada consulta con los datos vigentes, sin caché: un ingreso de existencias, un cambio de precio o desactivar algo se ve en la siguiente consulta.

```json
[
  {
    "id": 1,
    "nombre": "Bebidas",
    "productos": [
      {
        "id": 9,
        "nombre": "Latte",
        "descripcion": "Con leche",
        "precio": 6500.00,
        "imagenUrl": null,
        "existencias": 12,
        "disponibilidad": "DISPONIBLE"
      }
    ]
  }
]
```

`disponibilidad` (RNF-17, se muestra con texto y no solo con color):

| Valor | Cuándo | Texto sugerido |
|---|---|---|
| `DISPONIBLE` | existencias **mayores** al umbral mínimo | «Disponible: N» |
| `POCAS_UNIDADES` | existencias **iguales o menores** al umbral y mayores a cero | «Pocas unidades: N» |

El umbral mínimo no se envía (es un dato del administrador, `/api/productos`). Un producto con cero existencias no llega; para el cliente es como si no existiera.

> `GET /api/productos` (3.1.1) sigue siendo el listado de **gestión** del administrador (incluye lo desactivado con `?todos=true`). La pantalla de menú debe usar `/api/menu`, que además oculta lo agotado.

## Tiempo real del menú

Para mantener la pantalla al día sin recargar, el cliente escucha `/topic/catalogo` (`PRODUCTO_*`, `EXISTENCIAS_ACTUALIZADAS`, `CATEGORIA_*`; ver `tiempo-real.md`) y, ante cualquiera, vuelve a pedir `GET /api/menu`. El evento es una foto resumida; el menú completo siempre se lee por REST.

## App Android: menú de solo lectura (SCRUM-90 y SCRUM-91)

- **Datos:** `MenuApi` (`GET api/menu`) → `MenuRepositoryRemoto` → `MenuRepository.consultar()`, que devuelve el mismo `ResultadoCatalogo` del catálogo (éxito, 401, 403, sin conexión, error del servidor). El precio se lee exacto (`PrecioSerializer`, sin pasar por `Double`). Una descripción o imagen en blanco llega como `null`; una categoría sin productos no se muestra.
- **Pantalla:** `MenuScreen`/`MenuViewModel` (`ui/menu`). Lista vertical de productos agrupados por categoría, con imagen, descripción, precio en pesos y existencias en texto («Disponible: N» o «Pocas unidades: N», RNF-17), más un filtro por categoría. No tiene botones de edición. Lo agotado o desactivado no llega del backend, así que la app no lo filtra.
- **Quién la ve:** `Opcion.MENU` / `Accion.VER_MENU` para administrador, mesero y cliente (igual que `GET /api/menu`, ver `permisos-por-rol.md`); cajero y cocinero no la tienen.
- **Tiempo real:** con la sección abierta y la app en primer plano, la app se suscribe únicamente a `/topic/catalogo`. Relee el menú **en silencio** al recibir un cambio y al confirmarse la suscripción, incluso al reconectar.
- **Una consulta a la vez:** nunca hay dos consultas en paralelo. Si llega un cambio de stock o de precio mientras se consulta (también durante la carga inicial), la consulta se **repite al terminar**: la respuesta en curso pudo armarse antes del cambio y dejaría visible, por ejemplo, un producto que ya se agotó. Así una respuesta vieja no pisa una nueva.
- **Si falla una actualización automática:** se conserva el último menú, aparece el aviso «No se pudo actualizar el menú…» y se reintenta solo con esperas de 1, 2, 4, 8, 15 y 30 s (la última se repite). Un evento nuevo reintenta de inmediato. Un 401 o un 403 no se reintentan. Los reintentos se suspenden al salir de la sección o pasar a segundo plano.
- **Errores:** 401 cierra la sesión (lo hace el cliente HTTP); 403 y sin conexión los avisa el cliente HTTP con su mensaje y la pantalla además deja el botón «Reintentar» cuando no hay nada que mostrar.

## Comandas activas para cocina (SCRUM-88)

`GET /api/comandas/cocina`: las comandas que la pantalla de cocina debe mostrar (RF-23, RF-24).

| Quién | Resultado |
|---|---|
| `ADMINISTRADOR`, `MESERO`, `CAJERO`, `COCINERO` | 200 (regla `GET /api/comandas/**`, RF-19 y RF-23) |
| `CLIENTE` | 403 |
| Sin sesión | 401 |

Salen las comandas en estado `ENVIADA`, `EN_PREPARACION` o `LISTA`, **de la más antigua a la más reciente por hora de envío** (`fechaEnvio`; si coincide, por id). No salen las `PENDIENTE` (creadas pero no enviadas, RF-23 criterio 2) ni las `CERRADA` (pagadas o canceladas).

```json
[
  {
    "id": 7,
    "mesaId": 3,
    "mesa": "Mesa 3",
    "estado": "ENVIADA",
    "estadoCocina": "Pendiente",
    "fechaEnvio": "2026-11-22T20:15:03.412Z",
    "items": [
      { "id": 30, "productoId": 9, "producto": "Latte", "cantidad": 2, "observaciones": "sin azúcar", "agregadoDespuesDeEnvio": false, "eliminado": false },
      { "id": 31, "productoId": 4, "producto": "Croissant", "cantidad": 1, "observaciones": null, "agregadoDespuesDeEnvio": true, "eliminado": false }
    ]
  }
]
```

| `estado` | `estadoCocina` (nombre en pantalla) |
|---|---|
| `ENVIADA` | Pendiente |
| `EN_PREPARACION` | En preparación |
| `LISTA` | Lista |

- `items` va en el orden en que se agregaron. Las observaciones salen completas (hasta 100 caracteres) para no truncarlas (RF-24).
- `agregadoDespuesDeEnvio = true` es lo que cocina resalta como «Agregado» (RF-21).
- `id` (5.1.1) es el de la línea. La app lo usa para saber qué es nuevo entre dos consultas (alertas).
- `eliminado` marca un producto retirado después del envío. Los eliminados aparecen **al final** de `items` con `eliminado = true` y el `id` estable de su constancia. `COMANDA_MODIFICADA` informa el retiro en `itemsEliminados`. Cocina muestra el producto tachado con la marca «Eliminado» y emite la alerta.
- No lleva precios ni totales: cocina no los necesita.

## Publicación por WebSocket (SCRUM-88)

Los eventos de comanda ya los publica `ComandaService` en `/topic/comandas` (8.2.1), **después del commit**, así que cocina nunca ve algo que luego se revierte. Esta es la regla que debe seguir la pantalla de cocina (RF-26):

| Evento | Qué hace cocina |
|---|---|
| `COMANDA_CREADA` | Nada: nace `PENDIENTE` y aún no está confirmada. Puede ignorarse. |
| `COMANDA_ESTADO_CAMBIADO` | Vuelve a pedir `GET /api/comandas/cocina`. La comanda aparece al pasar a `ENVIADA`, actualiza su estado con `EN_PREPARACION` y `LISTA`, y desaparece al pasar a `CERRADA`. |
| `COMANDA_MODIFICADA` | Vuelve a pedir la lista. Resalta los productos nuevos y muestra los retirados con `eliminado = true`. El evento identifica la modificación mediante `itemsAgregados` o `itemsEliminados`. |
| `COMANDA_CANCELADA` | Vuelve a pedir la lista. La comanda queda `CERRADA` y desaparece de Cocina. |

El evento es una foto resumida (`comandaId`, `mesaId`, `estado`…). El detalle completo sale de la lista REST, que se consulta de nuevo al confirmarse la suscripción en cada conexión. El servidor autoriza `/topic/comandas` para los roles con permiso de lectura de comandas.

**Plazo:** la comanda aparece en cocina y los cambios de estado se propagan en menos de 3 segundos (RF-18, RF-21, RF-26). `CocinaTiempoRealTest` lo comprueba con un cliente WebSocket real y commits reales: mide desde que se pide el cambio hasta que el evento llega y la lista REST ya lo muestra (envío, producto agregado, preparación, lista y cierre), e imprime los tiempos. Es una prueba en una sola máquina (mide el servidor, no la red del local).

## App Android: pantalla de cocina (SCRUM-92)

- **Datos:** `CocinaApi` (`GET api/comandas/cocina`) → `CocinaRepositoryRemoto` → `CocinaRepository.consultar()` (mismo `ResultadoCatalogo`). `ENVIADA` se traduce a `PENDIENTE`; las observaciones llegan completas (en blanco = ninguna); una fecha de envío ilegible no tumba la comanda; un estado desconocido deja fuera esa comanda.
- **Pantalla:** `CocinaScreen`/`CocinaViewModel` (`ui/cocina`). Tarjetas grandes de la más antigua a la más reciente (el orden lo da el servidor): mesa, estado en texto («Pendiente», «En preparación», «Lista»), hora de envío, y cada producto como «2 × Latte» con sus observaciones destacadas y la marca **Agregado** (RF-21). Desde 5.2.1 cocinero y administrador pueden avanzar el estado (ver «Estados de preparación» más abajo); los demás roles la ven de solo lectura. Una rejilla adaptable muestra varias columnas en una tableta y una en el teléfono.
- **Tiempo real (RF-26):** con la sección abierta y la app en primer plano, la conexión STOMP escucha `/topic/comandas`. `COMANDA_ESTADO_CAMBIADO` y `COMANDA_MODIFICADA` vuelven a pedir la lista en silencio. `COMANDA_CREADA` se ignora. Si llega un cambio **mientras** se está consultando, la consulta se repite al terminar.
- **Sincronizar tras suscribirse:** en cada conexión la app vuelve a pedir la lista al recibir el `RECEIPT` que el servidor envía tras registrar la suscripción. Si se agota el plazo de confirmación, la app reintenta la conexión.
- **Si falla una actualización automática:** se conserva la última lista, aparece el aviso «No se pudo actualizar la lista… puede estar atrasada» y se reintenta con esperas de 1, 2, 4, 8, 15 y 30 s (la última se repite). Un evento nuevo reintenta de inmediato. Los reintentos se suspenden al salir de la sección o pasar a segundo plano.
- **Sin conexión (RNF-21):** un aviso sobre la lista dice «Conectando…» o «Sin conexión… reintentando en N s» mientras no haya conexión en vivo. Si una actualización falla, se conserva lo que ya se veía.
- **Quién la ve:** `Opcion.COCINA` (administrador y cocinero). El backend deja leer la lista también a mesero y cajero.

## App Android: pruebas y medición (SCRUM-93)

La app registra con `MedidorCocina` el tiempo desde que el servidor publica un evento hasta que aplica la respuesta REST al estado de la pantalla. El procedimiento para comprobar el cambio visible, el emisor de diagnóstico (`POST /api/dev/tiempo-real/emitir-cocina`, solo perfil `dev`) y la tabla para registrar resultados están en [`medicion-cocina.md`](medicion-cocina.md). Las pruebas unitarias de Android de esta historia son `MenuRepositoryRemotoTest`, `CocinaRepositoryRemotoTest`, `MenuViewModelTest`, `CocinaViewModelTest`, `CambiosCocinaTest`, `MedidorCocinaTest`, `CocinaScreenTest` y los casos nuevos de `PermisosTest`.

## Rendimiento del menú (SCRUM-89)

La consulta del menú es una sola consulta a la base (`ProductoRepository.findDelMenu`, con la categoría cargada junto al producto). Con un catálogo de 1.000 productos, `MenuTest` mide 20 consultas después del calentamiento y comprueba que el **p95 sea de 2 segundos o menos**. La medición local incluye seguridad, consulta y conversión a JSON. La comprobación bajo las condiciones de red del local queda para el piloto.

## Pruebas (SCRUM-89)

`cd backend && ./gradlew test` incluye:

| Clase | Qué comprueba |
|---|---|
| `MenuTest` | Solo salen productos activos, de categoría activa y con stock; agrupación y orden; precio y existencias vigentes (ingreso manual reaparece, venta que agota lo quita, cambio de precio); `DISPONIBLE` y `POCAS_UNIDADES` (igual al umbral cuenta como pocas); el umbral no se envía; roles (admin, mesero y cliente 200; cajero y cocinero 403; sin sesión 401); solo lectura; **rendimiento ≤ 2 s** con 1000 productos. |
| `ComandaCocinaTest` | Pendientes y cerradas no salen; los tres estados con su nombre; orden por hora de envío (no por creación ni por estado); mesa, productos, cantidades y observaciones sin recortar; producto agregado marcado; sin precios; roles (cliente 403, sin sesión 401). |
| `CocinaTiempoRealTest` | De punta a punta con WebSocket real: la comanda aparece en cocina y cada cambio de estado se propaga en **menos de 3 s**. |
| `PoliticaPermisosTest` | La regla nueva de `/api/menu/**`, con los cinco roles. |

Los tiempos son de una sola máquina (miden el servidor, no la red del local). La medición bajo condiciones normales de red se repite con los teléfonos en la prueba piloto (`tiempo-real.md`, mediciones en dispositivo real).

### Mediciones (22 de noviembre de 2026)

Medidas por las pruebas en el computador de desarrollo (una sola máquina, sin red de por medio), con `./gradlew test --tests "*MenuTest" --tests "*CocinaTiempoRealTest" -i`:

| Qué se mide | Tiempo | Plazo |
|---|---|---|
| Menú con 1000 productos (respuesta completa) | 90 ms | ≤ 2000 ms |
| Cocina: comanda enviada visible en la lista | 121 ms | < 3000 ms |
| Cocina: producto agregado a una comanda enviada | 69 ms | < 3000 ms |
| Cocina: paso a «En preparación» | 34 ms | < 3000 ms |
| Cocina: paso a «Lista» | 30 ms | < 3000 ms |
| Cocina: cierre (desaparece de la lista) | 32 ms | < 3000 ms |

Es una medición por prueba, no un percentil: sirve para detectar problemas del servidor, no mide la red del local. La medición con teléfonos reales, bajo condiciones normales de red, se hace en la prueba piloto (`tiempo-real.md`, mediciones en dispositivo real).

## Visualización en cocina (5.1.1)

Entregable 5.1.1: pantalla de solo lectura para cocineros, legible a distancia, con sincronización en tiempo real (< 3 s en el 95 % de los casos) y alerta de productos agregados o eliminados. Amplía lo de 3.3.1; el contrato de arriba ya incluye sus cambios.

> **Integración con 4.2.2.** La migración `V8__items_eliminados_comanda.sql` permite conservar los productos retirados. Cocina obtiene las comandas activas y sus líneas vigentes en una consulta y carga todas sus líneas eliminadas en una segunda consulta.

### Backend

| Subtarea | Qué se hizo |
|---|---|
| **SCRUM-111** Comandas activas ordenadas por llegada | `GET /api/comandas/cocina` ordena por `fechaEnvio` y desempata por id. Cada producto trae `id` y `eliminado`. |
| **SCRUM-112** Propagación en < 3 s | Los eventos salen tras el commit (`PublicadorTiempoReal`). `COMANDA_MODIFICADA` incluye `itemsAgregados` e `itemsEliminados`. El emisor de `dev` sirve para diagnosticar el transporte y la relectura con eventos sintéticos. |
| **SCRUM-113** Prueba de rendimiento y documentación | `CocinaRendimientoTest` (abajo) y esta sección, `tiempo-real.md` y `medicion-cocina.md`. |

### Prueba de rendimiento (SCRUM-113)

`CocinaRendimientoTest` levanta el servidor y simula un servicio con **5 pantallas de cocina** conectadas por WebSocket real, **4 hilos de operación** y **30 comandas**. Cada comanda pasa por seis operaciones con commits reales: envío, agregado, preparación, lista, retiro y cancelación. Al recibir un evento, cada pantalla consulta por separado `GET /api/comandas/cocina`. Cada muestra incluye el tiempo desde el inicio de la operación hasta la validación de la respuesta de esa pantalla. La prueba también verifica el orden de llegada y el contenido de las 30 comandas.

Falla si una pantalla no recibe el evento o su respuesta HTTP, si la respuesta no refleja el cambio, si menos del 95 % de las muestras queda bajo 3 s o si el p95 llega a 3 s.

```bash
cd backend && ./gradlew test --tests "*CocinaRendimientoTest" -i   # imprime el resumen
```

**Medición de 5.1.1 del 2 de diciembre de 2026** (antes de integrar los retiros y la cancelación, Java 21 y H2 de pruebas):

| Operación | Muestras | p50 | p95 | Máximo |
|---|---|---|---|---|
| Envío (aparece en cocina) | 150 | 110 ms | 527 ms | 528 ms |
| Producto agregado | 150 | 67 ms | 209 ms | 373 ms |
| En preparación | 150 | 54 ms | 128 ms | 415 ms |
| Lista | 150 | 62 ms | 115 ms | 295 ms |
| Cierre (desaparece) | 150 | 51 ms | 171 ms | 361 ms |
| **Todas** | **750** | **64 ms** | **235 ms** | **528 ms** |

**100 % bajo 3 s y 0 muestras perdidas.** En esta ejecución el envío registró el mayor p95. La medición en dispositivos y en la red del local sigue pendiente. [Guía de medición](medicion-cocina.md)

**Medición con 4.2.2 del 2 de diciembre de 2026.** Con los retiros y cancelaciones activos, la prueba registró **900 muestras**, con **p95 de 333 ms**, máximo de **1075 ms**, **100 % bajo 3 s** y **0 pérdidas**. Las cinco pantallas hicieron sus consultas por separado, por HTTP local.

### App Android

| Subtarea | Qué se hizo |
|---|---|
| **Pantalla legible a distancia** | `CocinaScreen`: mesa en 34 sp, productos en 26 sp, observaciones en 20 sp y estado en 20 sp. Turno de llegada (`#1`, `#2`…), «Llegó a las 20:15 · hace 7 min» (se actualiza cada 30 s), borde del color del estado y conteo de comandas activas. Tarjetas de al menos 360 dp: una columna en teléfono y varias en tableta. Todo en texto y no solo en color (RNF-17). |
| **SCRUM-115** Suscripción en tiempo real y reconexión sin acción del cocinero | Lo de 3.3.1 (suscripción a `/topic/comandas`, reconexión con retroceso, relectura al confirmarse la suscripción) más: **respaldo sin conexión** (`respaldoSinConexion`): mientras el WebSocket no esté conectado, la lista se relee por REST cada 5 s. Además, la **pantalla no se apaga** con Cocina abierta (`keepScreenOn`), así la app no pasa a segundo plano ni corta la conexión. |
| **SCRUM-132** Alerta y marca «Agregado» / «Eliminado» | `novedadesEntre` compara cada lista con la anterior. Una comanda nueva o un producto agregado o eliminado muestra un aviso arriba («Nueva comanda · Mesa 3», «Mesa 3 · Agregado: 1 × Croissant», «Mesa 3 · Eliminado: 2 × Café»), resalta la tarjeta («Nueva» o «Cambió») y hace sonar un tono corto. Se conservan hasta cinco avisos en un panel desplazable que deja espacio para las comandas. Los avisos se quitan solos a los 20 s o al tocarlos. La primera carga no alerta. Lo eliminado sale tachado, atenuado y con la marca «Eliminado». |
| **SCRUM-116** Pruebas y medición en dispositivo | Las pruebas unitarias cubren la marca y la alerta «Eliminado». La guía de [medición](medicion-cocina.md) usa operaciones reales y distingue el diagnóstico con el emisor. El piloto en dispositivo sigue pendiente. |

Pruebas Android de 5.1.1: `NovedadesCocinaTest`, `CocinaViewModelTest` (alertas, vencimiento, máximo y respaldo), `CocinaRepositoryRemotoTest` (`id`, `eliminado` y compatibilidad con un servidor anterior), `CambiosCocinaTest` (relectura cada 5 s sin conexión), `CocinaScreenTest` (minutos de espera) y `CocinaAvisosInstrumentedTest` (visibilidad de la comanda en una pantalla baja con cinco avisos). Backend: `ComandaCocinaTest` (`id` y `eliminado`), `CocinaRendimientoTest` y `EmisorPruebasControllerTest`.

## Estados de preparación en la pantalla de cocina (5.2.1, SCRUM-149)

- **Quién:** `Accion.CAMBIAR_ESTADO_PREPARACION` = administrador y cocinero (RF-25). `CocinaSeccion` pasa `puedeCambiarEstado` al `CocinaViewModel`; con `false` la tarjeta **no dibuja ningún botón** y `avanzar` no hace nada. El backend rechaza con 403 a cualquier otro rol aunque se saltara la app.
- **Botones por tarjeta:** pendiente → «Iniciar preparación»; en preparación → «Marcar como lista»; lista → ninguno. Es el único cambio posible desde esta pantalla (el servidor responde 400 a cualquier otro).
- **Confirmación:** «Marcar como lista» pide confirmar porque avisa al mesero y no se deshace. Iniciar la preparación es inmediato.
- **Un solo envío:** mientras un cambio está en camino su botón queda desactivado («Enviando…»). Cada botón envía el destino que muestra. Si otro cocinero avanzó la comanda entre el dibujo de la tarjeta y el toque, el intento se descarta con un aviso y la app conserva el estado recibido.
- **Fuente de verdad:** tras el cambio la lista **se vuelve a pedir al servidor**; la app no cambia el estado por su cuenta. El mismo `COMANDA_ESTADO_CAMBIADO` llega a los demás dispositivos (RF-26).
- **Errores** (aviso que se oculta al tocarlo): sin conexión (la lista se conserva); 400/409 «ya había cambiado de estado» y 404 «ya no existe» (además se relee la lista); 403 con el mensaje del servidor; 500 genérico.
- **Pruebas:** `CocinaViewModelTest` (permiso, pasos, doble toque, errores), `CocinaRepositoryRemotoTest` (PATCH `/api/comandas/{id}/preparacion` y traducción de 400/403/404/500).

## Aviso «comanda lista» para el mesero (5.2.1, SCRUM-150)

Cuando cocina marca una comanda «Lista», el dispositivo del mesero muestra la franja verde **«Comanda lista · Mesa N»** encima de cualquier pantalla de la app y **no se quita sola**: se queda hasta que el mesero toca **«Atendida»**.

- **Cómo persiste:** `GET /api/comandas/listas` devuelve las comandas en `LISTA` de cualquier jornada. El aviso sigue disponible al cambiar de pantalla, perder la conexión, reabrir la app o pasar de medianoche. `AlmacenAtendidas` guarda los identificadores de los avisos atendidos en el dispositivo mientras la comanda siga en `LISTA`.
- **Cuándo desaparece:** al tocar «Atendida», o cuando la comanda deja de estar lista (se cobra, RF-28, o se cancela).
- **Cómo llega (RF-26):** una conexión propia al tópico `/topic/comandas` (`ContenedorApp.tiempoRealDeAvisos`) escucha `COMANDA_ESTADO_CAMBIADO` y `COMANDA_CANCELADA` y vuelve a pedir la lista; también lo hace al reconectar, y cada 5 s mientras no haya conexión en vivo (igual que cocina). Si una consulta falla se conservan los avisos, se muestra «pueden estar atrasados» y se reintenta sola.
- **Quién lo ve:** el mesero y el administrador (`Accion.RECIBIR_AVISO_COMANDA_LISTA`, incluida en «Mesas y comandas»; el administrador hace lo de todos los roles). Cocinero, cajero y cliente no lo ven.
- **Decisión de diseño:** los eventos y el listado no traen el mesero de la comanda, así que el aviso les llega a **todos los meseros conectados**: cualquiera puede llevar el pedido. «Atendida» es **por dispositivo**: atender en un teléfono no quita el aviso en el de otro mesero. Si el equipo quiere avisar solo al mesero que abrió la comanda, hace falta que el backend publique y devuelva el `meseroId` (no incluido en 5.2.1).
- **Pruebas:** `PreparacionCocinaTest` cubre jornadas anteriores, cancelación y permisos. `AvisosComandaListaViewModelTest` cubre persistencia y reconexión, y `ComandasRepositoryRemotoTest` verifica la consulta de Android.
