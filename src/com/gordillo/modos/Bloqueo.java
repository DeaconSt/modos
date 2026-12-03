package com.gordillo.modos;

import android.os.Handler;
import android.os.Looper;

import com.gordillo.modos.engine.Instantanea;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Punto de encuentro entre el contador y los bloqueadores (D19). El contador (hilo "limites") publica una
 * Instantanea que no cambia; los bloqueadores (GuardianService y el respaldo de ControlBloqueo) la leen sin cerrojo
 * y sin tocar la base, y reciben el aviso del cambio en el hilo principal.
 *
 * null significa que el contador aun no ha cargado su estado: un bloqueador que ve entonces una app no puede saber
 * si esta bloqueada y la vuelve a mirar en cuanto llega la primera instantanea (D7).
 */
final class Bloqueo {
    /** Un bloqueador (interfaz para poder anadir Device Owner, D1). Se llama en el hilo principal. */
    interface Bloqueador { void alCambiar(Instantanea i); }

    private static volatile Instantanea actual;
    private static final CopyOnWriteArrayList<Bloqueador> oyentes = new CopyOnWriteArrayList<>();
    private static final Handler principal = new Handler(Looper.getMainLooper());

    private Bloqueo() {}

    static Instantanea actual() { return actual; }

    /** Publica si cambio (o si es la primera). Desde cualquier hilo; avisa en el principal. */
    static void publicar(final Instantanea i) {
        Instantanea antes = actual;
        if (i == null ? antes == null : i.equals(antes)) return;
        actual = i;
        principal.post(new Runnable() {
            @Override public void run() {
                for (Bloqueador b : oyentes) {
                    try { b.alCambiar(i); } catch (Throwable t) { android.util.Log.w(Modes.TAG, "bloqueador", t); }
                }
            }
        });
    }

    static void escuchar(Bloqueador b) { if (!oyentes.contains(b)) oyentes.add(b); }

    static void dejar(Bloqueador b) { oyentes.remove(b); }
}
