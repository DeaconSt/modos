# Brief para continuar: Modos, después de la fase 5

Lee este archivo primero y después, en este orden: [REQUIREMENTS.md](REQUIREMENTS.md), [BUSINESS_RULES.md](BUSINESS_RULES.md), [ARCHITECTURE.md](ARCHITECTURE.md), [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md), [INFORME-fase5.md](INFORME-fase5.md), [INFORME-fase4.md](INFORME-fase4.md) e [INFORME-fase3.md](INFORME-fase3.md). INFORME-fase0.md (PoC-2) e INFORME-fase2.md son opcionales. Luego revisa el código de `src/`, `engine/` y `build.ps1`.

## Contexto en tres líneas

Modos es una app Android propia (Java, sin Gradle ni dependencias) para una HUAWEI MatePad T10s (AGS3-W09) con Android 10 / EMUI 10.1. Cambia entre los modos juego, ahorro y noche. Se le ha añadido un sistema de **apps restringidas con límite de uso, espera, desbloqueo por hábitos y bloqueo real**, con un ciclo independiente por app. Se descartó Flutter; iOS será un proyecto posterior e independiente.

## Dónde estamos

| Fase | Estado | Rama, versión |
|---|---|---|
| 0, 1A, 1B | ✅ | `poc/fase0`, `fase-1a/estabilizacion` (3.1), `fase-1b/infraestructura` (3.2) |
| 2. Contador en modo observación | ✅ | `fase-2/contador`, 3.3 |
| 3. Ciclos por app (bloqueo simulado) | ✅ | `fase-3/ciclos`, 3.4 y 3.4.1 |
| 4. Hábitos y desbloqueo | ✅ | `fase-4/habitos`, 3.5 |
| 5. Bloqueo real | ✅ | **`fase-5/bloqueo`**, 3.6.2 (`versionCode` 12) |
| **6. Interfaz definitiva** | **Siguiente: detallar y pedir aprobación** | saldrá como `fase-6/...` desde `fase-5/bloqueo` |

- **En la tablet:** la 3.6.2 instalada, con `limites` activo, `bloqueo` apagado, TikTok observado y sin apps restringidas ni hábitos. `limites.db` está en la versión 4. La accesibilidad de Modos solo está activa con `bloqueo` encendido.
- **Repositorio:** privado, `DeaconSt/modos-tablet` en GitHub (`origin`). Cada rama sale de la anterior. Nada está fusionado con `main`. `fase-5/bloqueo` no está subida salvo que el usuario lo pida.
- **Copias de trabajo:**
  - `C:\repos\modos-tablet` sigue en `fase-2/contador`.
  - Las fases 3, 4 y 5 se hicieron en la copia `C:\repos\modos-tablet-fase3` (`git worktree`), que ahora está en `fase-5/bloqueo`.
- **Respaldo de la versión original:** `C:\repos\modos-tablet-respaldo` y la etiqueta `v3.0-base`.
- **App sonda de la fase 0** (`com.gordillo.modos.sonda`, rama `poc/fase0`): sigue instalada, con la accesibilidad activa y su bloqueo apagado. Registra ventanas y eventos en `/sdcard/Android/data/com.gordillo.modos.sonda/files/diag/sonda-AAAAMMDD.tsv`; sigue siendo la referencia independiente de tiempos (D30).

## Qué hay ya

- **Motor (`engine/`, Java puro, 77 pruebas):** `MotorCiclos`, `Cadencia` (también la consulta en el instante del límite, D20), `Configuracion` (también apps protegidas, D27) e `Instantanea` (lo que el bloqueo necesita, D19).
- **`ContadorLimites`** (hilo `limites`): única fuente de verdad. Publica la instantánea en `Bloqueo` tras cada consulta; sin acceso a uso bloquea todas las restringidas (D7) sin avanzar el cursor.
- **Bloqueo real (`bloqueo`):** `GuardianService` (accesibilidad: Inicio + superposición; pantalla dividida y ventana flotante, D21–D23), `ControlBloqueo` (activa y repara la accesibilidad, respaldo sin Guardian, D24–D26), `Superposicion` (pantalla de bloqueo provisional), `Reparacion`.
- **`Rescate`** (solo shell de ADB): `RESCATE` apaga `bloqueo` y `limites` y quita la accesibilidad de Modos; es el único desbloqueo de emergencia (D8). Además `FUNCION`, `ESTADO` (incluye el estado del bloqueo), `OBSERVAR`, `RESTRINGIR`, `QUITAR`, `HABITO`, `QUITAR_HABITO` y `REGLA`.
- **`LimitesActivity`:** pantalla técnica de solo lectura.

## Fase 6: lo que conviene proponer (interfaz definitiva)

- Resumen del plan (IMPLEMENTATION_PLAN §4): tarjeta de límites, ajustes, pantalla de bloqueo y notificación.
- La pantalla de bloqueo actual es `Superposicion` (vistas por código): la interfaz definitiva puede sustituir su contenido sin tocar cuándo se muestra.
- Hoy todo se configura por ADB (`Rescate`); la fase 6 debe permitir dar de alta restringidas, hábitos y reglas desde la app, con la validación de `ControlLimites` (D4, D16, D27, R-ADI-1).
- D9: los ajustes de Modos no se protegen con accesibilidad.
- Limitaciones conocidas de la fase 5 que la interfaz puede hacer visibles (ver INFORME-fase5): tras forzar la detención el Guardian a veces no vuelve hasta reiniciar o actualizar (cubre el respaldo, ≤ 5 s; la 3.6.2 avisa con una notificación fija que pide reiniciar); en pantalla dividida el bloqueo tarda unos 2,4 s por el retraso de los eventos del sistema.

## Forma de trabajar acordada con el usuario

- **Idioma:** español. Respuestas claras, con tablas cuando ayuden.
- **Aprobación por fases:** presentar decisiones y plan → el usuario aprueba → implementar. No adelantar fases.
- **Nada acoplado a TikTok:** es solo la app de prueba; la lista de restringidas es genérica.
- **Aislamiento total de los modos actuales:** no tocar las preferencias `modos`, `Modes`, `ModeTile` ni la superposición de los modos desde lo nuevo. Hilo propio, fallos capturados e interruptores apagados por defecto.
- **Prioridad:** fiabilidad del contador > persistencia > bloqueo > interfaz.
- **Rendimiento:** «la app debe funcionar muy óptimamente siempre». Medir R14 en cada fase: contador apagado frente a encendido, con el proceso recién reiniciado y en reposo.
- **Sin dependencias nuevas.** El motor compila sin `android.jar` (lo comprueba `build.ps1`).
- **Acciones sobre la tablet:**
  - Las pruebas por ADB están aceptadas dentro de cada fase: cambiar modos, abrir apps, `am crash`, reiniciar.
  - Antes de copiar e instalar una versión nueva, se pregunta.
  - Dejar siempre la tablet como estaba: modo ahorro, brillo manual (235 de referencia; el usuario puede haberlo cambiado, así que no forzarlo), rotación automática desactivada y `stay_on_while_plugged_in` = 0. Durante las pruebas se usa `stay_on_while_plugged_in` = 7 para que la pantalla no se apague a los 2 min.
- **Instalar:**
  - `adb install` falla en esta tablet.
  - Copiar con `adb push Modos.apk /sdcard/Download/Modos-<version>.apk` y pedir al usuario que lo instale desde Archivos.
  - Después **reiniciar la tablet**: el botón del panel no se reconecta tras actualizar.
- **Commits:** en español, uno por fase en su rama (más los de corrección si hacen falta), con la línea `Co-Authored-By` que indique el sistema. Subir la rama solo si el usuario lo pide.
- **Pruebas en la tablet:** apps de prueba TikTok, Ajustes (`am start -a android.settings.SETTINGS`), Calendario (`com.huawei.calendar`) y Galería (`com.huawei.photos`), con límites de 30–60 s y esperas de 3–10 min. Las demás se abren con `monkey -p <paquete> -c android.intent.category.LAUNCHER 1`. Los resultados se leen en el diagnóstico (`CONFIG`, `CICLO`, `SESION`, `ESTADO`) y se contrastan con la sonda.

## Particularidades de la tablet aprendidas

- **Diálogo «Usar USB para» tras cada reinicio:**
  - Tapa la pantalla y hace fallar la regresión.
  - Se cierra tocando CANCELAR: (600, 1197) en vertical, (960, 836) en horizontal.
  - A veces aparece 30 s o más después del arranque.
  - Es una ventana sobre el escritorio, no una actividad, así que no cuenta como uso de Ajustes.
- **Rotación automática:** aparece activada después de cada reinicio, con origen sin identificar. Comprobarla y devolverla a 0.
- **Modo ahorro:** apaga la pantalla a los 2 min.
- **Filtro de luz azul:** EMUI lo programa por la noche (`eyes_protection_mode` = 3) y la regresión lo deja tal como lo encuentra.
- **PowerShell:** `R` es un alias (`Invoke-History`), así que las funciones de ayuda llevan nombres verbo-sustantivo.
- **Git Bash:** convierte las rutas `/sdcard/...`, así que `adb push` se ejecuta desde PowerShell.
- **Sin Python:** para editar texto, usar `perl` o PowerShell.
- **TikTok:** la versión actual no cambia de actividad.

- **Accesibilidad (fase 5):**
  - Tras reiniciar hay pantalla de bloqueo: se quita con `input keyevent 82` antes de abrir apps, o la app solo está delante 0,5 s.
  - El sistema desvincula y vuelve a vincular todos los servicios de accesibilidad (Modos y la sonda a la vez) al desbloquear la pantalla tras un reinicio, y alguna vez más: 1–2,5 s sin Guardian, que cubre el respaldo.
  - Forzar la detención a veces deja muerta la conexión del sistema con el Guardian: queda en «Binding services» hasta reiniciar o actualizar la app (`dumpsys accessibility`). Cambiar el componente, la lista o la accesibilidad general no lo arregla (3.6.1).
  - La shell no puede desactivar componentes de Modos (`pm disable` da `SecurityException`).
  - `am start --windowingMode 5` abre una ventana flotante; la pantalla dividida se consigue con el botón de la tarjeta en recientes. Una tarea que ya estuvo en ventana flotante vuelve así: `am force-stop` de la app de prueba antes de repetir.
- **Pruebas del motor:** `ReconstructorSesionesPruebas.pruebaFase0EnTrozosIgualQueDeUnaVez` tarda unos 3 min; `.\build.ps1` completo, unos 4–5 min.

## Pendientes del usuario (no bloquean la fase 6)

- B3b (fase 5): tocar una notificación real de una app restringida y bloqueada (EMUI no deja notificación al hacer capturas, y por ADB no se pudo generar una que abra otra app).
- E5 (ventana flotante y pantalla dividida, que confirma D2) y E8 (cambio de hora), a mano y con marcadores por ADB.
- R5 y R11 (revisión visual).
- Revisar el registro de 24 h de la sonda.
- B5: capturas de los Ajustes de Modos.
- D1 (Device Owner), que se decide tras la fase 7.

## Entorno

- Windows; JDK 17 en `%LOCALAPPDATA%\Programs\Microsoft\jdk-17.0.10.7-hotspot`; Android SDK con `build-tools 34.0.0` y `platforms/android-29`; `adb` en el PATH.
- Compilar: `.\build.ps1` (pruebas del motor + APK) o `.\build.ps1 -pruebas` (solo pruebas).
- Regresión: `.\pruebas\regresion.ps1 -Salida pruebas\resultados\<version>.txt`. Se compara con el resultado anterior ignorando brillo y temperatura.
- Diagnóstico: `adb pull /sdcard/Android/data/com.gordillo.modos/files/diag`, o leer `modos-AAAAMMDD.tsv` con `grep`.
- Rescate: `adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.RESCATE`.
- Medir R14:
  - Ejecutar `am crash com.gordillo.modos` y esperar 90 s.
  - PSS: `dumpsys meminfo <pid>`, línea `TOTAL`.
  - CPU: `/proc/<pid>/stat`, campos 14 y 15, durante 300 s con la pantalla encendida.
  - Comparar `limites` apagado y encendido.
