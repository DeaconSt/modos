# Modos

App Android para la HUAWEI MatePad T (Android 10, sin servicios de Google) que cambia la tablet entre tres modos con un toque.

| Modo | Qué hace |
|---|---|
| 🎮 **Juego** | Sin animaciones, brillo alto, rotación bloqueada, No molestar, libera RAM e indicador flotante de RAM / temperatura / batería |
| 🔋 **Ahorro** | Animaciones 0,5x, brillo automático, pantalla corta y sin escaneos de Wi-Fi/Bluetooth en segundo plano |
| 🌙 **Noche** | Brillo mínimo, filtro de luz azul de Huawei y No molestar |

Extras: botón en el panel de notificaciones, modo juego automático al abrir un juego de tu lista, aviso al llegar al límite de carga y panel de batería con salud estimada.

## Capturas

Tomadas en la MatePad T10s (EMUI 10.1) durante el uso real de la fase 7.

| Inicio | Modos y límites | Pantalla «Límites» |
|---|---|---|
| ![Pantalla de inicio con el estado de la batería](docs/capturas/inicio.png) | ![Modos y tarjeta de límites de uso](docs/capturas/modos-y-limites.png) | ![Límites de uso: interruptores y app restringida con sus hábitos](docs/capturas/limites.png) |

## Sobre el desarrollo

Además de los modos, Modos incluye **límites de uso por app**. Cada app restringida tiene un tiempo máximo por ciclo y una espera. Se puede desbloquear antes cumpliendo objetivos en apps de hábitos, como lectura o meditación. El bloqueo es real: un servicio de accesibilidad saca la app y muestra una pantalla propia.

Puntos técnicos:

- **Android nativo en Java 8, sin Gradle ni dependencias.** Se compila con un script de PowerShell sobre las herramientas del SDK: `aapt2`, `javac`, `d8` y `apksigner`.
- **Motor en Java puro (`engine/`).** Contiene los ciclos, las reglas y el contador, y compila sin `android.jar`. Tiene 84 pruebas que se ejecutan en el PC en cada compilación.
- **Medido contra una referencia independiente.** La [sonda](poc/sonda/LEEME.md) es una app aparte que registra los eventos de uso y las ventanas. El script [`pruebas/resumen-diag.ps1`](pruebas/resumen-diag.ps1) reconstruye las sesiones con su propio algoritmo y las compara con lo que contó Modos.
- **Desarrollo por fases con decisiones documentadas.** Cada fase tiene su rama (`poc/fase0`, `fase-1a/…` … `fase-7/resistencia`) y su informe en [docs/](docs/): requisitos, reglas de negocio (D1–D50), arquitectura y resultados en la tablet.
- **Prueba de resistencia de 72 h con uso real en EMUI** ([INFORME-fase7](docs/INFORME-fase7.md)). El proceso aguantó 117 h sin morir, con 0 s contados de más frente a la sonda y un coste en reposo despreciable.

## Compilar

Requisitos en Windows: JDK 17 y Android SDK (`build-tools;34.0.0`, `platforms;android-29`). No usa Gradle. La clave de firma (`debug.keystore`) no está en el repositorio: la primera compilación crea una nueva. Una APK firmada con otra clave no se instala encima de una versión ya instalada; hay que desinstalar primero.

```powershell
.\build.ps1             # genera Modos.apk
.\build.ps1 -instalar   # además lo instala por ADB y da los permisos
```

## Permisos que se dan por ADB (una sola vez)

```powershell
adb shell pm grant com.gordillo.modos android.permission.WRITE_SECURE_SETTINGS
adb shell appops set com.gordillo.modos WRITE_SETTINGS allow
adb shell appops set com.gordillo.modos GET_USAGE_STATS allow
adb shell appops set com.gordillo.modos SYSTEM_ALERT_WINDOW allow
adb shell cmd notification allow_dnd com.gordillo.modos
adb shell "dumpsys deviceidle whitelist +com.gordillo.modos"
```

## Inicio de aplicaciones de EMUI (obligatorio)

En *Ajustes → Batería → Inicio de aplicaciones*, Modos debe quedar en **Gestionar manualmente** con **Inicio automático, Inicio secundario y Ejecutar en segundo plano** activados. Con "Gestionar automáticamente" EMUI puede no entregar el aviso de arranque y el servicio no vuelve tras reiniciar (comprobado en la fase 0).

Ojo: en esa pantalla el interruptor encendido significa "Gestionar automáticamente". Hay que apagarlo para que aparezcan las tres opciones.

## Instalar una actualización

En esta tablet `adb install` falla (EMUI cierra la confirmación al instante). Copia el APK a Descargas e instálalo desde Archivos:

```powershell
adb push Modos.apk /sdcard/Download/Modos-<version>.apk
```

Después **reinicia la tablet**: EMUI no vuelve a conectar el botón del panel tras actualizar la app hasta reiniciar (comprobado en las fases 1A y 1B). El servicio sí vuelve solo.

## Pruebas de regresión

```powershell
.\pruebas\regresion.ps1 -Salida pruebas\resultados\<version>.txt
```

Cambia de modo en la tablet como lo haría el usuario, guarda los ajustes que resultan en cada modo y deja la tablet en el modo y el brillo en que estaba.

## Pruebas del motor

`engine/` es Java puro (sin `android.*`) y tiene sus pruebas en `engine/test` (clases `*Pruebas` con métodos estáticos `prueba*`). `build.ps1` las ejecuta antes de generar el APK y se detiene si alguna falla; `.\build.ps1 -pruebas` ejecuta solo las pruebas.

## Diagnóstico

```powershell
adb pull /sdcard/Android/data/com.gordillo.modos/files/diag
```

Un archivo por día (`modos-AAAAMMDD.tsv`, se guardan 14 días): arranques del servicio, cambios de modo, modo juego automático, cierre de GBox y errores.

Desde la 3.7.1 (fase 7) hay además una línea `SALUD` al arrancar el servicio, cada 15 min y al encender o apagar la pantalla: pid, tiempo de vida y CPU del proceso, PSS (como mucho una vez por hora), batería, pantalla, interruptores, Guardian, accesibilidad, acceso a uso, rotación automática y el resumen del contador (pasos, fallos, paso más lento, antigüedad del cursor y del latido, apps bloqueadas). Solo registra.

Resumen de un periodo (diagnóstico y sonda, sin dependencias):

```powershell
.\pruebas\resumen-diag.ps1 -Modos diag\modos -Sonda diag\sonda -Desde "2026-12-04 10:00" -Hasta "2026-12-07 10:00" -Salida pruebas\resultados\fase7-resumen.md
```

La sonda (`com.gordillo.modos.sonda`) es la app de referencia independiente con la que se contrasta el contador. Registra los eventos de uso, las ventanas por accesibilidad, `VIVO` y las marcas por ADB, y se compila con su propio script. El código y las instrucciones están en [poc/sonda/LEEME.md](poc/sonda/LEEME.md). Sus registros se copian así:

```powershell
adb pull /sdcard/Android/data/com.gordillo.modos.sonda/files/diag
```

## Funciones nuevas y rescate por ADB

Los límites de uso y el bloqueo nacen apagados (preferencias `funciones`) y sus datos van en `limites.db`, aparte de los modos. Desde el PC:

```powershell
adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.RESCATE
adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.ESTADO
adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.FUNCION -e f limites --ez on true
```

`RESCATE` apaga el bloqueo y los límites; `ESTADO` escribe en el diagnóstico el modo, las funciones, la versión de la base y, desde la 3.3, los totales del contador. Solo los puede enviar el shell de ADB.

### Contador de uso en modo observación (3.3, fase 2)

Con `limites` activado, el servicio mide en un hilo propio (`limites`) el tiempo en primer plano de las apps observadas, sin ciclos ni bloqueo. Lee los eventos de uso del sistema (desde la 3.4.1: cada 5 s con una app contada delante, cada 15 s en reposo y nada con la pantalla apagada) y guarda en `limites.db` (versión 2), en una sola transacción, las sesiones cerradas, las abiertas y el cursor. Si el proceso muere, recupera el tiempo al volver; tras un reinicio, una sesión que quedó abierta se cierra en el último latido (cada 15 s).

```powershell
adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.OBSERVAR -e paquetes com.ejemplo.app,com.otra.app
adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.ESTADO
```

### Ciclos por app con bloqueo simulado (3.4, fase 3)

Cada app restringida tiene su propio ciclo: suma su tiempo en primer plano hasta el límite, queda **bloqueada** en el instante exacto en que lo cruza y vuelve a estar disponible al cumplirse su espera, que sigue corriendo con la tablet apagada. En esta fase el bloqueo es **simulado**: se avisa con una notificación ("se habría bloqueado") y a los 2 minutos del límite, pero la app no se cierra. Los cambios de configuración se aplican en el ciclo siguiente; durante un bloqueo no se puede quitar la app ni bajar objetivos.

```powershell
adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.RESTRINGIR -e paquete com.ejemplo.app --el limite_ms 1500000 --el espera_ms 14400000
adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.QUITAR -e paquete com.ejemplo.app
adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.HABITO -e paquete com.ejemplo.lectura
adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.REGLA -e restringida com.ejemplo.app -e habito com.ejemplo.lectura --el objetivo_ms 1800000
adb shell am start -n com.gordillo.modos/.DetallesLimitesActivity
```

El resultado de cada cambio (o `RECHAZADO: motivo`) queda en el diagnóstico como `CONFIG`, y cada transición como `CICLO`.

### Hábitos y desbloqueo (3.5, fase 4)

Mientras una app está bloqueada, el tiempo en sus apps de hábito suma a sus reglas. Se desbloquea al cumplirse todas las reglas o la espera, lo que llegue antes, en el instante exacto, aunque el hábito siga abierto. Cada regla avanza por separado. Un mismo rato de hábito suma a todas las apps bloqueadas que lo usan. El hábito usado antes del bloqueo no cuenta. Avisa al cumplirse cada regla (con lo que falta) y al desbloquear (por hábitos o por espera). Para dar de alta una app con sus reglas en un solo cambio, de modo que valgan desde el primer ciclo:

```powershell
adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.RESTRINGIR -e paquete com.ejemplo.app --el limite_ms 1500000 --el espera_ms 14400000 -e reglas com.ejemplo.lectura=1800000,com.ejemplo.meditacion=900000
```

`ESTADO` y la pantalla «Detalles técnicos» (`DetallesLimitesActivity`) muestran el progreso de cada regla.

### Bloqueo real (3.6.2, fase 5)

Con `bloqueo` encendido (solo se puede con `limites` encendido), las apps restringidas bloqueadas se sacan de la pantalla de verdad:

```powershell
adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.FUNCION -e f bloqueo --ez on true
```

- Al encenderlo, Modos se añade sola a la accesibilidad (`Modos: bloqueo de apps`) sin quitar otros servicios. Si alguien la desactiva, se vuelve a activar mientras `bloqueo` siga encendido. Al apagarlo, o con `RESCATE`, se quita.
- Al abrir una app bloqueada (desde el escritorio, recientes, un enlace, una notificación o una ventana flotante), o al llegar a su límite con la app abierta, pulsa Inicio y pone encima una pantalla con la hora a la que vuelve a estar disponible y el progreso de los hábitos. «Entendido» la cierra cuando la app ya no está en pantalla. En pantalla dividida primero deshace la división; si aun así la app sigue visible, la pantalla solo cubre su ventana.
- Sin acceso a los datos de uso, todas las restringidas quedan bloqueadas y aparece una notificación fija hasta que se restablezca.
- Si el servicio de accesibilidad no está conectado (por ejemplo, tras forzar la detención de Modos y hasta reiniciar), un respaldo del servicio en primer plano abre el escritorio y pone la misma pantalla, con hasta 5 s de retraso. Si tras 15 s el servicio de accesibilidad sigue sin conectarse, una notificación fija pide reiniciar la tablet.
- No se pueden restringir Modos, la interfaz del sistema, el escritorio ni los teclados activos.
- El único desbloqueo de emergencia es `RESCATE` por ADB.

### Interfaz de límites (3.7, fase 6)

Todo lo anterior se puede hacer ya desde la app, sin ADB:

- **Pantalla principal:** debajo de los modos, la tarjeta «Límites de uso» muestra cada app restringida con su consumo, o «hasta las HH:mm» si está bloqueada. Al tocarla se abre la pantalla «Límites».
- **Pantalla «Límites»:**
  - interruptores «Límites de uso» y «Bloqueo real»;
  - las apps restringidas con su estado, barra, configuración, progreso de los hábitos durante el bloqueo y, si hay un cambio pendiente, «Próximo ciclo: …»;
  - la lista de hábitos;
  - el estado de los permisos, con botones a los ajustes;
  - el enlace a «Detalles técnicos».
- **Añadir o editar una app:** se elige la app y se fijan el límite, la espera y, por cada hábito, si cuenta y su objetivo:
  - en el selector no aparecen Modos, el sistema, el escritorio, los teclados ni las apps que ya están en la otra lista;
  - límite: 15, 25 o 40 min, 1 h u «Otro…», entre 1 min y 12 h;
  - espera: de 1 a 4 h u «Otro…», entre 1 min y 24 h;
  - objetivo de cada hábito: 10, 15 o 30 min, 1 h u «Otro…», entre 1 min y 4 h.
- **Con alguna app bloqueada:**
  - No se pueden apagar los interruptores, quitar apps ni quitar o bajar los hábitos de la app bloqueada. La app lo explica y no cambia nada.
  - Encender, subir límites o añadir apps se puede siempre.
  - Los cambios valen desde el próximo ciclo.
- **Pantalla de bloqueo:** icono de la app, cuenta atrás, hora a la que vuelve a estar disponible, progreso de cada hábito con «Abrir», y «Entendido». Sin acceso a datos de uso explica por qué está bloqueada y ofrece «Conceder acceso».
- **Avisos:** «Quedan 2 min de X», «X bloqueada hasta las HH:mm» (con «Abrir <hábito>»), regla cumplida y «X vuelve a estar disponible». Al tocarlos se abre la pantalla «Límites».
- **Diagnóstico:** cada cambio hecho desde la app queda como `CONFIG desde la app: …`, y cada intento rechazado de apagar, como `FUNCION RECHAZADO desde la app`.
- Las apps observadas (fase 2) siguen configurándose solo por ADB.

`OBSERVAR` sustituye la lista (las apps nuevas cuentan desde ese momento; las quitadas conservan su historial). Cada sesión cerrada queda en el diagnóstico como `SESION` y `ESTADO` añade, por app, el tiempo de hoy, el total, el número de sesiones y la sesión abierta. Con `limites` apagado la app se comporta igual que la 3.2.

## Firma

`debug.keystore` (contraseña `android`) firma el APK. Hay que conservarlo: Android solo acepta actualizaciones firmadas con la misma clave.

## Scripts de PC

En `scripts-pc/` están los scripts por ADB: modo juego, modo normal y restaurar la configuración original de la tablet.
