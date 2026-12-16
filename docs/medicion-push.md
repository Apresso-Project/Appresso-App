# Medición del aviso push en teléfono (SCRUM-171)

**Criterio (6.3.2; RF-35, RNF-23):** cuando el cajero envía una solicitud de retiro, el teléfono del administrador recibe el aviso con el cajero, el valor y el motivo **en 5 segundos o menos**, en al menos el 95 % de los casos, **aunque la app esté cerrada**. Si el teléfono estaba sin conexión, **recibe el aviso al recuperarla** y la solicitud sigue pendiente en la app.

> Las pruebas automáticas verifican el envío a un proveedor simulado y su destinatario. Esta guía mide el recorrido completo hasta un teléfono real.

> **Estado: pendiente de ejecutar en teléfono.** Completa la tabla de resultados del final con los datos de la prueba.

## Qué se mide

| Dato | De dónde sale | Reloj |
|---|---|---|
| **Registrada** | `fechaSolicitud` de la respuesta del backend, convertida a milisegundos UTC por el script | Backend |
| **Llegó** | Marca UTC de `MedicionPush` cuando la app publica el aviso | Teléfono |
| **Demora** | Llegó − Registrada para la misma solicitud | Backend y teléfono |

El backend además escribe en su consola, para cada solicitud, cuántos milisegundos pasaron entre registrarla y que FCM aceptara el aviso:

```
Solicitud de retiro 41: aviso aceptado por FCM para 1 de 1 teléfono(s) de administrador, 380 ms después de registrarla.
```

Esa es la parte del servidor. El resto de la demora es FCM y la red del teléfono.

**Relojes.** Sincroniza el cliente Android y el equipo que ejecuta el backend. En el teléfono, activa la hora automática. Si el backend corre en Render, usa la marca UTC del servicio. Si una demora sale negativa, revisa la sincronización y repite la medición.

## Preparación

1. **Firebase.** El backend con `FCM_CREDENCIALES` (cuenta de servicio) y la app compilada con `google-services.json` del **mismo** proyecto de Firebase. Ver la sección *Configuración en el backend* de [`api-solicitudes-retiro.md`](api-solicitudes-retiro.md#configuración-en-el-backend) y la de *Notificaciones push* de [`android/README.md`](../android/README.md).
2. **Backend** encendido y alcanzable desde el teléfono (misma red Wi-Fi o el entorno de Render). Con el perfil `dev` existen las cuentas de prueba `admin@appresso.test` y `cajero@appresso.test`.
3. **Teléfono del administrador:** instala la app, inicia sesión con la cuenta de **administrador** y **permite las notificaciones** cuando la app lo pida (Android 13 o superior). Al iniciar sesión, la app registra el teléfono en el backend.
4. **Cierra la app**: abre las apps recientes y desliza Appresso hacia afuera. **No** uses «Forzar detención» en Ajustes: con la app detenida a la fuerza, Android no le entrega notificaciones hasta que se vuelva a abrir (comportamiento de Android, no de la app).
5. Deja la pantalla del teléfono encendida y desbloqueada para ver llegar cada aviso.
6. Para leer la hora exacta de llegada, conecta el teléfono por USB con la depuración activada y, en el PC:

   ```powershell
   adb logcat -v epoch -s MedicionPush:I
   ```

   Haz primero una prueba de un aviso. La línea «Aviso de la solicitud N publicado en X ms UTC» trae el ID y la marca de tiempo para compararlos con el CSV. Comprueba también que el aviso aparezca en la bandeja del teléfono.

## Prueba 1 — App cerrada: el aviso llega en 5 s o menos

En el PC, desde la carpeta `backend`:

```powershell
.\scripts\medir-push.ps1 -CorreoCajero cajero@appresso.test -ClaveCajero "<clave>" `
    -CorreoAdmin admin@appresso.test -ClaveAdmin "<clave>" -Cantidad 100 -PausaSegundos 6 -Rechazar
```

- Envía 100 solicitudes de $1.000, separadas por al menos 6 s, y guarda la hora de registro de cada una. Con `-Rechazar`, al final las rechaza y el saldo de la caja se conserva.
- Para cada aviso comprueba que la notificación muestra **el cajero, el valor y el motivo** («Medición push N»).
- Toca uno de los avisos: debe abrir la app en **Solicitudes de retiro** con esa solicitud pendiente.
- Completa `LlegoMs`, `DemoraMs` y `Cumple` en `medicion-push.csv` y la tabla de resultados. Cuenta como incumplido todo aviso que no se vea o cuya demora supere 5 s.

**Aceptación.** Al menos 95 de 100 avisos llegan en 5 s o menos, con cajero, valor y motivo.

## Prueba 2 — Sin conexión: el aviso llega al reconectarse

1. Con la app del administrador cerrada, activa el **modo avión** en su teléfono.
2. Envía 3 solicitudes: `.\scripts\medir-push.ps1 ... -Cantidad 3 -PausaSegundos 5` (sin `-Rechazar`, para revisarlas después).
3. Espera al menos 1 minuto. No debe llegar nada.
4. Desactiva el modo avión y anota la hora. Los 3 avisos deben llegar poco después de recuperar la conexión. FCM los guarda hasta 24 horas.
5. Abre la app: las 3 solicitudes están en **Pendientes**. Recházalas para dejar la caja como estaba.

**Aceptación:** los 3 avisos llegan al reconectarse, sin abrir la app, y las 3 solicitudes siguen pendientes hasta que el administrador las resuelve.

## Prueba 3 — App abierta

Con la app del administrador abierta en **Solicitudes de retiro**, envía una solicitud. Debe aparecer el aviso y la solicitud en la lista **sin tocar la pantalla**. Usa la misma marca UTC de `MedicionPush` para medirla.

## Prueba 4 — Cierre de sesión sin conexión

Inicia sesión como administrador y confirma que el teléfono recibe avisos. Activa el modo avión, cierra sesión y envía dos solicitudes desde otro equipo. Al reconectar, comprueba que se retiraron los avisos anteriores y que los nuevos no aparecen en ese teléfono sin sesión.

## Resultados

Fecha: ____ · Teléfono y versión de Android: ____ · Red: Wi-Fi / datos móviles · Backend: local / Render · Revisión (commit): ____

| Prueba | Muestras | Dentro de 5 s | Máximo | Cumple |
|---|---|---|---|---|
| 1. App cerrada | /100 | | ms | |
| 2. Reconexión | /3 llegaron al reconectar | — | — | |
| 3. App abierta | /1 | | ms | |
| 4. Sesión cerrada | /2 descartados | — | — | |

Adjunta `medicion-push.csv`, el registro de `adb logcat` y, si los hay, el video o las capturas en `docs/evidencias/`.
