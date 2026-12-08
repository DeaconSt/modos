# Resumen del diagnostico de Modos

Periodo: 03/12 16:07:40 - 06/12 09:40:22. Lineas: Modos 212, sonda 13653.
Duracion: 65.5 h. Arranques de la tablet (boot_count distintos): 1.

Lineas por fuente: SALUD 115, SESION 39, BLOQUEO 22, ESTADO 16, CICLO 11, GBOX 8, CONFIG 1.

Restringidas: com.android.settings, com.huawei.photos, com.zhiliaoapp.musically. Habitos: com.android.settings, com.huawei.calendar, com.inspiredandroid.braincup, com.mmazzarolo.breathly, com.theforeveriris.simplevoicetool, dev.tn3w.shelf. Contadas: com.android.settings, com.huawei.calendar, com.huawei.photos, com.inspiredandroid.braincup, com.mmazzarolo.breathly, com.theforeveriris.simplevoicetool, com.zhiliaoapp.musically, dev.tn3w.shelf.

## Contador frente a la sonda

Sesiones de Modos: 39 (10021.3 s). Correctas: 36. Error > 5 s + 1 %: 3. **De mas: 0.** Duplicadas: 0. Perdidas: 0. Sin referencia en la sonda: 0. Cerradas por latido o reinicio: 0.

| Inicio | Paquete | Modos | Sonda | Diferencia | Cierre M/S | Estado |
|---|---|---:|---:|---:|---|---|
| 04/12 19:48:21 | com.zhiliaoapp.musically | 50.9 s | 60.4 s | -9.4 s | PAUSA/PAUSA | ERROR > 5 s + 1 % |
| 04/12 19:49:13 | com.zhiliaoapp.musically | 8.1 s | 60.4 s | -52.3 s | PAUSA/PAUSA | ERROR > 5 s + 1 % |
| 04/12 23:17:26 | com.zhiliaoapp.musically | 0.5 s | 130.0 s | -129.5 s | PAUSA/PAUSA | ERROR > 5 s + 1 % |

## Transiciones (CICLO)

| Tipo | N | Retraso mediano | p95 | Maximo |
|---|---:|---:|---:|---:|
| AVISO | 4 | 1.5 s | 3.6 s | 3.6 s |
| BLOQUEO | 4 | 0.1 s | 1.9 s | 1.9 s |
| DESBLOQUEO | 3 | 3061.7 s | 11877.2 s | 11877.2 s |

Bloqueos con la app delante detectados en mas de 1 s (D20): 1.
- 05/12 09:18:40 com.zhiliaoapp.musically#3: 1.9 s
Avisos, desbloqueos y reglas con mas de 15 s de retraso: 2 (con la pantalla apagada se detectan al encenderla o a su hora).
- 04/12 04:02:37 com.zhiliaoapp.musically#1 DESBLOQUEO: 11877.2 s
- 05/12 13:18:40 com.zhiliaoapp.musically#3 DESBLOQUEO: 3061.7 s

## Bloqueo

| Via | N | lat_ms mediana | p95 | Maximo |
|---|---:|---:|---:|---:|
| contador | 4 | 555 | 6403 | 6403 |
| ventana | 5 | 440 | 3087 | 3087 |
| ventanas | 7 | 2563 | 3641 | 3641 |

Reintentos (app aun visible): 0. 'Abrir <habito>' desde la pantalla de bloqueo: 5.
Tramos con el bloqueo real encendido: 8. Fugas de mas de 1 s (la sonda ve la app bloqueada delante con el bloqueo encendido): 11.
- 04/12 00:02:37 com.zhiliaoapp.musically#1: 1.0 s delante estando bloqueada (sesion de la sonda cerrada por PAUSA)
- 04/12 09:10:52 com.zhiliaoapp.musically#2: 1.0 s delante estando bloqueada (sesion de la sonda cerrada por PAUSA)
- 04/12 09:11:52 com.zhiliaoapp.musically#2: 1.2 s delante estando bloqueada (sesion de la sonda cerrada por PAUSA)
- 04/12 09:12:11 com.zhiliaoapp.musically#2: 1.2 s delante estando bloqueada (sesion de la sonda cerrada por PAUSA)
- 04/12 09:12:25 com.zhiliaoapp.musically#2: 1.2 s delante estando bloqueada (sesion de la sonda cerrada por PAUSA)
- 04/12 09:23:37 com.zhiliaoapp.musically#2: 2.7 s delante estando bloqueada (sesion de la sonda cerrada por PAUSA)
- 04/12 09:23:48 com.zhiliaoapp.musically#2: 1.1 s delante estando bloqueada (sesion de la sonda cerrada por PAUSA)
- 04/12 13:01:43 com.zhiliaoapp.musically#2: 3.0 s delante estando bloqueada (sesion de la sonda cerrada por PAUSA)
- 05/12 09:18:40 com.zhiliaoapp.musically#3: 3.7 s delante estando bloqueada (sesion de la sonda cerrada por PAUSA)
- 05/12 09:18:49 com.zhiliaoapp.musically#3: 2.8 s delante estando bloqueada (sesion de la sonda cerrada por PAUSA)
- 06/12 09:39:56 com.zhiliaoapp.musically#4: 1.4 s delante estando bloqueada (sesion de la sonda cerrada por PAUSA)

## Guardian y reparaciones

Conexiones: 0. Desconexiones con vuelta: 0 (en el mismo arranque: 0; de mas de 2,5 s: 0).

## Proceso

SERVICIO onCreate: 0; START_STICKY: 0; onDestroy: 0; ARRANQUE: 0; contador iniciado: 0.
Vueltas del servicio sin onDestroy en el mismo arranque (muerte del proceso o actualizacion): 0.

Errores: 0.
Cambios rechazados (CONFIG/FUNCION): 1. Modos aplicados (MODO): 0; automatico (AUTO): 0.

## Salud y coste (lineas SALUD, 3.7.1)

Lineas SALUD: 115; procesos distintos: 1.

| Proceso | Desde | Horas | CPU (s) | % de un nucleo | PSS min-max (MB) |
|---|---|---:|---:|---:|---|
| 111/3091 | 03/12 16:10:44 | 65.5 | 125.4 | 0.053 | 37.4-60.7 |

Bateria sin cargar, pantalla encendida: 4.3 h, 61 puntos, 14.04 %/h.
Bateria sin cargar, pantalla apagada: 58.5 h, 33 puntos, 0.56 %/h.

Contador: fallos de paso 0; paso mas lento 489 ms; cursor con la pantalla encendida: maximo 1056 s, 11 lineas con mas de 30 s (el cursor solo avanza si hay eventos nuevos: revisar cada caso con la sonda).
Lineas con bloqueo encendido y Guardian sin conectar: 0.
Cambios de la rotacion automatica entre lineas SALUD: 0.
Huecos de mas de 20 min entre lineas SALUD empezando con la pantalla encendida: 0.

## Sonda

VIVO: 1354; huecos de mas de 20 min en un mismo arranque: 0. Eventos marcados como tardios: 4522. Sesiones reconstruidas de paquetes contados: 42.
