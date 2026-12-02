# Sonda de la fase 0

App aparte (`com.gordillo.modos.sonda`) para responder PoC-1 (eventos de uso en EMUI) y PoC-2 (accesibilidad y bloqueo). No toca el código, los datos ni los permisos de Modos.

Registro: `/sdcard/Android/data/com.gordillo.modos.sonda/files/diag/sonda-AAAAMMDD.tsv`
Columnas: `hora_local  wall_ms  elapsed_ms  uptime_ms  boot_count  fuente  mensaje…`

## Instalar (cambia la tablet: solo con aprobación)

```powershell
.\poc\sonda\build-sonda.ps1
adb install poc\sonda\build\Sonda.apk
adb shell appops set com.gordillo.modos.sonda GET_USAGE_STATS allow
adb shell pm grant com.gordillo.modos.sonda android.permission.WRITE_SECURE_SETTINGS
adb shell appops set com.gordillo.modos.sonda SYSTEM_ALERT_WINDOW allow
adb shell "dumpsys deviceidle whitelist +com.gordillo.modos.sonda"
adb shell am start -n com.gordillo.modos.sonda/.SondaActivity
```

Mismas condiciones que Modos, para que EMUI la trate igual. "Inicio de aplicaciones" de EMUI se configura a mano igual que Modos.

## Control desde el PC

```powershell
$c = 'com.gordillo.modos.sonda/.Control'
adb shell am broadcast -n $c -a com.gordillo.modos.sonda.MARCA -e texto "'E1 inicio'"
adb shell am broadcast -n $c -a com.gordillo.modos.sonda.ESTADO
adb shell am broadcast -n $c -a com.gordillo.modos.sonda.A11Y_ON
adb shell am broadcast -n $c -a com.gordillo.modos.sonda.BLOQUEO --ez on true -e modo actividad
adb shell am broadcast -n $c -a com.gordillo.modos.sonda.RESCATE
adb shell am broadcast -n $c -a com.gordillo.modos.sonda.RETENCION
adb shell am broadcast -n $c -a com.gordillo.modos.sonda.DIFERIDO
adb pull /sdcard/Android/data/com.gordillo.modos.sonda/files/diag C:\repos\modos-tablet-respaldo\poc
```

## PoC-1: eventos de uso (sin accesibilidad ni bloqueo)

Cada escenario empieza y termina con un `MARCA` y se cronometra a mano.

| # | Escenario | Qué se busca |
|---|---|---|
| E1 | TikTok 2 min seguidos y salir a Inicio | RESUMED/PAUSED, retraso de los eventos |
| E2 | TikTok 1 min → Inicio 30 s → TikTok 1 min | Acumulación entre sesiones |
| E3 | TikTok abierto → apagar pantalla 1 min → encender y desbloquear → seguir 30 s | ¿PAUSED al apagar? SCREEN_NON_INTERACTIVE, KEYGUARD |
| E4 | Navegar dentro de TikTok (perfil, comentarios, ajustes) | Varias actividades del mismo paquete |
| E5 | TikTok en ventana flotante sobre otra app, y luego pantalla dividida | Dos apps a la vez |
| E6 | TikTok abierto → `adb shell am force-stop com.gordillo.modos.sonda` → 1 min → abrir la sonda | Recuperación retroactiva tras matar la sonda |
| E7 | TikTok abierto → reiniciar la tablet | DEVICE_SHUTDOWN/STARTUP, sesión abierta, BOOT_COMPLETED |
| E8 | Cambiar la hora a mano +1 h y volver a la automática | Timestamps y broadcasts de hora |
| E9 | `RETENCION` | Días de eventos conservados |
| E10 | 24–48 h de uso normal | Huecos, tardíos, duplicados, VIVO cada minuto |

## PoC-2: accesibilidad y bloqueo

| # | Escenario | Qué se busca |
|---|---|---|
| A1 | `A11Y_ON` y comprobar `settings get secure enabled_accessibility_services` | ¿Se activa sin tocar la tablet? ¿Aviso de EMUI? |
| A2 | `BLOQUEO on modo=actividad`; abrir TikTok desde Inicio, recientes, notificación, enlace y ventana flotante | Latencia (`lat_ms`) y fiabilidad |
| A3 | Igual que A2 con `modo=superposicion` | Alternativa si falla la actividad |
| A4 | `DIFERIDO` y salir a Inicio | Abrir actividad desde el servicio en segundo plano |
| A5 | `am force-stop` de la sonda con la accesibilidad activa; leer el ajuste | ¿Se desactiva la accesibilidad? |
| A6 | Tras A5, reiniciar sin abrir la sonda | ¿Llega BOOT_COMPLETED a una app detenida? |
| A7 | 24 h con la accesibilidad activa | ¿EMUI la cierra? (VIVO a11y) |
| A8 | `RESCATE` desde el PC | Apaga el bloqueo |

## Desinstalar y dejar la tablet como estaba

```powershell
adb shell am broadcast -n com.gordillo.modos.sonda/.Control -a com.gordillo.modos.sonda.A11Y_OFF
adb pull /sdcard/Android/data/com.gordillo.modos.sonda/files/diag C:\repos\modos-tablet-respaldo\poc
adb shell "dumpsys deviceidle whitelist -com.gordillo.modos.sonda"
adb uninstall com.gordillo.modos.sonda
adb shell settings get secure enabled_accessibility_services
```

El último comando debe devolver `null` o vacío, igual que en el respaldo (`tablet/settings-secure.txt`).
