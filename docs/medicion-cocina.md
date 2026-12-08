# Medición de la vista de cocina en dispositivo (SCRUM-93 y SCRUM-116)

**Criterio (5.1.1; RF-18, RF-21, RF-26):** una comanda confirmada por el mesero aparece en la pantalla de cocina en **menos de 3 segundos en el 95 % de los casos** bajo condiciones normales de red, y los productos agregados o eliminados y los cambios de estado se señalan en el mismo plazo, **sin que el cocinero toque la pantalla**.

> La prueba de rendimiento del servidor (`CocinaRendimientoTest`, SCRUM-113) usa WebSocket y HTTP en una sola máquina. Sus resultados están en [`api-menu-cocina.md`](api-menu-cocina.md#visualización-en-cocina-511). Esta guía mide el recorrido en teléfonos o tabletas en la red del local.

> **Estado: medición en teléfono aplazada.** Para verificar adiciones, retiros y cancelaciones, usa el backend y el APK de la misma revisión de 4.2.2.

## Qué se mide

La app mide cada cambio con `MedidorCocina` y escribe una línea por muestra en logcat (etiqueta `Cocina`):

```
evento=COMANDA_ESTADO_CAMBIADO llegada=120 ms actualizacion=85 ms total=205 ms | n=3, p95=205 ms, máximo=205 ms, bajo 3 s: 100.0 %
```

| Campo | Qué es | Reloj |
|---|---|---|
| `llegada` | Del instante en que el servidor publicó el evento a que el teléfono lo recibió (red + WebSocket). | Servidor y teléfono |
| `actualizacion` | Desde la recepción del evento hasta que se aplica la respuesta de `GET /api/comandas/cocina` al estado de la pantalla. | Solo el teléfono |
| `total` | `llegada + actualizacion`, desde la publicación hasta la aplicación de la respuesta REST. | Servidor y teléfono |

- Al final de cada línea va el resumen acumulado: `n` muestras, percentil 95, máximo y el porcentaje de cambios por debajo de 3 s.
- Un evento que llega mientras hay una consulta en curso se registra después de la consulta siguiente. El registro indica que la respuesta se aplicó al estado de la app. Para verificar que el cambio concreto llegó, comprueba también lo que se ve en pantalla.
- Las resincronizaciones (reconexión) no traen fecha del servidor: salen con `llegada=n/d total=n/d` y solo cuentan `actualizacion`.
- Si `llegada` sale **negativa** o muy grande, los relojes no están sincronizados: activa la **hora automática** en el teléfono (y en el PC que corre el backend) y repite.

## Preparación

1. Backend con el perfil `dev` (`backend/README.md`, pasos 1 a 3) y el celular en la misma red Wi-Fi que el PC (puerto 8080 abierto en el firewall de Windows). La app usa la dirección del servidor configurada para el entorno de desarrollo.
2. Teléfono con la hora automática activada. Instala la app (variante debug), con el cable USB y la depuración USB activada.
3. Inicia sesión con una cuenta de **cocinero** (o administrador) y abre **Cocina**. Debe decir «Conectando…» y luego quitarse el aviso (conectado).
4. En el PC, en otra terminal: `adb logcat -s Cocina` (o filtra por la etiqueta `Cocina` en Logcat de Android Studio).

## Diagnóstico de WebSocket y REST

Con el perfil `dev`, el administrador puede enviar eventos de prueba para comprobar la recepción por WebSocket y la relectura por REST:

```bash
curl -X POST "http://localhost:8080/api/dev/tiempo-real/emitir-cocina?cantidad=50&pausaMs=300" \
     -H "Authorization: Bearer <token del administrador>"
```

Emite cambios de estado, agregados y eliminados para comandas sintéticas. Cada evento dispara una relectura de la lista existente. Como el emisor deja las comandas intactas, las líneas de logcat solo sirven para diagnosticar transporte y recarga. Excluye estas muestras del resultado de aceptación.

## Flujo real

Abre Cocina y espera la primera carga. En otro dispositivo, registra una comanda con productos desde Mesas y confírmala con la cuenta del mesero (4.2.1). También puedes confirmar una comanda pendiente por la API:

```bash
curl -X POST "http://<IP del PC>:8080/api/comandas/<id>/confirmar" \
     -H "Authorization: Bearer <token del mesero>"
```

Comprueba que aparece la comanda en la mesa correcta, con la alerta «Nueva comanda», el tono y la marca «Nueva». Si confirmas varias, verifica que conservan el orden de llegada. Logcat registra el tiempo desde la publicación tras el commit hasta la aplicación de la respuesta REST. Para medir desde la acción del mesero hasta el cambio visible, puedes grabar ambas pantallas en el mismo video y usar los tiempos de la grabación.

Para comprobar las actualizaciones de estado, inicia la preparación y marca la misma comanda como lista desde Cocina. Por API, usa la cuenta de cocinero y `PATCH /api/comandas/{id}/preparacion` con los destinos `EN_PREPARACION` y `LISTA`, en ese orden. La tarjeta debe reflejar cada estado sin recargar manualmente. Al confirmar el pago, comprueba que desaparece de Cocina. Consulta los contratos de [comandas](api-comandas.md) y [pagos](api-pagos.md).

## Procedimiento

1. Abre Cocina para iniciar un registro nuevo y mantén el teléfono con la pantalla encendida.
2. Repite el flujo real con varias comandas. Anota cada operación, su resultado visible y el tiempo por pantalla. Contrasta el resultado con logcat y registra las operaciones cuyo cambio no apareció.
3. Repite con **dos o más teléfonos** a la vez (Plan de Calidad, RNF-04) y anota cada uno. Si también ejecutas el emisor como diagnóstico, hazlo en una sesión aparte.
4. **Desconexión:** apaga el Wi-Fi del teléfono con Cocina abierta. Debe aparecer «Sin conexión…» en 5 s o menos (RNF-21) y la lista se conserva. Vuelve a conectar: el aviso desaparece y la lista se actualiza sola (`RESINCRONIZACION` en logcat).
5. **Segundo plano:** manda la app a segundo plano y vuelve. Debe reconectar y releer la lista.
6. **Pantalla encendida (5.1.1):** deja Cocina abierta sin tocarla más del tiempo de apagado de pantalla configurado. La pantalla no debe apagarse y las comandas nuevas deben seguir llegando.
7. **Respaldo sin WebSocket (SCRUM-115):** interrumpe el WebSocket mientras HTTP sigue disponible y confirma una comanda. Debe aparecer en la siguiente relectura, que se solicita cada 5 s mientras continúa la desconexión. Registra el tiempo observado, incluido el tiempo de la petición REST. Este respaldo se verifica visualmente.
8. **Alertas de modificación y cancelación (SCRUM-132 y SCRUM-120).** Agrega y retira un producto de una comanda ya visible. Verifica el aviso, el tono, el tachado de lo retirado y que los demás productos se mantengan. Luego cancela la comanda. Debe desaparecer de Cocina y el cambio debe verse en las pantallas abiertas de Mesas, Listado, Detalle y Cobros sin recargar manualmente.
9. **Legibilidad y ráfagas (5.1.1):** con la tableta en su soporte, verifica a 1,5–2 m que se leen la mesa, el turno, el estado, los productos y las observaciones. Repite varios envíos seguidos en horizontal y comprueba que las comandas siguen visibles, que el aviso más reciente queda arriba y que los avisos se pueden desplazar y se quitan solos.

## Resultados

> **COMPLETAR con lo medido.**

- **Fecha, commits, red y equipos:** … (backend y APK, Wi-Fi o punto de acceso, modelo y Android de cada teléfono, número de dispositivos conectados).
- **Operaciones reales ejecutadas:** … (confirmaciones, cambios de estado y modificaciones disponibles).

| Dispositivo | Operaciones | Cambios ausentes | p95 hasta el cambio visible (ms) | Máximo hasta el cambio visible (ms) | % bajo 3 s |
|---|---|---|---|---|---|
| … | … | … | … | … | … |

Criterio: al menos el 95 % de las operaciones se refleja en menos de 3 s. Cuenta los cambios ausentes como fuera de plazo al calcular el porcentaje. Resultado: …

| Prueba | Qué pasó | Tiempo |
|---|---|---|
| Wi-Fi apagado: aviso «Sin conexión» (RNF-21: ≤ 5 s) | … | … |
| Wi-Fi de vuelta: lista actualizada | … | … |
| App en segundo plano y de regreso | … | … |
| Pantalla encendida sin tocarla (5.1.1) | … | … |
| Respaldo sin WebSocket: comanda visible en la siguiente relectura | … | … |
| Alerta y marca «Agregado» / «Eliminado» | … | … |
| Ráfaga en horizontal: comandas visibles con avisos | … | — |
| Lectura a 1,5–2 m (tableta en soporte) | … | — |

**No se pudo probar:** …

## Pruebas automáticas relacionadas

`cd android && ./gradlew testDebugUnitTest` incluye `MedidorCocinaTest` (cálculo de `llegada`, `actualizacion`, `total`, percentil 95 y porcentaje bajo 3 s con un reloj simulado), `CocinaViewModelTest` (la medición ocurre cuando la lista nueva está en pantalla, también para un cambio que llega durante una consulta; alertas de 5.1.1), `NovedadesCocinaTest` (qué cambios alertan), `CambiosCocinaTest` (incluye el respaldo sin conexión) y `CocinaRepositoryRemotoTest` (marca «Eliminado» e `id`). En el backend, `CocinaTiempoRealTest` mide cada paso con un cliente WebSocket real y `CocinaRendimientoTest` mide el percentil 95 con varios dispositivos y meseros a la vez (resultados en `api-menu-cocina.md`).

---

# Medición del aviso al mesero (HU 5.2.1, SCRUM-151)

**Criterio (5.2.1; RF-25, RF-26, RNF-02):** cuando el cocinero marca una comanda «En preparación» o «Lista», el dispositivo del mesero **ve el cambio y el aviso en menos de 3 segundos, sin recargar**.

> **Entrega del 9 de diciembre de 2026.** Se priorizó la validación funcional de los cambios de estado y del aviso. La medición formal en teléfono queda aplazada. Los tiempos locales del backend son de referencia.

## 1. Servidor (automática)

`AvisoMeseroTiempoRealTest` levanta el backend y conecta un cliente STOMP real con el rol de **mesero** a `/topic/comandas`. El cocinero cambia el estado por `PATCH /api/comandas/{id}/preparacion`. Con 8 comandas (16 muestras) registra la llegada del evento al iniciar la preparación y, al terminarla, verifica también que `GET /api/comandas/listas` incluya la comanda y su mesa. La prueba automática conserva su límite local de 3 s e imprime una línea:

```
Aviso al mesero (ms), n=16: p95=…, máximo=…, muestras=[…]
```

Corre con `./gradlew test --tests "*AvisoMeseroTiempoRealTest*" -i` (el `-i` muestra la línea). Mide el servidor en una sola máquina: no incluye la red del local ni el teléfono.

> **Resultado local del 8 de diciembre de 2026:** 16 muestras, p95 y máximo de 81 ms. Referencia de la integración WebSocket y REST en el equipo de pruebas.

## 2. Teléfono del mesero (con dispositivo)

La etiqueta `AvisoMesero` de Logcat (`adb logcat -s AvisoMesero`) registra las consultas que aplicaron al ViewModel una lista de comandas listas. Sirve para diagnosticar la recepción y la actualización REST. La comprobación visual en teléfono mide el tiempo hasta que efectivamente aparece el aviso de la comanda.

Procedimiento:

1. Backend con perfil `dev`, activar la **hora automática** en el PC y en los teléfonos.
2. Teléfono A con sesión de **mesero** (en cualquier pantalla de la app, incluido el inicio) y teléfono/tableta B con sesión de **cocinero**. Comanda enviada por el mesero (`ENVIADA`).
3. En B, tocar «Iniciar preparación» y después «Marcar como lista» (confirmar). En A, **sin tocar nada**, debe aparecer la franja «Comanda lista · Mesa N».
4. Repetir con al menos 20 comandas y revisar `p95` y `bajo 3 s` en las líneas de logcat. Repetir una vez con A en segundo plano y volver a abrir: el aviso debe estar ahí (se relee al volver).
5. Confirmar a simple vista que la franja sigue hasta tocar «Atendida».

> **Resultado en dispositivo:** pendiente tras la entrega. Para retomarlo, registra los modelos de los teléfonos, las operaciones observadas y los tiempos hasta ver el cambio.

## Pruebas automáticas relacionadas

| Prueba | Qué cubre |
|---|---|
| `AvisoMeseroTiempoRealTest` | El plazo de 3 s del servidor hasta el aviso del mesero (arriba). |
| `AvisosComandaListaViewModelTest` | El aviso persiste hasta «Atendida», se relee con cada cambio, reintenta si falla y mide cada cambio con `MedidorCocina`. |
| `MedidorCocinaTest` | El cálculo de llegada, actualización, total, p95 y porcentaje bajo 3 s. |
| `PreparacionCocinaTest` | Permisos, transiciones, historial y evento de `PATCH /api/comandas/{id}/preparacion`. |
