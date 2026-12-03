package com.gordillo.modos;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * Pantalla tecnica de solo lectura del sistema de limites (fases 3 a 5; en la fase 6 pasa a "Detalles tecnicos"): ciclos, consumo, tiempo restante, espera,
 * progreso de los habitos y
 * ultimas transiciones. La interfaz definitiva llega en la fase 6. Se abre desde los avisos o por ADB:
 *   adb shell am start -n com.gordillo.modos/.DetallesLimitesActivity
 * Lee limites.db en un hilo aparte cada 2 s; no escribe nada.
 */
public class DetallesLimitesActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView texto;
    private volatile boolean visible;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Ui.BG_TOP);
        int p = Ui.dp(this, 16);
        col.setPadding(p, p, p, p);
        TextView titulo = new TextView(this);
        titulo.setText("Detalles tecnicos de los limites");
        titulo.setTextColor(Ui.TEXT);
        titulo.setTextSize(18);
        titulo.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(titulo);
        texto = new TextView(this);
        texto.setTextColor(Ui.TEXT_2);
        texto.setTextSize(12);
        texto.setTypeface(Typeface.MONOSPACE);
        texto.setTextIsSelectable(true);
        texto.setPadding(0, p, 0, 0);
        ScrollView sv = new ScrollView(this);
        sv.addView(texto);
        col.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(col);
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        refrescar();
    }

    @Override protected void onPause() {
        visible = false;
        h.removeCallbacksAndMessages(null);
        super.onPause();
    }

    private void refrescar() {
        new Thread(() -> {
            String t;
            try {
                StringBuilder sb = new StringBuilder(Funciones.estado(this)).append("\n\n");
                for (String l : ControlLimites.estado(this)) sb.append(l.replace(" ", "\n  ").replaceFirst("\n  ", " ")).append("\n\n");
                List<String> tr = ControlLimites.transiciones(this, 15);
                if (!tr.isEmpty()) sb.append("Ultimas transiciones:\n");
                for (String l : tr) sb.append("  ").append(l).append('\n');
                t = sb.toString();
            } catch (Exception e) {
                t = "No se pudo leer limites.db: " + e;
            }
            final String fin = t;
            h.post(() -> {
                texto.setText(fin);
                if (visible) h.postDelayed(this::refrescar, 2000);
            });
        }, "limites-ui").start();
    }
}
