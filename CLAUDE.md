# Modos

Antes de trabajar en este repositorio lee [docs/BRIEF_BACKEND.md](docs/BRIEF_BACKEND.md); indica el estado, la fase en curso y el orden de lectura del resto de `docs/`.

Reglas fijas:
- Responder en español.
- Android nativo en Java, sin Gradle y sin dependencias nuevas; el motor (`engine/`) es Java puro y compila sin `android.jar`.
- Trabajar por fases aprobadas por el usuario (docs/IMPLEMENTATION_PLAN.md); no adelantar fases.
- No acoplar nada a TikTok: la lista de apps restringidas es genérica.
- Lo nuevo no puede alterar los modos actuales (preferencias `modos`, `Modes`, `ModeTile`, superposición).
- Preguntar antes de instalar una versión nueva en la tablet; instalar desde Descargas (no `adb install`) y reiniciar después.
