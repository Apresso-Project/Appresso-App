# Medición del aviso push en teléfono (SCRUM-171)

**Criterio (6.3.2; RF-35, RNF-23):** cuando el cajero envía una solicitud de retiro, el teléfono del administrador recibe el aviso con el cajero, el valor y el motivo **en 5 segundos o menos**, en al menos el 95 % de los casos, **aunque la app esté cerrada**. Si el teléfono estaba sin conexión, **recibe el aviso al recuperarla** y la solicitud sigue pendiente en la app.

> Las pruebas automáticas (`AvisoSolicitudRetiroTest`) comprueban que el backend entrega el aviso a FCM en menos de 3 s y a quién se lo entrega. Esta guía mide el recorrido completo hasta el teléfono, que depende de FCM y de la red, y solo se puede hacer en un dispositivo real.

> **Estado: pendiente de ejecutar en teléfono.** Completa la tabla de resultados del final con los datos de la prueba.

## Qué se mide

| Dato | De dónde sale | Reloj |
|---|---|---|
| **Registrada** | La hora en que el backend respondió 201 a la solicitud. La escribe `backend/scripts/medir-push.ps1` | PC |
| **Llegó** | La hora en que Android muestra la notificación en el teléfono del administrador | Teléfono |
| **Demora** | Llegó − Registrada | PC y teléfono |

El backend además escribe en su consola, para cada solicitud, cuántos milisegundos pasaron entre registrarla y que FCM aceptara el aviso:

```
Solicitud de retiro 41: aviso aceptado por FCM para 1 de 1 teléfono(s) de administrador, 380 ms después de registrarla.
```

Esa es la parte del servidor. El resto de la demora es FCM y la red del teléfono.

**Relojes.** Como la demora compara el reloj del PC con el del teléfono, activa la **hora automática** en los dos antes de empezar. Si una demora sale negativa, los relojes no están sincronizados: corrígelos y repite.

## Preparación

1. **Firebase.** El backend con `FCM_CREDENCIALES` (cuenta de servicio) y la app compilada con `google-services.json` del **mismo** proyecto de Firebase. Ver la sección *Configuración en el backend* de [`api-solicitudes-retiro.md`](api-solicitudes-retiro.md#configuración-en-el-backend) y la de *Notificaciones push* de [`android/README.md`](../android/README.md).
2. **Backend** encendido y alcanzable desde el teléfono (misma red Wi-Fi o el entorno de Render). Con el perfil `dev` existen las cuentas de prueba `admin@appresso.test` y `cajero@appresso.test`.
3. **Teléfono del administrador:** instala la app, inicia sesión con la cuenta de **administrador** y **permite las notificaciones** cuando la app lo pida (Android 13 o superior). Al iniciar sesión, la app registra el teléfono en el backend.
4. **Cierra la app**: abre las apps recientes y desliza Appresso hacia afuera. **No** uses «Forzar detención» en Ajustes: con la app detenida a la fuerza, Android no le entrega notificaciones hasta que se vuelva a abrir (comportamiento de Android, no de la app).
5. Deja la pantalla del teléfono encendida y desbloqueada para ver llegar cada aviso.
6. Para leer la hora exacta de llegada, conecta el teléfono por USB con la depuración activada y, en el PC:

   ```powershell
   adb logcat -v epoch | Select-String "com.appresso.app"
   ```

   Haz primero una prueba de un aviso para ver qué línea aparece en tu teléfono cuando llega (según el fabricante suele ser de `NotificationService` o de `FirebaseMessaging`, con `com.appresso.app`) y usa esa misma en todas las muestras. El primer número de la línea es la hora en segundos desde 1970, con milisegundos: multiplícalo por 1000 para compararlo con los milisegundos del script. Si no tienes el cable o no aparece ninguna línea útil, graba un video que muestre al mismo tiempo la consola del script y la pantalla del teléfono, y toma las horas de la grabación.

## Prueba 1 — App cerrada: el aviso llega en 5 s o menos

En el PC, desde la carpeta `backend`:

```powershell
.\scripts\medir-push.ps1 -CorreoCajero cajero@appresso.test -ClaveCajero "<clave>" `
    -CorreoAdmin admin@appresso.test -ClaveAdmin "<clave>" -Cantidad 20 -PausaSegundos 15 -Rechazar
```

- Envía 20 solicitudes de $1.000, una cada 15 s, y escribe la hora de cada una. Con `-Rechazar`, al final las rechaza: el saldo de la caja no cambia.
- Para cada aviso comprueba que la notificación muestra **el cajero, el valor y el motivo** («Medición push N»).
- Toca uno de los avisos: debe abrir la app en **Solicitudes de retiro** con esa solicitud pendiente.
- Completa `LlegoMs`, `DemoraMs` y `Cumple` en `medicion-push.csv` y la tabla de resultados.

**Aceptación:** al menos 19 de 20 avisos (95 %) llegan en 5 s o menos, todos con cajero, valor y motivo.

## Prueba 2 — Sin conexión: el aviso llega al reconectarse

1. Con la app del administrador cerrada, activa el **modo avión** en su teléfono.
2. Envía 3 solicitudes: `.\scripts\medir-push.ps1 ... -Cantidad 3 -PausaSegundos 5` (sin `-Rechazar`, para revisarlas después).
3. Espera al menos 1 minuto. No debe llegar nada.
4. Desactiva el modo avión y anota la hora. Los 3 avisos deben llegar poco después de recuperar la conexión. FCM los guarda hasta 24 horas.
5. Abre la app: las 3 solicitudes están en **Pendientes**. Recházalas para dejar la caja como estaba.

**Aceptación:** los 3 avisos llegan al reconectarse, sin abrir la app, y las 3 solicitudes siguen pendientes hasta que el administrador las resuelve.

## Prueba 3 — App abierta

Con la app del administrador abierta en **Solicitudes de retiro**, envía una solicitud. Debe aparecer la notificación y la solicitud nueva en la lista **sin tocar la pantalla**. Con la app abierta, `adb logcat -s MedicionPush` muestra además la demora medida por la propia app (`… recibido N ms después de enviarlo`).

## Resultados

Fecha: ____ · Teléfono y versión de Android: ____ · Red: Wi-Fi / datos móviles · Backend: local / Render · Revisión (commit): ____

| Prueba | Muestras | Dentro de 5 s | Máximo | Cumple |
|---|---|---|---|---|
| 1. App cerrada | /20 | | ms | |
| 2. Reconexión | /3 llegaron al reconectar | — | — | |
| 3. App abierta | /1 | | ms | |

Adjunta `medicion-push.csv`, el registro de `adb logcat` y, si los hay, el video o las capturas en `docs/evidencias/`.
