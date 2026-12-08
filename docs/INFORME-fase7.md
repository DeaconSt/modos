# Informe de la fase 7: resistencia en EMUI, 72 h de uso real (2026-12-08)

Versión 3.7.1 (`versionCode` 14), rama `fase-7/resistencia` (desde `fase-6/interfaz`). El usuario confirmó las decisiones D41–D50 antes de empezar (BUSINESS_RULES §9). La tablet es la AGS3K-W09 (MatePad T10s) con Android 10 / EMUI 10.1.

- **T0:** 2026-12-03 a las 16:07:40. Se hizo `batterystats --reset`, `ESTADO` y `MARCA "F7 inicio"` en la sonda.
- **T72:** 2026-12-06 a las 16:07:40.
- **Lectura final:** 2026-12-08 a las 13:14. La lectura de las 24 h no se hizo. La tablet siguió en uso normal hasta el 08/12, así que también se resume ese tramo.

## Qué se hizo

| Pieza | Detalle |
|---|---|
| `Salud` (nuevo) | Línea `SALUD` del diagnóstico. Se escribe al crear el servicio, cada 15 min (en el hilo `trabajo`, sin alarmas nuevas) y al encender o apagar la pantalla. Recoge: pid, vida del proceso, CPU del proceso y PSS (este, cada hora). También batería, carga y pantalla; funciones, Guardian, accesibilidad, acceso a uso y `accelerometer_rotation`. Y del contador: pasos, fallos, paso más lento, antigüedad del último paso, del cursor y del latido, y apps bloqueadas. Todo va en `try/catch` y no toca `modos` (D41) |
| `ContadorLimites` | `tomarSalud()` y la medida de cada paso (duración y fallo) en el `finally` del tick, sin cambiar lo que hace el tick |
| `MonitorService` | Programa `SALUD` y el receptor de pantalla, que se da de baja en `onDestroy`. Ningún otro cambio |
| `pruebas/resumen-diag.ps1` (nuevo) | Resume el diagnóstico y la sonda de un periodo (D43). La reconstrucción de las sesiones a partir de la sonda es propia del script, independiente del motor. Tarda unos 18 s con 5 días de registros |

**Configuración real (D44).** Se dio de alta desde la app:
- TikTok: límite de 40 min y espera de 4 h.
- Reglas: Braincup 30 min, Breathly 10 min, Shelf 10 min y Simple Voice Tool 10 min.
- `bloqueo` encendido.

El usuario decidió dejarlo así, aunque había pedido 1 h de límite.

**Resumen completo:** `pruebas/resultados/fase7-resumen.md`.

## Resultados (T0–T72)

Durante el periodo no hubo ningún reinicio de la tablet: un solo `boot_count` y 4 días y 21 h de `uptime` en la lectura. Hubo 4 ciclos de TikTok con bloqueo, y el usuario usó «Abrir <hábito>» desde la pantalla de bloqueo 5 veces.

| Área | Criterio (D47) | Resultado |
|---|---|---|
| Contador | Error ≤ 5 s + 1 %; nunca más que la sonda; sin perdidas ni duplicadas | 39 sesiones. **De más: 0**, duplicadas: 0, perdidas: 0. El script marca 3 con «error», pero son de emparejamiento: Modos partió en dos una sesión que la sonda une (huecos de 1,0 s y de 32 ms; 50,9 + 8,1 s frente a 60,4 s y 129,6 + 0,5 s frente a 130,0 s). El total cuadra al segundo ✅ |
| Contador | Pérdida ≤ 15 s por reinicio | Sin reinicios en el periodo. Se comprobó en las fases 3 y 6 (R12, R13) |
| Contador | Cursor ≤ 30 s con la pantalla encendida; 0 fallos | 0 fallos de paso, paso más lento de 489 ms. El cursor llega a 1056 s en 11 líneas con la pantalla encendida, pero solo avanza cuando hay eventos nuevos. Ninguna de esas líneas coincide con una sesión mal contada ✅ |
| Transiciones | Bloqueo con la app delante ≤ 1 s | 3 de 4 en 0,1 s. Una en 1,9 s (05/12 09:18), al encender la pantalla con TikTok a 2,5 s del límite ⚠️ |
| Transiciones | Aviso, desbloqueo y reglas ≤ 15 s con la pantalla encendida | Avisos entre 0,6 y 3,6 s. Los dos desbloqueos con retraso grande (11 877 s y 3061 s) vencieron con la pantalla apagada y se aplicaron al encenderla, como está previsto ✅ |
| Bloqueo | Guardian ≤ 1 s (p95); respaldo ≤ 5 s | Vía `ventana`: mediana de 440 ms, pero p95 de 3087 ms. Vía `ventanas`: mediana de 2563 ms y máximo de 3641 ms. Vía `contador`: mediana de 555 ms, con un caso de 6403 ms (el de 05/12 09:18). 0 reintentos ❌ (fallo menor, D48) |
| Bloqueo | Ninguna fuga > 1 s | **11 fugas de 1,0 a 3,7 s**, unos 22 s en total en 72 h, todas de TikTok. La app se cerró siempre a la primera y nunca se pudo usar ❌ (fallo menor, D48) |
| Bloqueo | Guardian desconectado ≤ 2,5 s | 0 desconexiones; Guardian conectado en todas las líneas `SALUD` con el bloqueo encendido ✅ |
| Proceso | Si muere, vuelve solo; 0 errores | Un solo proceso (pid 3091) durante todo el periodo y hasta la lectura (117 h): 0 muertes, 0 `onCreate` nuevos, 0 `ERROR`. `logcat -b events` no tiene `am_kill` ni `am_proc_died` de Modos ✅ |
| Proceso | Reglas vigentes | Un `CONFIG RECHAZADO` (04/12 09:11): con TikTok bloqueada, bajar el objetivo de Braincup se rechazó como manda D35 ✅ |
| Coste | Sin crecimiento sostenido de PSS | PSS entre 37 y 62 MB, que sube al abrir la interfaz y baja después. A las 117 h, 41–52 MB; `meminfo` final: 51,9 MB. Sin tendencia ✅ |
| Coste | CPU en reposo del orden de R14 | 125 s de CPU en 65,5 h, el 0,053 % de un núcleo en total. Con la pantalla apagada y TikTok bloqueada, 0,8 s en 7,3 h (04/12 00:04–07:20), unos 0,003 %. Los picos coinciden con la interfaz abierta ✅ |
| Coste | Modos < 1 % del consumo | `batterystats` no da a Modos (uid 10025) ninguna estimación de consumo. Solo cubre las últimas ~17 h porque se reinicia al cargar. Batería con la pantalla apagada y sin cargar: 0,56 %/h en 58,5 h. Con la pantalla encendida: 14 %/h ✅ |
| Sonda | Referencia continua | 1354 `VIVO`, sin huecos de más de 20 min. Sesiones reconstruidas: 42 ✅ |

**Del 06/12 al 08/12** (`fase7-resumen-hasta-hoy`, fuera del periodo medido): un ciclo más (el 4) con su desbloqueo, el ciclo 5 en curso, 0 errores y el mismo proceso vivo.

### Fugas y latencia del bloqueo (pendiente P7-1)

Todas las fugas siguen uno de dos patrones:

1. **Reabrir TikTok justo después de cerrarla** (04/12 09:11–09:24 y 13:01). La detección llega por `TYPE_WINDOWS_CHANGED` (vía `ventanas`) con 2,5–3,6 s de retraso, o por `TYPE_WINDOW_STATE_CHANGED` con un tiempo de evento antiguo. Parece que EMUI no envía `WINDOW_STATE_CHANGED` al volver a una tarea que está en recientes, o lo agrupa, y la lista de ventanas llega tarde.
2. **El límite se cumple justo al encender la pantalla** (05/12 09:18). El contador necesitó 6,4 s para el primer paso después de despertar.

Según D48 es un fallo menor: no cuenta de más, no bloquea lo que no toca y TikTok no llegó a usarse. Así que no reinicia el periodo. Se propone investigarlo en una **3.7.2** antes de la fase siguiente. Lo que habría que estudiar:
- reaccionar en el Guardian también a `TYPE_WINDOW_CONTENT_CHANGED` o `TYPE_VIEW_FOCUSED` de un paquete bloqueado, que llegan antes;
- con alguna app bloqueada, pedir la lista de ventanas al recibir `GLOBAL_ACTION_RECENTS` o el evento del lanzador;
- dar un tick del contador nada más encender la pantalla.

## Regresión

| # | Resultado |
|---|---|
| R1–R4, R7–R9 | `pruebas/resultados/v3.7.1-fase7.txt` sale igual que `v3.7-fase6.txt`, salvo la batería, la temperatura y el brillo automático del modo ahorro (63 frente a 11, según la luz) ✅. El script no reconoció el modo inicial en la pantalla (`modo_inicial=?`), así que no escribió `modo_final`. La notificación inicial decía «Modo ahorro», la tablet terminó en ahorro y el brillo manual inicial (255) se restauró |
| R6, R10 | Sin repetir: `Modes` y el hilo `monitor` solo cambian para programar `SALUD` |
| R12 | Con `am crash`, el sistema reinició el servicio por `START_STICKY` a los 70 s. El contador y el control volvieron, el Guardian se conectó en 39 ms y se escribió `SALUD inicio` ✅ |
| R14 | Proceso recién reiniciado (`am crash` + 90 s), en reposo, 300 s, con `limites` y `bloqueo` encendidos. Resultados: 8,6 MB y 38 ticks; repetición, 9,2 MB y 21 ticks (la pantalla se apagó durante la repetición). La fase 6 dio 6,6–7,0 MB y 28–33 ticks. La CPU está dentro del ruido (21–40). El PSS sube unos 2 MB: es la clase `Salud` y la base más grande tras 5 días de historial, y no crece con el tiempo (ver «Coste») ✅ |
| R5, R11 | Visuales: sin cambios en la interfaz en esta fase |

Al terminar, la tablet quedó como estaba:
- modo ahorro;
- rotación automática en 0 y `stay_on_while_plugged_in` en 0;
- la misma configuración real de límites, con `bloqueo` encendido y TikTok observada;
- la sonda sigue registrando.

## Pendientes de la fase

| # | Pendiente | Estado |
|---|---|---|
| P7-1 | Fugas de 1–3,7 s y latencia de las vías `ventanas` y `contador` | Propuesto para la 3.7.2 (ver arriba) |
| B3b | Tocar una notificación real de una app bloqueada | Sin datos: el diagnóstico no lo distingue y el usuario no lo apuntó |
| «Abrir <hábito>» | Desde la pantalla de bloqueo | 5 veces, todas abrieron el hábito y contaron ✅. Desde la notificación no consta |
| E10 | Registro largo de la sonda | 5 días seguidos, 7,7 MB, sin huecos ✅ |
| Script | Emparejamiento cuando Modos parte una sesión que la sonda une | Mejora menor del script: sumar las sesiones consecutivas de Modos que caen dentro de una de la sonda |
| D1 | Device Owner | Ver abajo |

## D1 (Device Owner) con los datos de la fase

En 117 h, el bloqueo por accesibilidad no se cayó ni una vez y el proceso no murió. El problema que queda es la latencia, que el Device Owner no resuelve. Lo que sí aporta el Device Owner es impedir desinstalar Modos o quitarle permisos (un salto deliberado), no hacer el bloqueo más rápido. Además, hoy exige quitar las cuentas o restablecer la tablet.

**Propuesta:** dejar D1 sin activar para los límites actuales y decidirla junto con la restricción de contenido para adultos. Allí es imprescindible, como explica el brief de esa función (su decisión D51).
