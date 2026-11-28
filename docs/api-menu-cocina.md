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
      { "id": 31, "productoId": 4, "producto": "Croissant", "cantidad": 1, "observaciones": null, "agregadoDespuesDeEnvio": true, "eliminado": false },
      { "id": 2, "productoId": 6, "producto": "Muffin", "cantidad": 1, "observaciones": null, "agregadoDespuesDeEnvio": false, "eliminado": true }
    ]
  }
]
```

| `estado` | `estadoCocina` (nombre en pantalla) |
|---|---|
| `ENVIADA` | Pendiente |
| `EN_PREPARACION` | En preparación |
| `LISTA` | Lista |

- `items` trae primero los productos vigentes, en el orden en que se agregaron, y al final los **eliminados** después del envío, en el orden en que se quitaron (5.1.1). Las observaciones salen completas (hasta 100 caracteres) para no truncarlas (RF-24).
- `agregadoDespuesDeEnvio = true` es lo que cocina resalta como «Agregado» (RF-21).
- `eliminado = true` (5.1.1) es un producto quitado de una comanda que cocina ya veía: ya no se prepara, no cuenta en el total y cocina lo muestra tachado con la marca «Eliminado». Se guarda en `items_eliminados_comanda` (migración V6). Si la comanda aún estaba `PENDIENTE` no deja constancia: cocina nunca la vio.
- `id` (5.1.1) identifica el producto dentro de su grupo: el de la línea si está vigente, el de la constancia si fue eliminado. La app lo usa con `eliminado` para saber qué es nuevo entre dos consultas.
- Son **dos consultas** a la base sin importar cuántas comandas haya (comandas con productos, y lo eliminado de todas ellas).
- No lleva precios ni totales: cocina no los necesita.

## Publicación por WebSocket (SCRUM-88)

Los eventos de comanda ya los publica `ComandaService` en `/topic/comandas` (8.2.1), **después del commit**, así que cocina nunca ve algo que luego se revierte. Esta es la regla que debe seguir la pantalla de cocina (RF-26):

| Evento | Qué hace cocina |
|---|---|
| `COMANDA_CREADA` | Nada: nace `PENDIENTE` y aún no está confirmada. Puede ignorarse. |
| `COMANDA_ESTADO_CAMBIADO` | Vuelve a pedir `GET /api/comandas/cocina`. Aparece al pasar a `ENVIADA`, cambia de columna con `EN_PREPARACION` y `LISTA`, y desaparece al pasar a `CERRADA`. |
| `COMANDA_MODIFICADA` | Vuelve a pedir la lista; los productos nuevos vienen con `agregadoDespuesDeEnvio = true` y los quitados con `eliminado = true`. El evento trae además `itemsAgregados` o `itemsEliminados` (5.1.1). |

El evento es una foto resumida (`comandaId`, `mesaId`, `estado`…). El detalle completo sale de la lista REST, que se consulta de nuevo al confirmarse la suscripción en cada conexión. El servidor autoriza `/topic/comandas` para los roles con permiso de lectura de comandas.

**Plazo:** la comanda aparece en cocina y los cambios de estado se propagan en menos de 3 segundos (RF-18, RF-21, RF-26). `CocinaTiempoRealTest` lo comprueba con un cliente WebSocket real y commits reales: mide desde que se pide el cambio hasta que el evento llega y la lista REST ya lo muestra (envío, producto agregado, preparación, lista y cierre), e imprime los tiempos. Es una prueba en una sola máquina (mide el servidor, no la red del local).

## App Android: pantalla de cocina (SCRUM-92)

- **Datos:** `CocinaApi` (`GET api/comandas/cocina`) → `CocinaRepositoryRemoto` → `CocinaRepository.consultar()` (mismo `ResultadoCatalogo`). `ENVIADA` se traduce a `PENDIENTE`; las observaciones llegan completas (en blanco = ninguna); una fecha de envío ilegible no tumba la comanda; un estado desconocido deja fuera esa comanda.
- **Pantalla:** `CocinaScreen`/`CocinaViewModel` (`ui/cocina`). Tarjetas grandes de la más antigua a la más reciente (el orden lo da el servidor): mesa, estado en texto («Pendiente», «En preparación», «Lista»), hora de envío, y cada producto como «2 × Latte» con sus observaciones destacadas y la marca **Agregado** (RF-21). Es de solo lectura: cambiar el estado de preparación es otra historia (RF-25). Una rejilla adaptable muestra varias columnas en una tableta y una en el teléfono.
- **Tiempo real (RF-26):** con la sección abierta y la app en primer plano, la conexión STOMP escucha `/topic/comandas`. `COMANDA_ESTADO_CAMBIADO` y `COMANDA_MODIFICADA` vuelven a pedir la lista en silencio. `COMANDA_CREADA` se ignora. Si llega un cambio **mientras** se está consultando, la consulta se repite al terminar.
- **Sincronizar tras suscribirse:** en cada conexión la app vuelve a pedir la lista al recibir el `RECEIPT` que el servidor envía tras registrar la suscripción. Si se agota el plazo de confirmación, la app reintenta la conexión.
- **Si falla una actualización automática:** se conserva la última lista, aparece el aviso «No se pudo actualizar la lista… puede estar atrasada» y se reintenta con esperas de 1, 2, 4, 8, 15 y 30 s (la última se repite). Un evento nuevo reintenta de inmediato. Los reintentos se suspenden al salir de la sección o pasar a segundo plano.
- **Sin conexión (RNF-21):** un aviso sobre la lista dice «Conectando…» o «Sin conexión… reintentando en N s» mientras no haya conexión en vivo. Si una actualización falla, se conserva lo que ya se veía.
- **Quién la ve:** `Opcion.COCINA` (administrador y cocinero). El backend deja leer la lista también a mesero y cajero.

## App Android: pruebas y medición (SCRUM-93)

La app mide cada cambio de cocina con `MedidorCocina` (servidor publica → teléfono recibe → lista nueva en pantalla) y lo escribe en logcat con la etiqueta `Cocina`. El procedimiento, el emisor de pruebas (`POST /api/dev/tiempo-real/emitir-cocina`, solo perfil `dev`) y la tabla de resultados reales están en [`medicion-cocina.md`](medicion-cocina.md). Las pruebas unitarias de Android de esta historia son `MenuRepositoryRemotoTest`, `CocinaRepositoryRemotoTest`, `MenuViewModelTest`, `CocinaViewModelTest`, `CambiosCocinaTest`, `MedidorCocinaTest`, `CocinaScreenTest` y los casos nuevos de `PermisosTest`.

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

### Backend

| Subtarea | Qué se hizo |
|---|---|
| **SCRUM-111** Comandas activas ordenadas por llegada | `GET /api/comandas/cocina` ordena por `fechaEnvio` (hora de llegada a cocina) y desempata por id. Ahora cada producto trae `id` y `eliminado`, y los eliminados después del envío salen al final de `items`. `CocinaService` lo arma con **dos consultas** en total. |
| **SCRUM-112** Propagación en < 3 s | Los eventos salen tras el commit (`PublicadorTiempoReal`). `COMANDA_MODIFICADA` lleva `itemsEliminados` además de `itemsAgregados`. `ComandaService.quitarProducto` (de paquete) quita la línea, recalcula el total, deja la constancia `ItemEliminadoComanda` si la comanda ya estaba en cocina y publica el evento; una comanda enviada no puede quedar vacía y una cerrada no se modifica. |
| **SCRUM-113** Prueba de rendimiento y documentación | `CocinaRendimientoTest` (abajo) y esta sección, `tiempo-real.md` y `medicion-cocina.md`. |

> **Límite con 4.2.2:** `quitarProducto` es el punto de integración para cocina. El **endpoint REST** para que el mesero quite productos y el **reintegro de existencias** de lo ya descontado (necesita un tipo de movimiento de inventario nuevo) son de 4.2.2; por eso el método es de paquete y aún no tiene ruta.

### Prueba de rendimiento (SCRUM-113)

`CocinaRendimientoTest` levanta el servidor y simula un servicio: **5 pantallas de cocina** conectadas por WebSocket real, **4 meseros a la vez** y **30 comandas**, cada una con su recorrido completo y commits reales (envío, producto agregado, producto eliminado, en preparación, lista y cierre). Cada operación da **una muestra por pantalla**, medida como la vive la app: desde que se pide el cambio hasta que el evento llegó a esa pantalla, más la consulta `GET /api/comandas/cocina` por HTTP real que la app hace al recibirlo. También comprueba que esa consulta ya refleja el cambio y que, con todas enviadas, las 30 salen en orden de llegada y con sus productos correctos.

Falla si se pierde un evento, si la lista no refleja un cambio, si menos del 95 % de las muestras queda bajo 3 s o si el p95 llega a 3 s.

```bash
cd backend && ./gradlew test --tests "*CocinaRendimientoTest" -i   # imprime el resumen
```

**Medición del 28 de noviembre de 2026** (computador de desarrollo, una sola máquina; 900 muestras, 0 perdidas):

| Operación | Muestras | p50 | p95 | Máximo |
|---|---|---|---|---|
| Envío (aparece en cocina) | 150 | 109 ms | 560 ms | 561 ms |
| Producto agregado | 150 | 86 ms | 133 ms | 168 ms |
| Producto eliminado | 150 | 58 ms | 167 ms | 220 ms |
| En preparación | 150 | 54 ms | 110 ms | 206 ms |
| Lista | 150 | 58 ms | 116 ms | 128 ms |
| Cierre (desaparece) | 150 | 60 ms | 98 ms | 195 ms |
| **Todas** | **900** | **71 ms** | **149 ms** | **561 ms** |

**Bajo 3 s: 100 %** (criterio: ≥ 95 %). El envío es el paso más lento porque los cuatro meseros confirman a la vez y cada envío bloquea los productos para descontar el inventario. La prueba mide el servidor y la pila de red local, no el Wi-Fi del local; la medición en dispositivo está en [`medicion-cocina.md`](medicion-cocina.md).

### App Android

| Subtarea | Qué se hizo |
|---|---|
| **Pantalla legible a distancia** | `CocinaScreen`: mesa en 34 sp, productos en 26 sp, observaciones en 20 sp y estado en 20 sp. Turno de llegada (`#1`, `#2`…), «Llegó a las 20:15 · hace 7 min» (se actualiza cada 30 s), borde del color del estado y conteo de comandas activas. Tarjetas de al menos 360 dp: una columna en teléfono y varias en tableta. Todo en texto y no solo en color (RNF-17). |
| **SCRUM-115** Suscripción en tiempo real y reconexión sin acción del cocinero | Lo de 3.3.1 (suscripción a `/topic/comandas`, reconexión con retroceso, relectura al confirmarse la suscripción) más: **respaldo sin conexión** (`respaldoSinConexion`): mientras el WebSocket no esté conectado, la lista se relee por REST cada 5 s. Además, la **pantalla no se apaga** con Cocina abierta (`keepScreenOn`), así la app no pasa a segundo plano ni corta la conexión. |
| **SCRUM-132** Alerta y marca «Agregado» / «Eliminado» | `novedadesEntre` compara cada lista con la anterior. Una comanda nueva o un producto agregado o eliminado muestra un aviso arriba («Nueva comanda · Mesa 3», «Mesa 3 · Agregado: 1 × Croissant», «Mesa 3 · Eliminado: 2 × Café»), resalta la tarjeta («Nueva» o «Cambió») y hace sonar un tono corto. Los avisos se quitan solos a los 20 s; tocarlos los oculta antes. Hay como máximo 5 avisos a la vez. La primera carga no alerta. Lo eliminado sale tachado, atenuado y con la marca «Eliminado». |
| **SCRUM-116** Pruebas y medición en dispositivo | Pruebas unitarias nuevas (abajo) y procedimiento ampliado en [`medicion-cocina.md`](medicion-cocina.md). El emisor `emitir-cocina` del perfil `dev` también emite eliminaciones. |

Pruebas Android de 5.1.1: `NovedadesCocinaTest`, casos nuevos en `CocinaViewModelTest` (alertas, vencimiento, máximo y respaldo no medido), `CocinaRepositoryRemotoTest` (`id`, `eliminado` y compatibilidad con un servidor anterior), `CambiosCocinaTest` (respaldo cada 5 s solo sin conexión) y `CocinaScreenTest` (minutos de espera). Backend: casos nuevos en `ComandaCocinaTest` (eliminados), el paso de eliminación en `CocinaTiempoRealTest`, `CocinaRendimientoTest` y `EmisorPruebasControllerTest`.
