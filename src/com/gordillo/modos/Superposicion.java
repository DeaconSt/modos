package com.gordillo.modos;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gordillo.modos.engine.Instantanea;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

/**
 * Pantalla de bloqueo que se pone encima de todo (D21). La usan GuardianService (TYPE_ACCESSIBILITY_OVERLAY, que no
 * sufre el retraso de 5 s de las actividades tras pulsar Inicio) y el respaldo sin accesibilidad
 * (TYPE_APPLICATION_OVERLAY, D26). Solo en el hilo principal. La interfaz definitiva llega en la fase 6.
 */
final class Superposicion {
    private final Context c;
    private final int tipo;
    private final Runnable alEntendido;
    private LinearLayout vista;
    private WindowManager.LayoutParams lp;
    private TextView titulo, cuando, reglas;
    private String paquete;

    Superposicion(Context c, int tipoVentana, Runnable alEntendido) {
        this.c = c;
        this.tipo = tipoVentana;
        this.alEntendido = alEntendido;
    }

    boolean visible() { return vista != null; }

    String paquete() { return paquete; }

    /** Muestra (o actualiza) la superposicion de la app. Devuelve false si no se pudo anadir la ventana. */
    boolean mostrar(Instantanea.App app) {
        paquete = app.paquete;
        if (vista == null && !crear()) return false;
        rellenar(app);
        return true;
    }

    void quitar() {
        if (vista == null) return;
        try { c.getSystemService(WindowManager.class).removeView(vista); } catch (Exception ignored) {}
        vista = null;
        lp = null;
        paquete = null;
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
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setBackgroundColor(0xF20E0D1A);
        int p = Ui.dp(c, 32);
        l.setPadding(p, p, p, p);
        titulo = texto(l, 26, 0xFFF4F3FF, true);
        cuando = texto(l, 18, 0xFFB8B5D6, false);
        reglas = texto(l, 16, 0xFFB8B5D6, false);
        Button b = new Button(c);
        b.setText("Entendido");
        b.setAllCaps(false);
        b.setTextColor(0xFF0E0D1A);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFFF4F3FF);
        g.setCornerRadius(Ui.dp(c, 24));
        b.setBackground(g);
        b.setOnClickListener(v -> alEntendido.run());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(Ui.dp(c, 200), Ui.dp(c, 48));
        bp.topMargin = Ui.dp(c, 32);
        l.addView(b, bp);
        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, tipo,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        try {
            c.getSystemService(WindowManager.class).addView(l, lp);
            vista = l;
            return true;
        } catch (Exception e) {
            Diag.error(c, "BLOQUEO", "no se pudo mostrar la superposicion", e);
            return false;
        }
    }

    private TextView texto(LinearLayout l, float sp, int color, boolean negrita) {
        TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        if (negrita) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(c, 12);
        l.addView(t, lp);
        return t;
    }

    private void rellenar(Instantanea.App app) {
        String nombre = ContadorLimites.nombre(c, app.paquete);
        titulo.setText(nombre + " está bloqueada");
        if (app.motivo == Instantanea.Motivo.SIN_USO) {
            cuando.setText("Modos no tiene acceso a los datos de uso.\nLas apps restringidas quedan bloqueadas hasta que se restablezca.");
            reglas.setVisibility(View.GONE);
            return;
        }
        long resta = app.esperaRestante(SystemClock.elapsedRealtime());
        long fin = System.currentTimeMillis() + Math.max(0, resta);
        cuando.setText("Has usado tu límite de " + ContadorLimites.minutos(app.limiteMs) + ".\nVuelve a estar disponible a las "
                + new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(fin)) + " (en " + duracion(resta) + ")");
        if (app.reglas.isEmpty()) { reglas.setVisibility(View.GONE); return; }
        StringBuilder sb = new StringBuilder("O antes, si completas:");
        for (Map.Entry<String, Long> r : app.reglas.entrySet()) {
            long hecho = Math.min(app.progreso(r.getKey()), r.getValue());
            sb.append("\n").append(ContadorLimites.nombre(c, r.getKey())).append("  ")
                    .append(duracion(hecho)).append(" / ").append(duracion(r.getValue()))
                    .append(hecho >= r.getValue() ? "  ✓" : "");
        }
        reglas.setText(sb);
        reglas.setVisibility(View.VISIBLE);
    }

    static String duracion(long ms) {
        if (ms < 60000) return ((ms + 999) / 1000) + " s";
        long min = (ms + 59999) / 60000;
        return min < 60 ? min + " min" : (min / 60) + " h " + (min % 60) + " min";
    }
}
