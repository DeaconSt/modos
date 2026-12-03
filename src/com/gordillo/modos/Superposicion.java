package com.gordillo.modos;

import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.gordillo.modos.engine.Formato;
import com.gordillo.modos.engine.Instantanea;

import java.util.Map;

/**
 * Pantalla de bloqueo que se pone encima de todo (D21; contenido definitivo en la fase 6, D37). La usan
 * GuardianService (TYPE_ACCESSIBILITY_OVERLAY, que no sufre el retraso de 5 s de las actividades tras pulsar Inicio)
 * y el respaldo sin accesibilidad (TYPE_APPLICATION_OVERLAY, D26). Solo en el hilo principal.
 * Muestra la hora de fin con una cuenta atras (se refresca cada segundo solo mientras esta puesta), el progreso de
 * cada regla con un boton para abrir el habito, y «Entendido». Cuando se muestra lo decide quien la usa.
 */
final class Superposicion {
    /** Lo que hace quien la usa al pulsar los botones. */
    interface Acciones {
        void entendido();
        /** Abrir una app de habito o un ajuste del sistema: quien la usa quita la superposicion y lo abre. */
        void abrir(Intent i);
    }

    private static final long TIC_MS = 1000;
    private final Context c;
    private final int tipo;
    private final Acciones acciones;
    private final Handler h = new Handler(Looper.getMainLooper());
    private FrameLayout vista;
    private LinearLayout contenido;
    private WindowManager.LayoutParams lp;
    private TextView cuenta;
    private String paquete, firma;
    private Instantanea.App app;
    private final Runnable tic = this::tic;

    Superposicion(Context c, int tipoVentana, Acciones acciones) {
        this.c = c;
        this.tipo = tipoVentana;
        this.acciones = acciones;
    }

    boolean visible() { return vista != null; }

    String paquete() { return paquete; }

    /** Muestra (o actualiza) la superposicion de la app. Devuelve false si no se pudo anadir la ventana. */
    boolean mostrar(Instantanea.App a) {
        paquete = a.paquete;
        app = a;
        if (vista == null && !crear()) return false;
        String f = a.paquete + a.motivo + a.ciclo + a.finEsperaElapsed + a.reglas + a.progreso + a.limiteMs;
        if (!f.equals(firma)) { firma = f; rellenar(); }
        h.removeCallbacks(tic);
        tic();
        return true;
    }

    void quitar() {
        h.removeCallbacks(tic);
        if (vista == null) return;
        try { c.getSystemService(WindowManager.class).removeView(vista); } catch (Exception ignored) {}
        vista = null;
        contenido = null;
        cuenta = null;
        lp = null;
        paquete = null;
        app = null;
        firma = null;
    }

    /**
     * Pantalla completa (null) o solo el rectangulo dado (la ventana de la app bloqueada que no se pudo sacar, p. ej.
     * minimizada en pantalla dividida): asi la superposicion nunca deja la tablet inservible.
     */
    void ajustar(android.graphics.Rect r) {
        if (vista == null || lp == null) return;
        if (r == null) {
            lp.gravity = Gravity.NO_GRAVITY;
            lp.x = 0; lp.y = 0;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.MATCH_PARENT;
        } else {
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            lp.x = r.left; lp.y = r.top;
            lp.width = Math.max(1, r.width());
            lp.height = Math.max(1, r.height());
        }
        try { c.getSystemService(WindowManager.class).updateViewLayout(vista, lp); }
        catch (Exception e) { Diag.error(c, "BLOQUEO", "no se pudo ajustar la superposicion", e); }
    }

    /** Ejecuta r cuando la vista se haya dibujado (para medir la latencia). */
    void alDibujar(Runnable r) { if (vista != null) vista.post(r); }

    private boolean crear() {
        FrameLayout f = new FrameLayout(c);
        f.setBackgroundColor(0xF70E0D1A);
        ScrollView sv = new ScrollView(c);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        contenido = new LinearLayout(c);
        contenido.setOrientation(LinearLayout.VERTICAL);
        contenido.setGravity(Gravity.CENTER);
        int p = dp(28);
        contenido.setPadding(p, p, p, p);
        sv.addView(contenido, new FrameLayout.LayoutParams(-1, -1));
        f.addView(sv, new FrameLayout.LayoutParams(dp(520), -1, Gravity.CENTER_HORIZONTAL));
        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, tipo,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        try {
            c.getSystemService(WindowManager.class).addView(f, lp);
            vista = f;
            return true;
        } catch (Exception e) {
            Diag.error(c, "BLOQUEO", "no se pudo mostrar la superposicion", e);
            contenido = null;
            return false;
        }
    }

    private void rellenar() {
        contenido.removeAllViews();
        cuenta = null;
        Instantanea.App a = app;
        contenido.addView(LimitesUi.imagen(c, a.paquete, 72));
        String nombre = ContadorLimites.nombre(c, a.paquete);
        texto(nombre + " está bloqueada", 26, Ui.TEXT, true, 18);

        if (a.motivo == Instantanea.Motivo.SIN_USO) {
            texto("Modos no tiene acceso a los datos de uso, así que no puede saber cuánto la has usado. "
                    + "Las apps restringidas quedan bloqueadas hasta que se conceda.", 16, Ui.TEXT_2, false, 12);
            boton("Conceder acceso", true, v -> acciones.abrir(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
            boton("Entendido", false, v -> acciones.entendido());
            return;
        }

        texto("Has usado tu límite de " + Formato.duracion(a.limiteMs) + ".", 16, Ui.TEXT_2, false, 8);
        cuenta = texto("", 52, Ui.TEXT, true, 20);
        texto("Vuelve a estar disponible a las " + LimitesUi.hora(fin(a)), 15, Ui.TEXT_2, false, 2);

        if (!a.reglas.isEmpty()) {
            LinearLayout card = new LinearLayout(c);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(18), dp(14), dp(18), dp(16));
            card.setBackground(Ui.superficie(c, Ui.SURFACE, 22, true));
            card.addView(Ui.texto(c, "O antes, si completas " + (a.reglas.size() == 1 ? "este hábito" : "estos hábitos") + ":", 14, Ui.TEXT_2, true));
            for (Map.Entry<String, Long> r : a.reglas.entrySet()) {
                long hecho = Math.min(a.progreso(r.getKey()), r.getValue());
                boolean ok = hecho >= r.getValue();
                LinearLayout fila = new LinearLayout(c);
                fila.setGravity(Gravity.CENTER_VERTICAL);
                fila.setPadding(0, dp(12), 0, 0);
                fila.addView(LimitesUi.imagen(c, r.getKey(), 32));
                LinearLayout col = new LinearLayout(c);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding(dp(12), 0, dp(12), 0);
                col.addView(Ui.texto(c, ContadorLimites.nombre(c, r.getKey()) + (ok ? "  ✓" : ""), 15, ok ? LimitesUi.OK : Ui.TEXT, true));
                col.addView(Ui.texto(c, Formato.usado(hecho) + " de " + Formato.duracion(r.getValue()), 12, Ui.TEXT_2, false));
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, dp(6));
                bl.topMargin = dp(6);
                col.addView(LimitesUi.barra(c, Formato.fraccion(hecho, r.getValue()), ok ? LimitesUi.OK : LimitesUi.ACENTO), bl);
                fila.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
                Intent abrir = LimitesUi.abrir(c, r.getKey());
                if (!ok && abrir != null) {
                    TextView b = LimitesUi.boton(c, "Abrir", LimitesUi.ACENTO, false, v -> acciones.abrir(abrir));
                    b.setPadding(dp(16), dp(10), dp(16), dp(10));
                    fila.addView(b);
                }
                card.addView(fila);
            }
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
            cl.topMargin = dp(24);
            contenido.addView(card, cl);
        }
        boton("Entendido", true, v -> acciones.entendido());
    }

    /** Refresca la cuenta atras cada segundo mientras se ve; el desbloqueo lo decide el contador. */
    private void tic() {
        if (vista == null || app == null || cuenta == null) return;
        cuenta.setText(Formato.cuentaAtras(app.esperaRestante(SystemClock.elapsedRealtime())));
        h.postDelayed(tic, TIC_MS);
    }

    private static long fin(Instantanea.App a) {
        return System.currentTimeMillis() + Math.max(0, a.esperaRestante(SystemClock.elapsedRealtime()));
    }

    private TextView texto(String s, float sp, int color, boolean negrita, int arriba) {
        TextView t = Ui.texto(c, s, sp, color, negrita);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = dp(arriba);
        contenido.addView(t, l);
        return t;
    }

    private void boton(String s, boolean primario, View.OnClickListener cl) {
        TextView b = LimitesUi.boton(c, s, LimitesUi.ACENTO, primario, cl);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(240), -2);
        l.topMargin = dp(primario ? 28 : 12);
        l.gravity = Gravity.CENTER_HORIZONTAL;
        contenido.addView(b, l);
    }

    private int dp(float v) { return Ui.dp(c, v); }
}
