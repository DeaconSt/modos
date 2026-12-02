package com.gordillo.modos.engine;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Eventos reales de la fase 0 (registro de la app sonda, 2026-12-02, AGS3-W09 / EMUI 10.1).
 * engine/test/datos/sonda-fase0.tsv: ts, tipo de Android, paquete, clase; las lineas "#" son los marcadores.
 * build.ps1 ejecuta las pruebas desde la raiz del repositorio.
 */
final class Datos {
    static final String TIKTOK = "com.zhiliaoapp.musically";
    private static List<EventoUso> sonda;

    private Datos() {}

    static synchronized List<EventoUso> sonda() {
        if (sonda != null) return sonda;
        try {
            List<EventoUso> r = new ArrayList<>();
            for (String l : Files.readAllLines(Paths.get("engine/test/datos/sonda-fase0.tsv"), StandardCharsets.UTF_8)) {
                if (l.isEmpty() || l.startsWith("#")) continue;
                String[] c = l.split("\t", -1);
                r.add(new EventoUso(Long.parseLong(c[0]), tipo(c[1]), c[2], "null".equals(c[3]) ? "" : c[3]));
            }
            return sonda = r;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** Misma traduccion que hace ContadorLimites con las constantes de UsageEvents.Event. */
    static EventoUso.Tipo tipo(String android) {
        switch (android) {
            case "ACTIVITY_RESUMED": return EventoUso.Tipo.RESUMED;
            case "ACTIVITY_PAUSED": return EventoUso.Tipo.PAUSED;
            case "ACTIVITY_STOPPED": return EventoUso.Tipo.STOPPED;
            case "SCREEN_NON_INTERACTIVE": return EventoUso.Tipo.PANTALLA_APAGADA;
            case "DEVICE_SHUTDOWN": return EventoUso.Tipo.APAGADO;
            case "DEVICE_STARTUP": return EventoUso.Tipo.ARRANQUE;
            default: return EventoUso.Tipo.OTRO;
        }
    }

    static EventoUso ev(long ts, EventoUso.Tipo t, String paquete, String clase) { return new EventoUso(ts, t, paquete, clase); }
}
