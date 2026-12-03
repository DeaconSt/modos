# Brief para continuar: Modos, después de la fase 4

Lee este archivo primero y después, en este orden: [REQUIREMENTS.md](REQUIREMENTS.md), [BUSINESS_RULES.md](BUSINESS_RULES.md), [ARCHITECTURE.md](ARCHITECTURE.md), [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md), [INFORME-fase0.md](INFORME-fase0.md) (sobre todo PoC-2, accesibilidad y bloqueo), [INFORME-fase3.md](INFORME-fase3.md) e [INFORME-fase4.md](INFORME-fase4.md). INFORME-fase2.md es opcional. Luego revisa el código de `src/`, `engine/` y `build.ps1`.

## Contexto en tres líneas

Modos es una app Android propia (Java, sin Gradle ni dependencias) para una HUAWEI MatePad T10s (AGS3-W09) con Android 10 / EMUI 10.1. Cambia entre los modos juego, ahorro y noche. Se le está añadiendo un sistema de **apps restringidas con límite de uso, espera y desbloqueo por hábitos**, con un ciclo independiente por app. Se descartó Flutter; iOS será un proyecto posterior e independiente.

## Dónde estamos

| Fase | Estado | Rama, versión |
|---|---|---|
| 0, 1A, 1B | ✅ | `poc/fase0`, `fase-1a/estabilizacion` (3.1), `fase-1b/infraestructura` (3.2) |
| 2. Contador en modo observación | ✅ | `fase-2/contador`, 3.3 |
| 3. Ciclos por app (bloqueo simulado) | ✅ | `fase-3/ciclos`, 3.4 y 3.4.1 (coste en reposo reducido) |
| 4. Hábitos y desbloqueo | ✅ | **`fase-4/habitos`**, 3.5 |
| **5. Bloqueo real** | **Siguiente: detallar y pedir aprobación** | saldrá como `fase-5/...` desde `fase-4/habitos` |

- **En la tablet:** la 3.5 instalada, con `limites` activo, TikTok observado y sin apps restringidas ni hábitos. `limites.db` está en la versión 4.
- **Repositorio:** privado, `DeaconSt/modos-tablet` en GitHub (`origin`). Cada rama sale de la anterior. Nada está fusionado con `main`.
- **Copias de trabajo:**
  - `C:\repos\modos-tablet` sigue en `fase-2/contador`.
  - Las fases 3 y 4 se hicieron en la copia `C:\repos\modos-tablet-fase3` (`git worktree`), que ahora está en `fase-4/habitos`. Puedes seguir en ella o crear otra.
- **Respaldo de la versión original:** `C:\repos\modos-tablet-respaldo` y la etiqueta `v3.0-base`.
- **App sonda de la fase 0** (`com.gordillo.modos.sonda`, rama `poc/fase0`): sigue instalada, con la accesibilidad activa y el bloqueo apagado. Registra ventanas y eventos en `/sdcard/Android/data/com.gordillo.modos.sonda/files/diag/sonda-AAAAMMDD.tsv` y sirve de referencia independiente para medir tiempos. En las fases 3 y 4 confirmó los instantes calculados con pocos ms de diferencia.

## Qué hay ya para el bloqueo real

- **Motor (`engine/`, Java puro, 70 pruebas):**
  - `MotorCiclos` decide DISPONIBLE o BLOQUEADO por app: bloqueo en el instante calculado, espera con reloj monotónico y entre arranques (D3), y desbloqueo por espera o por hábitos (D12).
  - `Cadencia` decide cada cuánto consulta el contador.
  - `Configuracion` valida los cambios.
- **`ContadorLimites`** (hilo `limites`, dentro de `MonitorService`):
  - Hoy es la única fuente de verdad del estado de los ciclos.
  - Consulta cada 5 s con una app contada delante, cada 15 s en reposo y nada con la pantalla apagada.
  - Guarda todo en una transacción y avisa con notificaciones. Hoy el bloqueo es **simulado**: «se habría bloqueado».
- **`limites.db` v4** (`LimitesDb`): todos los accesos van bajo `ContadorLimites.CERROJO`, porque el contador cierra la base cuando no la usa.
- **`Funciones`:** interruptores `limites` y `bloqueo` (este último sigue sin usarse), apagados por defecto.
- **`Rescate`:**
  - Receptor protegido por `WRITE_SECURE_SETTINGS`, así que solo lo puede usar el shell de ADB.
  - `RESCATE` apaga `bloqueo` y `limites`; es el único desbloqueo de emergencia (D8).
  - Además: `ESTADO`, `OBSERVAR`, `RESTRINGIR` (con `-e reglas`), `QUITAR`, `HABITO`, `QUITAR_HABITO` y `REGLA`.
- **`LimitesActivity`:** pantalla técnica de solo lectura.

## Fase 5: lo que ya está decidido (para detallar el plan)

- **Resumen del plan** (IMPLEMENTATION_PLAN §4):
  - `GuardianService` (accesibilidad) con `GLOBAL_ACTION_HOME` y una superposición `TYPE_ACCESSIBILITY_OVERLAY` inmediata.
  - Reparación de la configuración.
  - Arranque desde `onServiceConnected`.
  - Fallar cerrado (D7).
- **Aceptación prevista:**
  - Bloqueo en ≤ 1 s desde que se abre la app.
  - Cubre recientes, notificación, enlace y ventana flotante.
  - Rescate probado.
- **Resultados de la fase 0 que lo sustentan** (INFORME-fase0 PoC-2):
  - La superposición de accesibilidad aparece en 210 ms (685 ms justo tras pulsar Inicio).
  - Una actividad se retrasa hasta 9 s si se pulsó Inicio hace menos de 5 s, así que la actividad de bloqueo es solo informativa.
  - Activar la accesibilidad escribiendo `Settings.Secure` funciona sin aviso de EMUI.
  - Forzar la detención saca la app de la lista de accesibilidad.
  - Al arrancar, el sistema vincula la accesibilidad en unos 2 s, mucho antes que `BOOT_COMPLETED` (26–35 s).
- **Decisiones que afectan a la fase:**
  - D7: sin acceso a uso o a accesibilidad, las restringidas quedan bloqueadas.
  - D8: no hay desbloqueo de emergencia en la app, solo `RESCATE` por ADB.
  - D9: los ajustes de Modos no se protegen con accesibilidad.
  - D10: GBox queda fuera.
  - D1 (Device Owner) sigue pendiente hasta después de la fase 7. El bloqueo debe ir detrás de una interfaz para poder añadirlo.
- **Puntos de diseño que conviene proponer y confirmar con el usuario:**
  - **Fuente de verdad del estado bloqueado.**
    - La accesibilidad detecta la app en primer plano al instante; el contador tarda hasta 5 s.
    - Lo natural: `GuardianService` lee el estado de los ciclos que publica el contador, que está en memoria, en el mismo proceso, bajo el cerrojo.
    - Al ver una restringida BLOQUEADA en primer plano, la saca.
    - Para que el bloqueo en el límite sea ≤ 1 s, el contador puede programar una consulta en el instante calculado del bloqueo (la `Cadencia` ya sabe lo que falta).
  - **Cómo se entera la accesibilidad del cambio de estado** sin volver a leer la base: una instantánea en memoria con lo bloqueado.
  - **Qué muestra la superposición y cuándo se quita.** Por ejemplo: nombre de la app, espera restante y progreso de las reglas.
  - **Cómo se aplica D7** cuando faltan permisos, y cómo se repara la configuración: accesibilidad, uso, `Inicio de aplicaciones`.
  - **Interruptor `bloqueo`:** encendido solo si `limites` está encendido, y `RESCATE` apaga los dos.
  - **Coste:** la accesibilidad recibe muchos eventos. Filtrar con `eventTypes` y `packageNames`, y no tocar la base en `onAccessibilityEvent`. R14 debe seguir dentro del criterio.
  - **Coexistencia con la sonda:** también tiene accesibilidad; desactivarla o dejarla solo registrando durante las pruebas.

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

## Pendientes del usuario (no bloquean la fase 5)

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
