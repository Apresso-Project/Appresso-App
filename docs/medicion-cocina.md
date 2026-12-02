# Medición de la vista de cocina en dispositivo (SCRUM-93 y SCRUM-116)

**Criterio (5.1.1; RF-18, RF-21, RF-26):** una comanda confirmada por el mesero aparece en la pantalla de cocina en **menos de 3 segundos en el 95 % de los casos** bajo condiciones normales de red, y los productos agregados o eliminados y los cambios de estado se señalan en el mismo plazo, **sin que el cocinero toque la pantalla**.

> La prueba de rendimiento del servidor (`CocinaRendimientoTest`, SCRUM-113) usa WebSocket y HTTP en una sola máquina. Sus resultados están en [`api-menu-cocina.md`](api-menu-cocina.md#visualización-en-cocina-511). Esta guía mide el recorrido en teléfonos o tabletas en la red del local.

> **Estado: medición en teléfono aplazada.** La verificación funcional puede hacerse con el backend y el APK de la misma revisión. Para el flujo de modificación en dispositivo se necesita 4.2.2.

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

Para comprobar las actualizaciones de estado, usa una cuenta de cocinero para avanzar la misma comanda con `PATCH /api/comandas/{id}/estado` y el cuerpo `{"estado":"EN_PREPARACION"}` o `{"estado":"LISTA"}`, en ese orden. La tarjeta debe reflejar cada estado sin recargar manualmente. Al confirmar el pago, comprueba que desaparece de Cocina. Consulta los contratos de [comandas](api-comandas.md) y [pagos](api-pagos.md).

## Procedimiento

1. Abre Cocina para iniciar un registro nuevo y mantén el teléfono con la pantalla encendida.
2. Repite el flujo real con varias comandas. Anota cada operación, su resultado visible y el tiempo por pantalla. Contrasta el resultado con logcat y registra las operaciones cuyo cambio no apareció.
3. Repite con **dos o más teléfonos** a la vez (Plan de Calidad, RNF-04) y anota cada uno. Si también ejecutas el emisor como diagnóstico, hazlo en una sesión aparte.
4. **Desconexión:** apaga el Wi-Fi del teléfono con Cocina abierta. Debe aparecer «Sin conexión…» en 5 s o menos (RNF-21) y la lista se conserva. Vuelve a conectar: el aviso desaparece y la lista se actualiza sola (`RESINCRONIZACION` en logcat).
5. **Segundo plano:** manda la app a segundo plano y vuelve. Debe reconectar y releer la lista.
6. **Pantalla encendida (5.1.1):** deja Cocina abierta sin tocarla más del tiempo de apagado de pantalla configurado. La pantalla no debe apagarse y las comandas nuevas deben seguir llegando.
7. **Respaldo sin WebSocket (SCRUM-115):** interrumpe el WebSocket mientras HTTP sigue disponible y confirma una comanda. Debe aparecer en la siguiente relectura, que se solicita cada 5 s mientras continúa la desconexión. Registra el tiempo observado, incluido el tiempo de la petición REST. Este respaldo se verifica visualmente.
8. **Alertas de modificación (SCRUM-132):** cuando se integre 4.2.2, agrega y elimina un producto de una comanda ya visible. Verifica el aviso, el tono, la marca correspondiente, el tachado de lo eliminado y que los demás productos se mantienen. En la rama 5.1.1, «Eliminado» se comprueba con datos de prueba en Android. La verificación de punta a punta queda pendiente de 4.2.2.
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
