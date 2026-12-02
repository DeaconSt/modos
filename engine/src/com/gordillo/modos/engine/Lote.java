package com.gordillo.modos.engine;

/**
 * Aplica un lote de eventos consultados desde el cursor: descarta los ya procesados, avanza el cursor,
 * alimenta el reconstructor y al final cierra las pausas vencidas en el instante de la consulta.
 * Quien llama guarda despues, en una sola transaccion, las sesiones cerradas, las abiertas y el cursor.
 */
public final class Lote {
    private Lote() {}

    /** @param eventos en orden de ts, consultados en [cursor.ts(), ahora). Devuelve cuantos eran nuevos. */
    public static int aplicar(Cursor cursor, ReconstructorSesiones r, Iterable<EventoUso> eventos, long ahora) {
        int n = 0;
        for (EventoUso e : eventos) {
            if (!cursor.nuevo(e)) continue;
            cursor.avanzar(e);
            r.procesar(e);
            n++;
        }
        r.finalizar(Math.max(ahora, cursor.ts()));
        return n;
    }
}
