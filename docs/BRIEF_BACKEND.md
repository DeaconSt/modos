# Brief para continuar: Modos, después de la fase 3

Lee este archivo primero y después, en este orden: [REQUIREMENTS.md](REQUIREMENTS.md), [BUSINESS_RULES.md](BUSINESS_RULES.md), [ARCHITECTURE.md](ARCHITECTURE.md), [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md), [INFORME-fase0.md](INFORME-fase0.md), [INFORME-fase2.md](INFORME-fase2.md) e [INFORME-fase3.md](INFORME-fase3.md). Luego revisa el código de `src/`, `engine/` y `build.ps1`.

## Contexto en tres líneas

Modos es una app Android propia (Java, sin Gradle ni dependencias) para una HUAWEI MatePad T10s con Android 10 / EMUI 10.1 que cambia entre modos juego, ahorro y noche. Se le está añadiendo un sistema de **apps restringidas con límites de uso, esperas y desbloqueo por hábitos**, con ciclos independientes por app. Se descartó Flutter; iOS será un proyecto posterior e independiente.

## Dónde estamos

- Fases 0, 1A, 1B, 2 y 3 terminadas y probadas en la tablet (v3.4 instalada, con `limites` activo, TikTok observado y sin apps restringidas). D2–D11 confirmadas.
- Última rama: **`fase-3/ciclos`** (sale de `fase-2/contador`; se trabajó en la copia `C:\repos\modos-tablet-fase3` con `git worktree`). Las ramas anteriores están en GitHub (`origin`, repo privado `DeaconSt/modos-tablet`). Nada fusionado con `main`.
- Respaldo de la versión original: `C:\repos\modos-tablet-respaldo` y etiqueta `v3.0-base`.
- La app sonda de la fase 0 (`com.gordillo.modos.sonda`) sigue instalada en la tablet con accesibilidad activa y bloqueo apagado, registrando como referencia. Su código está en la rama `poc/fase0`.

## Qué hacer ahora

La fase 3 está cerrada (resultados en INFORME-fase3.md). La siguiente es la **fase 4 (hábitos y desbloqueo)**, resumida en IMPLEMENTATION_PLAN.md §4: detallarla, presentarla al usuario y esperar su aprobación. El coste en reposo del contador ya se redujo en la 3.4.1 (R14 dentro del criterio, ver el informe). La cadencia de consultas es de `engine.Cadencia` y el estado vive en memoria: lo nuevo debe mantener ese coste. Saldrá en una rama `fase-4/...` desde `fase-3/ciclos`.

## Forma de trabajar acordada con el usuario

- Idioma: **español**. Respuestas claras, con tablas cuando ayuden.
- **Aprobación por fases:** proponer → el usuario aprueba → implementar. No adelantar fases.
- **Nada acoplado a TikTok:** es solo la app de prueba; la lista de restringidas es genérica.
- **Aislamiento total de los modos actuales**: no tocar las preferencias `modos` desde lo nuevo, hilo propio, fallos capturados, interruptor apagado por defecto.
- **Prioridad:** fiabilidad del contador > persistencia > bloqueo > interfaz.
- **Sin dependencias nuevas**; el motor compila sin `android.jar` (lo comprueba `build.ps1`).
- **Acciones sobre la tablet:** las pruebas por ADB (cambiar modos, abrir apps, reiniciar) están aceptadas dentro de cada fase, pero antes de instalar una versión nueva se pregunta. Siempre dejar la tablet como estaba (modo ahorro, brillo manual 235, rotación automática desactivada, ajustes de Modos como estaban; la regresión ya restaura modo y brillo).
- **Instalar:** `adb install` falla en esta tablet. Copiar con `adb push Modos.apk /sdcard/Download/Modos-<version>.apk` y pedir al usuario que lo instale desde Archivos. Después **reiniciar la tablet** (el botón del panel no se reconecta tras actualizar).
- **Commits:** en español, uno por fase en su rama, con la línea `Co-Authored-By` que indique el sistema; subir la rama al terminar la fase si el usuario lo pide.
- La tablet ya no tiene PIN; *Inicio de aplicaciones* está configurado (Modos y Modos Sonda manual con todo activado; el resto manual con todo apagado salvo Proton VPN, sin tocar).

## Pendientes del usuario (no bloquean la fase 2)

- E5 (ventana flotante y pantalla dividida) y E8 (cambio de hora) a mano, con marcadores por ADB.
- Revisar el registro de 24 h de la sonda (`adb pull /sdcard/Android/data/com.gordillo.modos.sonda/files/diag`).
- B5: capturas de los Ajustes de Modos.
- Confirmar las decisiones D2–D11 antes de la fase 3; D1 (Device Owner) tras la fase 7.

## Entorno

- Windows; JDK 17 en `%LOCALAPPDATA%\Programs\Microsoft\jdk-17.0.10.7-hotspot`; Android SDK con `build-tools 34.0.0` y `platforms/android-29`; `adb` en el PATH. No hay Python.
- Compilar: `.\build.ps1` (pruebas + APK) o `.\build.ps1 -pruebas`.
- Diagnóstico: `adb pull /sdcard/Android/data/com.gordillo.modos/files/diag`.
- Rescate: `adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.RESCATE`.
