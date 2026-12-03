# Informe de la fase 5: bloqueo real (2026-12-03)

Versión 3.6.2 (`versionCode` 12; la fase se cerró con la 3.6 y se corrigió después), rama `fase-5/bloqueo` (desde `fase-4/habitos`). El usuario confirmó las decisiones D19–D30 antes de empezar (BUSINESS_RULES §8). Se probó en la AGS3-W09 con TikTok y Galería (`com.huawei.photos`) como restringidas (límites de 30–60 s, esperas de 5–10 min) y Calendario como hábito. La sonda de la fase 0 siguió activa como referencia independiente (D30): las latencias de abajo se miden desde que la sonda ve aparecer la ventana de la app, o desde el instante calculado del límite.

## Qué se hizo

| Pieza | Detalle |
|---|---|
| Motor (`engine/`) | `Instantanea` (nueva, D19): qué apps están bloqueadas, por qué (`LIMITE` o `SIN_USO`), hasta cuándo (en `elapsedRealtime`) y el progreso de sus reglas; inmutable y comparable. `Cadencia` consulta en el instante calculado del límite + 50 ms cuando hay una restringida delante (D20). `Configuracion.validarNoProtegida` (D27). 77 pruebas en verde (7 nuevas en `BloqueoPruebas`) |
| Contador | Publica la instantánea en `Bloqueo` tras cada consulta. Sin acceso a uso bloquea todas las restringidas con notificación fija y no avanza el cursor; al recuperarlo, recupera el uso de forma retroactiva (D7, D26). El aviso pasa a «X bloqueada hasta las HH:mm» con `bloqueo` encendido (D29) |
| `GuardianService` | Servicio de accesibilidad: solo cambios de ventana, sin leer contenido (D22). Al ver una app bloqueada: Inicio + superposición de accesibilidad. En pantalla dividida deshace la división; reintentos a 1 s (Inicio, Atrás, Inicio) y, si la app sigue visible, la superposición se confina a su ventana (D21, D23). Arranca `MonitorService` (D28) y se desactiva solo si `bloqueo` está apagado |
| `ControlBloqueo` | En `MonitorService`: añade y quita Modos de la accesibilidad por `Settings.Secure` (D24), la repara con un `ContentObserver` si alguien la quita (D25) y, sin Guardian conectado, hace de respaldo: escritorio + superposición de app con cadencia de 5 s (D26) |
| `Superposicion` | Pantalla de bloqueo provisional: «X está bloqueada», límite, hora de fin con lo que falta, progreso de las reglas y «Entendido», que solo la cierra si la app ya no está en pantalla |
| `Funciones` / `Rescate` | `bloqueo` solo con `limites`; apagar `limites` apaga `bloqueo` (D24). `RESCATE` también quita la accesibilidad de Modos. `ESTADO` añade la línea `bloqueo=… guardian=… accesibilidad=… uso=… instantanea=…` |
| `ControlLimites` | Rechaza restringir Modos, `systemui`, los escritorios y los teclados activos (D27) |

Los modos actuales no se tocan: `MonitorService` solo crea `ControlBloqueo` y lo sincroniza con los interruptores, dentro de un `try/catch`.

## Resultados en la tablet

| # | Prueba | Resultado |
|---|---|---|
| B0 | Encender `bloqueo` | Modos se añade a la accesibilidad conservando la sonda; Guardian conectado a los 22 ms ✅ |
| B1 | Abrir 5 veces una app ya bloqueada | App fuera de pantalla en 341, 81, 125, ~60 y 72 ms ✅ |
| B2 | Llegar al límite con la app abierta | TikTok: límite en `…345127`, detectado +89 ms, superposición +625 ms, escritorio +792 ms. Galería: superposición +199 ms, escritorio +333 ms ✅ |
| B3a | Volver desde recientes | ~100 ms ✅ |
| B3b | Tocar una notificación de la app | No se pudo generar una por ADB: **pendiente a mano** |
| B3c | Enlace directo (`am start VIEW content://media/...`) | Superposición 13 ms ✅ |
| B3d | Ventana flotante (`--windowingMode 5`) | ~139 ms ✅ |
| B3d | Pantalla dividida (botón de la tarjeta en recientes) | 3.6: **fallo** (ver abajo). 3.6b: la división se deshace en el primer reintento; superposición a 1,4 s y app fuera a 2,4 s. Incumple el objetivo de ≤ 1 s porque los eventos de accesibilidad llegan con 0,6–1,1 s de retraso durante la animación (la sonda los ve igual) ⚠️ |
| B4 | Fin de la espera | Galería `…524172` + 300 000 = `…824172`; superposición quitada 4 ms después ✅ |
| B4 | Desbloqueo por hábitos | 30 s de Calendario desbloquean TikTok y la app vuelve a abrirse ✅ |
| B5a | Sin acceso a uso (`appops deny`) | Todas las restringidas bloqueadas (`motivo=SIN_USO`) con notificación fija; al restablecerlo, recuperación retroactiva ✅ |
| B5b | Quitar la accesibilidad desde fuera | Reparada en milisegundos y Guardian reconectado ✅ |
| B5c | `am force-stop com.gordillo.modos` | El sistema saca a Modos de la accesibilidad. Al volver el servicio se repara la lista, pero el Guardian queda en «Binding services» hasta reiniciar o actualizar. El respaldo cubre: TikTok bloqueada y Galería bloqueada en su límite (superposición 65 ms, escritorio 222 ms) ⚠️ |
| B6 | Reinicio con Galería bloqueada | Guardian a los 29,7 s del arranque, antes que `BOOT_COMPLETED` (61,8 s, D28). Sigue bloqueada con 152,9 s restantes, exactos ✅ |
| B6b | `am crash` | Servicio y Guardian de vuelta en ~1 s ✅ |
| B7 | `RESCATE` | Superposición quitada, accesibilidad de Modos quitada, `bloqueo` y `limites` apagados ✅ |
| B8 | Restringir apps protegidas | Rechazadas Modos, `systemui` y `com.huawei.android.launcher` ✅ |
| B9 | `bloqueo` apagado | No se toca la accesibilidad ✅ |
| D24 | `bloqueo` sin `limites` | Rechazado ✅ |
| R13 | Actualizar a la 3.6b | La accesibilidad se conserva y el Guardian arranca el servicio antes que `MY_PACKAGE_REPLACED` ✅ |

**Incidencia corregida durante las pruebas (3.6 → 3.6b).** En pantalla dividida, Inicio solo minimizaba la app a una franja de 208 px y la superposición a pantalla completa dejaba la tablet inservible hasta el fin de la espera. La 3.6b deshace la división (`GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN`) antes de Inicio, reintenta y, si la app sigue visible, confina la superposición a su ventana. D23 recoge el añadido.

## Limitaciones conocidas

- **Pantalla dividida:** ~2,4 s hasta que la app sale, por el retraso de los eventos del sistema durante la animación. No depende de Modos.
- **Forzar la detención:** a veces (2 de 7 y 1 de 4 en las pruebas) el Guardian se queda en «Binding services» y no vuelve hasta reiniciar o actualizar; mientras tanto bloquea el respaldo (≤ 5 s). La 3.6.1 intentó desatascarlo desactivando y reactivando su propio componente, sin éxito; tampoco sirvieron reparar la lista, apagar y encender la accesibilidad general o la pantalla, ni reiniciar el proceso. En Android 10 solo lo limpian el reinicio o la actualización. **La 3.6.2 lo detecta** (15 s sin Guardian con la accesibilidad activa), lo registra y muestra la notificación fija «Bloqueo inmediato no disponible — Reinicia la tablet», que se quita al conectarse el Guardian. Comprobado: atasco detectado a los 15 s, respaldo bloqueando la Galería a 0,18 s del límite, y tras reiniciar Guardian de vuelta, sin aviso y bloqueando en 199 ms. La shell no puede desactivar componentes de Modos (`pm disable` da `SecurityException`).
- **Reconexiones del sistema:** EMUI desvincula y vuelve a vincular todos los servicios de accesibilidad al desbloquear la pantalla tras un reinicio (1–2,5 s sin Guardian, que cubre el respaldo).
- «Inicio de aplicaciones» de EMUI no se puede comprobar desde la app (D26).

## Regresión R

| ID | Resultado |
|---|---|
| R1–R4, R7–R9 | `pruebas/resultados/v3.6-fase5.txt` igual a `v3.5-fase4.txt`, salvo la batería y la rotación inicial (1 tras el reinicio, que los modos conservan como antes). Rotación devuelta a 0 ✅ |
| R6, R10 | Sin repetir: `Modes` y el hilo `monitor` no han cambiado |
| R12, R13 | Cuatro actualizaciones desde Descargas (3.6, 3.6b, 3.6.1, 3.6.2) y varios reinicios: servicio, contador, datos, permisos y accesibilidad vuelven solos ✅ |
| R14 | Proceso recién reiniciado (`am crash` + 90 s), pantalla encendida, en reposo, 300 s. Serie válida: memoria 6,22 MB con todo apagado, 6,54 MB con `limites` (+5,1 %) y 6,66 MB con `limites` y `bloqueo` (+7,2 % sobre apagado; +0,12 MB por el Guardian vinculado). CPU: 24, 27 y 26 ticks, dentro del ruido de la fase 4 (21–40). Una serie anterior dio 6,31 / 6,94 / 6,75 MB y 23 / 35 / 31 ticks, pero en su medida con `limites` la pantalla pudo apagarse (se puso `stay_on_while_plugged_in` a 0 a mitad), así que se descartó ✅ |
| R5, R11 | Visuales: pendientes del usuario |

## Pendiente y observaciones

- B3b (notificación real de una app bloqueada), E5, E8, R5 y R11: a mano, por el usuario.
- La pantalla de bloqueo es provisional; la fase 6 sustituye su contenido sin cambiar cuándo se muestra.
- Estado al terminar: restringidas y hábitos de prueba retirados; `limites` activo, TikTok observado y `bloqueo` apagado (Modos fuera de la accesibilidad; la sonda sigue en ella). Modo ahorro, rotación automática desactivada, `stay_on_while_plugged_in` en 0 y brillo manual sin forzar.
