package com.gordillo.modos;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gordillo.modos.engine.Formato;

/**
 * Tarjeta «Límites de uso» de la pantalla principal (fase 6, D31). Solo lee (en un hilo aparte) y solo mientras la
 * pantalla principal esta visible: empezar() en onResume, parar() en onPause. Un fallo aqui no afecta a los modos.
 */
final class TarjetaLimites extends LinearLayout {
    private static final long REFRESCO_MS = 5000;
    private static final int MAX_APPS = 4;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final TextView subtitulo;
    private final LinearLayout lista;
    private boolean visible;
    private String ultima = "";

    TarjetaLimites(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setPadding(dp(18), dp(18), dp(18), dp(18));
        setBackground(Ui.superficie(c, Ui.SURFACE, 22, true));
        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout ic = new FrameLayout(c);
        ic.setBackground(Ui.circulo((LimitesUi.ACENTO & 0x00FFFFFF) | 0x26000000));
        ImageView iv = new ImageView(c);
        iv.setImageResource(R.drawable.ic_timer);
        iv.setColorFilter(LimitesUi.ACENTO);
        ic.addView(iv, new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER));
        head.addView(ic, new LayoutParams(dp(56), dp(56)));
        LinearLayout tx = new LinearLayout(c);
        tx.setOrientation(VERTICAL);
        tx.setPadding(dp(16), 0, dp(8), 0);
        tx.addView(Ui.texto(c, "Límites de uso", 20, Ui.TEXT, true));
        subtitulo = Ui.texto(c, "", 13, Ui.TEXT_2, false);
        subtitulo.setPadding(0, dp(2), 0, 0);
        tx.addView(subtitulo);
        head.addView(tx, new LayoutParams(0, -2, 1));
        head.addView(Ui.texto(c, "›", 26, Ui.TEXT_3, false));
        addView(head);
        lista = new LinearLayout(c);
        lista.setOrientation(VERTICAL);
        addView(lista);
        setOnClickListener(v -> c.startActivity(new Intent(c, LimitesActivity.class)));
        Ui.pulsable(this);
    }

    void empezar() { visible = true; ultima = ""; refrescar(); }

    void parar() { visible = false; h.removeCallbacksAndMessages(null); }

    private void refrescar() {
        final Context c = getContext().getApplicationContext();
        new Thread(() -> {
            boolean limites = Funciones.activa(c, Funciones.LIMITES), bloqueo = Funciones.activa(c, Funciones.BLOQUEO);
            ControlLimites.Vista v = null;
            if (limites) {
                try { v = ControlLimites.vista(c); }
                catch (Throwable t) { Diag.error(c, "UI", "tarjeta de limites: no se pudo leer", t); }
            }
            final ControlLimites.Vista fin = v;
            h.post(() -> {
                if (!visible) return;
                try { pintar(limites, bloqueo, fin); }
                catch (Throwable t) { Diag.error(c, "UI", "tarjeta de limites: no se pudo pintar", t); }
                h.postDelayed(this::refrescar, REFRESCO_MS);
            });
        }, "limites-tarjeta").start();
    }

    private void pintar(boolean limites, boolean bloqueo, ControlLimites.Vista v) {
        StringBuilder firma = new StringBuilder().append(limites).append(bloqueo);
        if (v != null) for (ControlLimites.VistaApp a : v.apps)
            firma.append(a.paquete).append(LimitesUi.estado(a)).append(a.consumo / 30_000);
        if (firma.toString().equals(ultima)) return;
        ultima = firma.toString();
        lista.removeAllViews();
        if (!limites) { subtitulo.setText("Desactivados · toca para activarlos"); return; }
        if (v == null || v.apps.isEmpty()) { subtitulo.setText("Sin apps restringidas · toca para añadir"); return; }
        int bloq = 0;
        for (ControlLimites.VistaApp a : v.apps) if (a.bloqueada || a.sinUso) bloq++;
        subtitulo.setText(v.apps.size() + (v.apps.size() == 1 ? " app" : " apps")
                + (bloq > 0 ? " · " + bloq + (bloq == 1 ? " bloqueada" : " bloqueadas") : "")
                + (bloqueo ? "" : " · bloqueo simulado"));
        int n = 0;
        for (ControlLimites.VistaApp a : v.apps) {
            if (n++ == MAX_APPS) break;
            LinearLayout fila = new LinearLayout(getContext());
            fila.setGravity(Gravity.CENTER_VERTICAL);
            fila.setPadding(0, dp(12), 0, 0);
            fila.addView(LimitesUi.imagen(getContext(), a.paquete, 28));
            LinearLayout col = new LinearLayout(getContext());
            col.setOrientation(VERTICAL);
            col.setPadding(dp(12), 0, 0, 0);
            LinearLayout linea = new LinearLayout(getContext());
            linea.addView(Ui.texto(getContext(), ContadorLimites.nombre(getContext(), a.paquete), 14, Ui.TEXT, true), new LayoutParams(0, -2, 1));
            boolean roja = a.bloqueada || a.sinUso;
            String der = a.bloqueada ? "hasta las " + LimitesUi.hora(a.finWall)
                    : a.sinUso ? "sin acceso a uso"
                    : Formato.usado(a.consumo) + " / " + Formato.duracion(a.limite);
            linea.addView(Ui.texto(getContext(), der, 13, roja ? LimitesUi.BLOQ : Ui.TEXT_2, roja));
            col.addView(linea);
            LayoutParams bl = new LayoutParams(-1, dp(6));
            bl.topMargin = dp(6);
            float f = roja ? 1f : Formato.fraccion(a.consumo, a.limite);
            col.addView(LimitesUi.barra(getContext(), f, LimitesUi.colorConsumo(a)), bl);
            fila.addView(col, new LayoutParams(0, -2, 1));
            lista.addView(fila);
        }
        if (v.apps.size() > MAX_APPS) {
            TextView mas = Ui.texto(getContext(), "y " + (v.apps.size() - MAX_APPS) + " más", 13, Ui.TEXT_3, false);
            mas.setPadding(dp(40), dp(10), 0, 0);
            lista.addView(mas);
        }
    }

    private int dp(float v) { return Ui.dp(getContext(), v); }
}
