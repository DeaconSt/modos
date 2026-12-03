package com.gordillo.modos;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import com.gordillo.modos.engine.Instantanea;

import java.util.List;

/**
 * Bloqueo real (fase 5) con el servicio de accesibilidad.
 *
 *  - Al ver delante una app que la instantanea del contador marca como bloqueada (D19): pulsa Inicio y pone la
 *    superposicion de accesibilidad (D21), que no sufre el retraso de las actividades tras Inicio (PoC A2, A3).
 *    Si al segundo la app sigue visible (ventana flotante, pantalla dividida), repite Inicio y luego Atras (D23).
 *  - Cuando el contador bloquea una app que ya esta delante (D20), lo sabe por Bloqueo.Bloqueador.alCambiar.
 *  - Coste (D22): solo recibe cambios de ventana; sin nada bloqueado cada evento se queda en una lectura en memoria;
 *    la lista de ventanas solo se pide con alguna app bloqueada; nunca toca la base; el diagnostico solo al bloquear.
 *  - Arranque (D28): el sistema lo vincula unos 2 s tras encender; desde aqui se arranca MonitorService.
 *  - Con Funciones.BLOQUEO apagado se desactiva a si mismo (D24).
 * Todo en el hilo principal; cualquier fallo se captura.
 */
public class GuardianService extends AccessibilityService implements Bloqueo.Bloqueador {
    static final long REPETIR_MS = 1500, COMPROBAR_MS = 1000, REFRESCAR_MS = 30000;
    static final int INTENTOS = 3;

    private static volatile GuardianService instancia;

    private final Handler h = new Handler(Looper.getMainLooper());
    private Superposicion sup;
    private volatile boolean activo;
    /** Ultima app que paso a primer plano segun los eventos de ventana. */
    private String delante;
    /** App vista antes de que hubiera instantanea: se revisa al llegar la primera (D7). */
    private String pendiente;
    private String ultimoPaquete;
    private long ultimoHome;
    private int intentos;
    /**
     * La app no se pudo sacar tras los reintentos (p. ej. minimizada en pantalla dividida): la superposicion cubre
     * solo su ventana, para no dejar la tablet inservible, y se quita cuando la app desaparece de la pantalla.
     */
    private boolean confinada;

    private final SharedPreferences.OnSharedPreferenceChangeListener cambioFunciones = (sp, clave) -> {
        if (!Funciones.BLOQUEO.equals(clave) && !Funciones.LIMITES.equals(clave)) return;
        activo = Funciones.activa(this, Funciones.BLOQUEO) && Funciones.activa(this, Funciones.LIMITES);
        if (!activo) apagar("bloqueo apagado");
    };

    static boolean conectado() { return instancia != null; }

    @Override protected void onServiceConnected() {
        try {
            activo = Funciones.activa(this, Funciones.BLOQUEO) && Funciones.activa(this, Funciones.LIMITES);
            Diag.log(this, "GUARDIAN", "conectado bloqueo=" + activo + " version=" + BuildInfo.version(this));
            if (!activo) { apagar("conectado sin bloqueo"); return; }
            instancia = this;
            ControlBloqueo.guardianConectado();
            sup = new Superposicion(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, new Superposicion.Acciones() {
                @Override public void entendido() { GuardianService.this.entendido(); }
                @Override public void abrir(Intent i) { abrirDesdeBloqueo(i); }
            });
            Funciones.prefs(this).registerOnSharedPreferenceChangeListener(cambioFunciones);
            Bloqueo.escuchar(this);
            // D28: el sistema vincula la accesibilidad mucho antes que BOOT_COMPLETED
            try { startForegroundService(new Intent(this, MonitorService.class)); }
            catch (Exception e) { Diag.error(this, "GUARDIAN", "no se pudo arrancar el servicio", e); }
            alCambiar(Bloqueo.actual());
        } catch (Throwable t) {
            Diag.error(this, "GUARDIAN", "fallo al conectar", t);
        }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (!activo || e == null) return;
        try {
            int t = e.getEventType();
            if (t == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                CharSequence cs = e.getPackageName();
                if (cs == null) return;
                String p = cs.toString();
                if (ignorar(p)) return;
                delante = p;
                Instantanea i = Bloqueo.actual();
                if (i == null) { pendiente = p; return; }
                if (i.bloqueada(p)) actuar(p, "ventana", e.getEventTime());
            } else if (t == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
                Instantanea i = Bloqueo.actual();
                if (i == null || i.bloqueadas.isEmpty()) return;
                Visible v = visible(i);
                if (v != null) actuar(v.paquete, "ventanas", e.getEventTime());
                else if (confinada && sup.visible()) {
                    Diag.log(this, "BLOQUEO", sup.paquete() + " ya no esta en pantalla: superposicion quitada");
                    quitarSuperposicion();
                }
            }
        } catch (Throwable x) {
            Diag.error(this, "GUARDIAN", "fallo con un evento", x);
        }
    }

    /** Nueva instantanea del contador (hilo principal). */
    @Override public void alCambiar(Instantanea i) {
        if (!activo || sup == null) return;
        try {
            if (sup.visible()) {
                Instantanea.App a = i == null ? null : i.app(sup.paquete());
                if (a == null) {
                    Diag.log(this, "BLOQUEO", "superposicion quitada: " + sup.paquete() + " ya no esta bloqueada");
                    quitarSuperposicion();
                } else sup.mostrar(a);
            }
            if (i == null || i.bloqueadas.isEmpty()) { pendiente = null; return; }
            String p = null;
            if (pendiente != null && i.bloqueada(pendiente)) p = pendiente;
            pendiente = null;
            if (p == null && i.bloqueada(delante)) p = delante;
            if (p == null) for (String d : i.bloqueadasDelante()) { p = d; break; }
            if (p == null) p = bloqueadaVisible(i);
            if (p != null && !(sup.visible() && p.equals(sup.paquete()))) actuar(p, "contador", 0);
        } catch (Throwable x) {
            Diag.error(this, "GUARDIAN", "fallo al aplicar la instantanea", x);
        }
    }

    private void actuar(final String p, final String via, long eventoUptime) {
        Instantanea i = Bloqueo.actual();
        Instantanea.App app = i == null ? null : i.app(p);
        if (app == null) return;
        final long ahora = SystemClock.uptimeMillis();
        if (confinada && sup.visible() && p.equals(sup.paquete())) {
            // Ya se intento sacarla: solo se sigue su ventana (sin volver a pulsar Inicio en bucle)
            Visible v = visible(i);
            if (v != null) sup.ajustar(v.limites);
            sup.mostrar(app);
            return;
        }
        boolean repetido = p.equals(ultimoPaquete) && ahora - ultimoHome < REPETIR_MS;
        // En pantalla dividida Inicio solo minimiza la app: primero se deshace la division (D23)
        Visible v = repetido ? null : visible(i);
        final boolean dividida = v != null && v.dividida && performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN);
        final boolean home = !repetido && !dividida && performGlobalAction(GLOBAL_ACTION_HOME);
        if (dividida) h.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_HOME), 400);
        sup.mostrar(app);
        if (repetido) return;
        sup.ajustar(null);
        ultimoHome = ahora;
        ultimoPaquete = p;
        intentos = 0;
        final long t0 = eventoUptime > 0 ? eventoUptime : ahora;
        sup.alDibujar(() -> Diag.log(this, "BLOQUEO", p + " via=" + via + (dividida ? " dividida=deshecha" : "") + " home=" + home
                + " motivo=" + app.motivo + " ciclo=" + app.ciclo + " lat_ms=" + (SystemClock.uptimeMillis() - t0)));
        h.removeCallbacks(comprobar);
        h.postDelayed(comprobar, COMPROBAR_MS);
        h.removeCallbacks(refrescar);
        h.postDelayed(refrescar, REFRESCAR_MS);
    }

    /** Si la app bloqueada sigue visible al segundo, Inicio otra vez y despues Atras (ventana flotante, D23). */
    private final Runnable comprobar = new Runnable() {
        @Override public void run() {
            try {
                if (!activo || sup == null || !sup.visible()) return;
                Instantanea i = Bloqueo.actual();
                Visible v = i == null ? null : visible(i);
                if (v == null) return;
                String p = v.paquete;
                if (intentos >= INTENTOS) {
                    confinada = true;
                    sup.ajustar(v.limites);
                    Diag.log(GuardianService.this, "BLOQUEO", p + " sigue visible tras " + intentos
                            + " reintentos: superposicion solo sobre su ventana " + v.limites.toShortString());
                    return;
                }
                intentos++;
                int accion = v.dividida && intentos == 1 ? GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN
                        : intentos == 2 ? GLOBAL_ACTION_BACK : GLOBAL_ACTION_HOME;
                boolean ok = performGlobalAction(accion);
                if (accion == GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN) h.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_HOME), 400);
                Diag.log(GuardianService.this, "BLOQUEO", p + " sigue visible: reintento " + intentos + " "
                        + (accion == GLOBAL_ACTION_BACK ? "atras" : accion == GLOBAL_ACTION_HOME ? "home" : "dividida") + "=" + ok);
                h.postDelayed(this, COMPROBAR_MS);
            } catch (Throwable x) {
                Diag.error(GuardianService.this, "GUARDIAN", "fallo al comprobar", x);
            }
        }
    };

    /** Mantiene al dia la hora y lo que falta mientras la superposicion siga puesta. */
    private final Runnable refrescar = new Runnable() {
        @Override public void run() {
            if (sup == null || !sup.visible()) return;
            Instantanea i = Bloqueo.actual();
            Instantanea.App a = i == null ? null : i.app(sup.paquete());
            if (a != null) sup.mostrar(a);
            h.postDelayed(this, REFRESCAR_MS);
        }
    };

    /** Boton Entendido: se quita solo si la app ya no esta visible; si sigue, Inicio otra vez (D21). */
    private void entendido() {
        try {
            Instantanea i = Bloqueo.actual();
            String p = i == null ? null : bloqueadaVisible(i);
            if (p != null) { performGlobalAction(GLOBAL_ACTION_HOME); return; }
            quitarSuperposicion();
        } catch (Throwable x) {
            Diag.error(this, "GUARDIAN", "fallo en Entendido", x);
            quitarSuperposicion();
        }
    }

    /** Boton de la pantalla de bloqueo (habito o ajuste del sistema, D37): quita la superposicion y lo abre. */
    private void abrirDesdeBloqueo(Intent i) {
        try {
            Diag.log(this, "BLOQUEO", "abrir desde la pantalla de bloqueo: " + (i.getComponent() != null ? i.getComponent().getPackageName() : i.getAction()));
            quitarSuperposicion();
            startActivity(i);
        } catch (Throwable x) {
            Diag.error(this, "GUARDIAN", "no se pudo abrir " + i, x);
        }
    }

    /** Ventana en pantalla de una app bloqueada. */
    private static final class Visible {
        final String paquete;
        final Rect limites;
        /** Hay divisor de pantalla dividida en pantalla. */
        final boolean dividida;

        Visible(String paquete, Rect limites, boolean dividida) {
            this.paquete = paquete;
            this.limites = limites;
            this.dividida = dividida;
        }
    }

    /** Primera app bloqueada que tiene una ventana de aplicacion en pantalla (tambien flotante o dividida), o null. */
    private Visible visible(Instantanea i) {
        List<AccessibilityWindowInfo> ws = getWindows();
        if (ws == null) return null;
        boolean divisor = false;
        for (AccessibilityWindowInfo w : ws) if (w.getType() == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER) divisor = true;
        for (AccessibilityWindowInfo w : ws) {
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo r = w.getRoot();
            if (r == null) continue;
            CharSequence p = r.getPackageName();
            r.recycle();
            if (p != null && i.bloqueada(p.toString())) {
                Rect b = new Rect();
                w.getBoundsInScreen(b);
                return new Visible(p.toString(), b, divisor);
            }
        }
        return null;
    }

    private String bloqueadaVisible(Instantanea i) {
        Visible v = visible(i);
        return v == null ? null : v.paquete;
    }

    private boolean ignorar(String p) { return p.equals(getPackageName()) || p.equals("com.android.systemui"); }

    private void quitarSuperposicion() {
        confinada = false;
        h.removeCallbacks(comprobar);
        h.removeCallbacks(refrescar);
        if (sup != null) sup.quitar();
    }

    /** Se desactiva (D24): la accesibilidad de Modos solo esta encendida con el bloqueo. */
    private void apagar(String porque) {
        activo = false;
        quitarSuperposicion();
        Bloqueo.dejar(this);
        Diag.log(this, "GUARDIAN", "se desactiva: " + porque);
        try { disableSelf(); } catch (Exception e) { Diag.error(this, "GUARDIAN", "disableSelf", e); }
    }

    @Override public void onInterrupt() {}

    @Override public boolean onUnbind(Intent i) {
        limpiar("onUnbind");
        return super.onUnbind(i);
    }

    @Override public void onDestroy() {
        limpiar("onDestroy");
        super.onDestroy();
    }

    private void limpiar(String que) {
        boolean era = instancia == this;
        if (era) instancia = null;
        activo = false;
        try { Funciones.prefs(this).unregisterOnSharedPreferenceChangeListener(cambioFunciones); } catch (Exception ignored) {}
        Bloqueo.dejar(this);
        quitarSuperposicion();
        h.removeCallbacksAndMessages(null);
        Diag.log(this, "GUARDIAN", que);
        if (era) ControlBloqueo.guardianDesconectado();
    }
}
