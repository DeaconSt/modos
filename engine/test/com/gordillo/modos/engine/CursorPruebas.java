package com.gordillo.modos.engine;

import static com.gordillo.modos.engine.Datos.ev;
import static com.gordillo.modos.engine.Ejecutor.cierto;
import static com.gordillo.modos.engine.Ejecutor.igual;
import static com.gordillo.modos.engine.EventoUso.Tipo.*;

public final class CursorPruebas {
    public static void pruebaDescartaElBorde() {
        Cursor c = new Cursor(0, null);
        EventoUso a = ev(100, PAUSED, "p", "A"), b = ev(100, RESUMED, "p", "B");
        c.avanzar(a);
        igual(100L, c.ts());
        cierto(!c.nuevo(a), "el mismo evento en el borde ya esta procesado");
        cierto(c.nuevo(b), "otro evento en el mismo instante es nuevo");
        cierto(!c.nuevo(ev(99, RESUMED, "p", "A")), "anterior al cursor");
        c.avanzar(b);
        igual(2, c.borde().size());
        c.avanzar(ev(101, STOPPED, "p", "A"));
        igual(1, c.borde().size());   // al avanzar el instante el borde se reinicia
    }

    public static void pruebaGuardarYCargar() {
        Cursor c = new Cursor(0, null);
        c.avanzar(ev(5, PAUSED, "p", "A"));
        c.avanzar(ev(5, RESUMED, "p", "B"));
        Cursor d = Cursor.desde(c.ts(), c.bordeTexto());
        igual(5L, d.ts());
        igual(c.borde(), d.borde());
        cierto(!d.nuevo(ev(5, RESUMED, "p", "B")), "el borde sobrevive al guardado");
        igual(0, Cursor.desde(7, "").borde().size());
        igual(0, Cursor.desde(7, null).borde().size());
    }

    public static void pruebaLoteNoDuplicaAlReconsultar() {
        Cursor c = new Cursor(0, null);
        java.util.Map<String, Long> m = new java.util.HashMap<>();
        m.put("p", 0L);
        ReconstructorSesiones r = new ReconstructorSesiones(m, ReconstructorSesiones.SIN_PAUSA, null);
        java.util.List<EventoUso> l = java.util.Arrays.asList(ev(0, RESUMED, "p", "A"), ev(1000, PAUSED, "p", "A"));
        igual(2, Lote.aplicar(c, r, l, 5000));
        igual(0, Lote.aplicar(c, r, l.subList(1, 2), 6000));   // la consulta siguiente vuelve a traer el borde
        igual(1, r.tomarCerradas().size());
    }
}
