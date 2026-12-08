# Reglas de negocio: apps restringidas, hábitos y ciclos

Especificación normativa del motor (`engine/`). Es independiente de la plataforma: la futura app de iOS debe reproducir este comportamiento y los mismos casos de prueba.

## 1. Entidades

| Entidad | Campos |
|---|---|
| App restringida | paquete, límite de uso (ms), espera (ms), fecha de alta |
| App de hábito | paquete |
| Regla | (restringida, hábito, objetivo en ms) — una por pareja |
| Ciclo (por app restringida) | estado `DISPONIBLE`/`BLOQUEADO`, inicio, consumo, instante de bloqueo, configuración congelada (límite, espera, reglas) |
| Progreso | (ciclo, regla) → ms de hábito acumulados durante el bloqueo |

## 2. Máquina de estados por app restringida

```
           consumo >= límite                     espera cumplida  O  todas las reglas cumplidas
DISPONIBLE ─────────────────────▶ BLOQUEADO ──────────────────────────────────────────────▶ DISPONIBLE (ciclo nuevo)
```

1. **DISPONIBLE.** Cada intervalo en primer plano de la app suma a `consumo`. Salir y volver acumula.
2. **Paso a BLOQUEADO.** Cuando `consumo` alcanza el límite. El instante de bloqueo es el **calculado** en que se cruzó el límite (inicio del intervalo + lo que faltaba), no el instante en que se detectó. Así el resultado es el mismo aunque el proceso estuviera muerto.
3. **Uso por encima del límite** (antes de que se haga cumplir el bloqueo) no se arrastra al ciclo siguiente.
4. **Desbloqueo** en cuanto ocurra lo primero:
   - transcurre la espera desde el instante de bloqueo; o
   - todas las reglas de esa app tienen `progreso >= objetivo` (si la app tiene al menos una regla).
5. **Ciclo nuevo:** `consumo = 0`, progreso a 0, se aplica la configuración pendiente (si la hay) y se congela para este ciclo.

Cada app tiene su propio ciclo. Nada de una app modifica el estado de otra.

## 3. Hábitos

- Solo cuentan los intervalos de la app de hábito **dentro de** `[bloqueadoEn, desbloqueo)` de cada app restringida (se recortan con `Intervalo.recortar`).
- Un mismo intervalo de un hábito suma a **todas** las reglas que usan ese hábito y cuyas apps restringidas estén bloqueadas en ese momento.
- Cada regla progresa por separado; no se compensan entre sí (30 min de lectura no cubren 15 de meditación).

## 4. Configuración

- La configuración "deseada" se edita en cualquier momento; cada ciclo trabaja con su **copia congelada**.
- Todos los cambios se aplican al **siguiente ciclo** (decisión D4).
- Durante un bloqueo **no** se puede quitar la app de la lista ni bajar o eliminar objetivos de sus reglas (aunque se aplicarían al siguiente ciclo, se rechazan para no crear la expectativa de evasión).
- Una app no puede estar a la vez en restringidas y en hábitos: la validación lo rechaza.
- Una app añadida a restringidas empieza su ciclo en el momento del alta; el uso anterior no cuenta (D5).

## 5. Medición del tiempo en primer plano (resultados de la fase 0)

- Se cuenta por **paquete**: está en primer plano mientras alguna de sus actividades esté en `ACTIVITY_RESUMED`.
- Huecos `PAUSED(A)` → `RESUMED(B)` del mismo paquete menores de **1 s** no cortan la sesión (en EMUI son de 11–14 ms).
- La sesión se cierra con `ACTIVITY_PAUSED`; `SCREEN_NON_INTERACTIVE` y `DEVICE_SHUTDOWN` cierran todo como respaldo.
- Al reiniciar, EMUI **no** deja `PAUSED` ni `DEVICE_SHUTDOWN`: una sesión abierta se cierra en el **último latido propio** guardado (cada 15 s mientras haya una app observada en primer plano), nunca en `DEVICE_STARTUP`. Error máximo: 15 s.
- Cursor de eventos con `>=` y descarte de duplicados en el borde (claves `ts|tipo|paquete|clase`). Cursor, sesiones abiertas y totales se guardan en **una transacción**.
- Ventana flotante y pantalla dividida: si la app está visible, cuenta (D2). Pendiente de confirmar con la prueba E5.

## 6. Reloj

- Las esperas avanzan también con la tablet apagada (D3).
- Dentro de un mismo arranque, la espera se mide con `elapsedRealtime` (monotónico). Entre arranques se usa el reloj de pared entre el último latido y el arranque, con la hora automática activada.
- Un salto del reloj de pared no puede adelantar una espera más que el tiempo real transcurrido. Pendiente de validar con E8.

## 7. Ejemplos de referencia (deben existir como pruebas del motor)

**Configuración**

| Restringida | Límite | Espera | Reglas |
|---|---:|---:|---|
| TikTok | 25 min | 4 h | Lectura 30 min, Meditación 15 min |
| Instagram | 40 min | 3 h | Lectura 20 min, Ejercicio 25 min |

**Casos mínimos**

1. TikTok 10 + 15 min en dos sesiones → bloqueo exacto al minuto 25 del uso; Instagram sigue DISPONIBLE.
2. TikTok bloqueado, sin hábitos → se desbloquea exactamente a las 4 h del bloqueo, con consumo 0.
3. TikTok bloqueado; Lectura 30 min y Meditación 15 min → desbloqueo al completar la última, antes de las 4 h.
4. TikTok e Instagram bloqueados; 20 min de Lectura → Instagram completa Lectura (20/20) y TikTok va 20/30; cada uno sigue con sus reglas.
5. Lectura hecha **antes** del bloqueo no cuenta.
6. Sesión de TikTok que cruza el límite: solo hasta el límite cuenta como consumo; el resto no pasa al ciclo siguiente.
7. Intento de bajar el objetivo de Lectura durante el bloqueo → rechazado.
8. Proceso muerto 10 min con TikTok abierto → al volver, el consumo y el instante de bloqueo son los mismos que sin interrupción.

## 8. Decisiones

| # | Decisión | Estado |
|---|---|---|
| D1 | Device Owner (suspender apps, impedir forzar detención/desinstalar) | **Pendiente**; se decide tras la fase 7. El bloqueo se diseña tras una interfaz para poder añadirlo |
| D2 | Ventana flotante y pantalla dividida cuentan | **Confirmada** (2026-12-02); confirmar con E5 |
| D3 | La espera avanza con la tablet apagada | **Confirmada** (2026-12-02) |
| D4 | Todos los cambios de configuración, al siguiente ciclo | **Confirmada** (2026-12-02) |
| D5 | Una app nueva no cuenta uso anterior | **Confirmada** (2026-12-02) |
| D6 | Un hábito con varias apps | **Confirmada** (2026-12-02): mejora posterior; hoy una app por hábito |
| D7 | Sin acceso a uso o accesibilidad → fallar cerrado (restringidas bloqueadas) | **Confirmada** (2026-12-02) |
| D8 | Sin desbloqueo de emergencia en la app; solo rescate por ADB | **Confirmada** (2026-12-02) |
| D9 | No proteger los ajustes de Modos con accesibilidad | **Confirmada** (2026-12-02) |
| D10 | Apps de GBox como restringidas | **Confirmada** (2026-12-02): fuera del alcance inicial (se ven como `com.gbox.android`) |
| D11 | Aviso al quedar 2 min | **Confirmada** (2026-12-02) |

| D12 | El desbloqueo por hábitos ocurre en el instante calculado en que se completa la última regla, aunque la app de hábito siga abierta (la sesión abierta puede desbloquear, como puede bloquear) | **Confirmada** (2026-12-02) |
| D13 | Aviso al cumplirse cada regla ("falta …") y al desbloquear, indicando la causa (espera o hábitos) | **Confirmada** (2026-12-02) |
| D14 | El hábito cuenta su tiempo en primer plano con la pantalla encendida, sin medir interacción | **Confirmada** (2026-12-02) |
| D15 | Restringida y hábito a la vez (pantalla dividida) durante un bloqueo: el hábito cuenta | **Confirmada** (2026-12-02) |
| D16 | Reglas cuya suma de objetivos es ≥ la espera: se aceptan, con aviso de que no adelantarán el desbloqueo | **Confirmada** (2026-12-02) |
| D17 | El progreso es retroactivo como el consumo; tras un reinicio la sesión de hábito se cierra en el último latido | **Confirmada** (2026-12-02) |
| D18 | El uso de la restringida tras un desbloqueo por hábitos cuenta en el ciclo nuevo | **Confirmada** (2026-12-02) |
| D19 | El estado «bloqueada» sale solo del contador, que publica una instantánea en memoria que no cambia (`engine.Instantanea`); el bloqueador la lee sin cerrojo ni base. Sin instantánea todavía, la app se revisa en cuanto llega la primera | **Confirmada** (2026-12-03) |
| D20 | Con una restringida delante, el contador consulta justo en el instante calculado de su límite (+ 50 ms) para bloquear en ≤ 1 s | **Confirmada** (2026-12-03) |
| D21 | Al ver una app bloqueada: Inicio y superposición de accesibilidad con la hora de fin y el progreso de las reglas; «Entendido» la cierra solo si la app ya no está en pantalla; sin actividad de bloqueo hasta la fase 6 | **Confirmada** (2026-12-03) |
| D22 | La accesibilidad solo recibe cambios de ventana, no lee contenido, solo pide la lista de ventanas con alguna app bloqueada y nunca toca la base | **Confirmada** (2026-12-03) |
| D23 | Ventana flotante, pantalla dividida y vídeo flotante se bloquean si la app tiene cualquier ventana visible. En pantalla dividida se deshace la división antes de Inicio; si la app sigue visible tras los reintentos, la superposición cubre solo su ventana (añadido tras la prueba B3d, para no dejar la tablet inservible) | **Confirmada** (2026-12-03) |
| D24 | `bloqueo` solo con `limites`; encenderlo añade Modos a la accesibilidad y apagarlo (o `RESCATE`, o apagar `limites`) la quita | **Confirmada** (2026-12-03) |
| D25 | Con `bloqueo` encendido, si alguien desactiva la accesibilidad de Modos se vuelve a activar sola | **Confirmada** (2026-12-03) |
| D26 | Fallar cerrado: sin acceso a uso, todas las restringidas bloqueadas con notificación fija; sin accesibilidad, respaldo desde el servicio en primer plano (escritorio + superposición de app, ≤ 5 s); «Inicio de aplicaciones» no se puede comprobar | **Confirmada** (2026-12-03) |
| D27 | No se pueden restringir Modos, la interfaz del sistema, los escritorios ni los teclados activos; Ajustes sí | **Confirmada** (2026-12-03) |
| D28 | El servicio de accesibilidad arranca el servicio en primer plano; `BootReceiver` queda de respaldo | **Confirmada** (2026-12-03) |
| D29 | Con `bloqueo` encendido el aviso dice «X bloqueada hasta las HH:MM»; con él apagado sigue siendo simulado | **Confirmada** (2026-12-03) |
| D30 | La sonda de la fase 0 sigue activa durante las pruebas, solo registrando, como referencia independiente | **Confirmada** (2026-12-03) |
| D31 | Tarjeta «Límites de uso» en la pantalla principal (debajo de los modos): una línea por app con su consumo o «bloqueada hasta …»; con `limites` apagado, tarjeta compacta para activarlo. Solo lee, en un hilo aparte y mientras la pantalla está visible | **Confirmada** (2026-12-03) |
| D32 | Pantalla «Límites»: restringidas con estado y reglas, catálogo de hábitos, interruptores y permisos; la pantalla técnica queda como «Detalles técnicos» | **Confirmada** (2026-12-03) |
| D33 | Alta y edición desde la app con selector de apps (sin protegidas ni las del otro grupo), límite y espera con valores rápidos o propios y objetivo por hábito; siempre validado por `ControlLimites`, y los cambios a mitad de ciclo se muestran como «próximo ciclo» | **Confirmada** (2026-12-03) |
| D34 | Rangos desde la app: límite 1 min–12 h, espera 1 min–24 h, objetivo 1 min–4 h (los segundos, solo por ADB para pruebas) | **Confirmada** (2026-12-03) |
| D35 | Desde la app se puede encender `limites` y `bloqueo` siempre; apagarlos o quitar una app solo sin ninguna app bloqueada. `RESCATE` por ADB sigue siendo el único desbloqueo de emergencia | **Confirmada** (2026-12-03) |
| D36 | La pantalla de límites muestra el estado de los permisos (uso, superposición, accesibilidad) con botones a los ajustes del sistema, y un recordatorio de «Inicio de aplicaciones» | **Confirmada** (2026-12-03) |
| D37 | Pantalla de bloqueo definitiva: icono, hora de fin y cuenta atrás (se refresca cada segundo solo mientras se ve), progreso por regla con botón «Abrir <hábito>» y «Entendido»; sin acceso a uso, botón para concederlo | **Confirmada** (2026-12-03) |
| D38 | Avisos con textos definitivos; al tocarlos se abre la pantalla de límites y el de bloqueo ofrece «Abrir <hábito>». La notificación fija de los modos no se toca | **Confirmada** (2026-12-03) |
| D39 | Las apps observadas (fase 2) no aparecen en la interfaz; siguen por ADB | **Confirmada** (2026-12-03) |
| D40 | Sin PIN ni protección de los ajustes de Modos (mantiene D9) | **Confirmada** (2026-12-03) |
| D41 | Versión 3.7.1 solo con registros: línea `SALUD` al arrancar el servicio, cada 15 min (sin alarmas ni despertares nuevos) y al encender o apagar la pantalla, con proceso, CPU, PSS (como mucho cada hora), batería, pantalla, interruptores, Guardian, accesibilidad, acceso a uso, rotación y resumen del contador. No cambia el comportamiento | **Confirmada** (2026-12-03) |
| D42 | Las muertes del proceso se deducen del diagnóstico (`onCreate` sin `onDestroy` y hueco de `SALUD`); al final, `logcat -b events` como complemento (Android 10 no tiene `ApplicationExitInfo`) | **Confirmada** (2026-12-03) |
| D43 | Script de PC `pruebas/resumen-diag.ps1` (PowerShell, sin dependencias) que resume el diagnóstico y la sonda; reconstruye las sesiones de la sonda por su cuenta, sin el motor | **Confirmada** (2026-12-03) |
| D44 | Configuración real dada de alta desde la app, con `bloqueo` encendido; TikTok sigue observado y la sonda solo registra (D30) | **Confirmada** (2026-12-03) |
| D45 | Durante las 72 h no se toca la tablet (ni ADB, ni `stay_on_while_plugged_in` = 7, ni marcas), salvo un `adb pull` de solo lectura a las 24 h; el usuario apunta lo raro en un diario | **Confirmada** (2026-12-03) |
| D46 | Coste medido con la CPU y el PSS del propio proceso (`SALUD`) y el consumo por uid de `batterystats`; sin periodo de control con `limites` apagado | **Confirmada** (2026-12-03) |
| D47 | Criterios de aceptación de la fase 7: contador con error ≤ 5 s + 1 % y nunca más que la sonda, sin sesiones perdidas ni duplicadas; bloqueo detectado en ≤ 1 s con la app delante; Guardian ≤ 1 s (p95; dividida ≤ 3 s) y respaldo ≤ 5 s; ninguna fuga > 1 s; desconexiones ≤ 2,5 s tras reiniciar; ningún error sin explicar; PSS sin crecimiento sostenido y Modos < 1 % del consumo | **Confirmada** (2026-12-03) |
| D48 | Un fallo grave (cuenta de más, bloqueo indebido, tablet inservible, proceso que no vuelve) se corrige en una 3.7.x y se repiten las 72 h; los menores se anotan y se corrigen al final | **Confirmada** (2026-12-03) |
| D49 | Entran B3b, «Abrir <hábito>» desde la notificación y la revisión del registro largo de la sonda (E10); quedan fuera E8 y la mejora de «Próximo ciclo»; E5, opcional y a mano | **Confirmada** (2026-12-03) |
| D50 | Cierre de la fase 7: informe, R14 y regresión, la tablet como estaba y propuesta sobre D1 | **Confirmada** (2026-12-03) |

D2–D11 confirmadas por el usuario el 2026-12-02 junto con el plan de la fase 3, D12–D18 con el plan de la fase 4 y D19–D30 con el plan de la fase 5 , D31–D40 con el de la fase 6 y D41–D50 con el de la fase 7 (valores recomendados: `bloqueo` encendido, lectura a las 24 h y sin periodo de control). D2 sigue pendiente de verificar con la prueba E5; la fase 5 comprobó que la ventana flotante y la pantalla dividida se ven como ventanas de la app (B3d).
