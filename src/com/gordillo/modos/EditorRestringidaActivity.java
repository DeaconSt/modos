package com.gordillo.modos;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.gordillo.modos.engine.Configuracion;
import com.gordillo.modos.engine.Formato;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Alta o edicion de una app restringida (fase 6, D33/D34): limite, espera y objetivo por habito. Sin el extra
 * "paquete" empieza eligiendo la app. Guarda con ControlLimites.restringirUi, que valida (rangos, protegidas, D4,
 * R-ADI-1/3); los cambios de una app ya en marcha valen desde su proximo ciclo.
 */
public class EditorRestringidaActivity extends Activity {
    private static final long MIN = 60_000, H = 60 * MIN;
    private static final long[] LIMITES = {15 * MIN, 25 * MIN, 40 * MIN, 60 * MIN};
    private static final long[] ESPERAS = {H, 2 * H, 3 * H, 4 * H};
    private static final long[] OBJETIVOS = {10 * MIN, 15 * MIN, 30 * MIN, 60 * MIN};

    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout root;
    private String paquete;
    private boolean nueva, bloqueada;
    private long limite = 25 * MIN, espera = 2 * H;
    private final Map<String, Long> reglas = new LinkedHashMap<>();
    private final Map<String, Long> quitadas = new LinkedHashMap<>();   // objetivos de los habitos apagados en esta edicion
    private ControlLimites.Vista vista;
    private TextView error;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.ventana(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(28), dp(20), dp(32));
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(root);
        setContentView(sv);
        paquete = getIntent().getStringExtra("paquete");
        nueva = paquete == null;
        new Thread(() -> {
            ControlLimites.Vista v;
            try { v = ControlLimites.vista(this); } catch (Exception e) { v = null; }
            final ControlLimites.Vista fin = v;
            h.post(() -> cargado(fin));
        }, "limites-editor").start();
    }

    private void cargado(ControlLimites.Vista v) {
        if (isFinishing()) return;
        if (v == null) { Toast.makeText(this, "No se pudo leer la configuración", Toast.LENGTH_SHORT).show(); finish(); return; }
        vista = v;
        if (nueva) {
            Set<String> excluir = new HashSet<>(Reparacion.protegidas(this));   // D27
            for (ControlLimites.VistaApp a : v.apps) excluir.add(a.paquete);
            excluir.addAll(v.habitos);                                          // R-ADI-3
            LimitesUi.elegirApp(this, "Elige la app que quieres limitar", excluir, p -> { paquete = p; pintar(); });
            // Si se cancela el selector sin elegir, se cierra el editor
            h.postDelayed(this::cerrarSiNoHayApp, 400);
            return;
        }
        for (ControlLimites.VistaApp a : v.apps) if (a.paquete.equals(paquete)) {
            limite = a.deseada.limiteMs;
            espera = a.deseada.esperaMs;
            reglas.putAll(a.deseada.reglas);
            bloqueada = a.bloqueada;
        }
        pintar();
    }

    private void cerrarSiNoHayApp() {
        if (paquete != null || isFinishing()) return;
        if (!hasWindowFocus()) { h.postDelayed(this::cerrarSiNoHayApp, 400); return; }   // el selector sigue abierto
        finish();
    }

    private void pintar() {
        root.removeAllViews();
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(LimitesUi.imagen(this, paquete, 52));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(16), 0, 0, 0);
        tx.addView(Ui.texto(this, nueva ? "Nueva app restringida" : "App restringida", 14, Ui.TEXT_2, false));
        tx.addView(Ui.texto(this, ContadorLimites.nombre(this, paquete), 26, Ui.TEXT, true));
        head.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(head, lp(dp(20)));

        if (bloqueada)
            nota("Está bloqueada. Los cambios valen desde el próximo ciclo, y mientras dure el bloqueo no se pueden quitar hábitos ni bajar sus objetivos.", LimitesUi.AVISO);
        else if (!nueva)
            nota("Los cambios valen desde el próximo ciclo; el actual sigue con su configuración.", Ui.TEXT_2);
        else
            nota("Empieza a contar desde ahora: el uso de antes no cuenta.", Ui.TEXT_2);

        LinearLayout c1 = tarjeta("Tiempo de uso", "Cuánto puedes usarla antes de que se bloquee");
        valores(c1, LIMITES, limite, Configuracion.LIMITE_MAX, "Tiempo de uso", v -> { limite = v; pintar(); });
        LinearLayout c2 = tarjeta("Espera", "Cuánto dura el bloqueo");
        valores(c2, ESPERAS, espera, Configuracion.ESPERA_MAX, "Espera", v -> { espera = v; pintar(); });

        LinearLayout c3 = tarjeta("Desbloquear antes con hábitos", "Si usas estas apps durante el bloqueo el tiempo indicado, se desbloquea antes");
        if (vista.habitos.isEmpty())
            texto(c3, "Aún no hay hábitos. Añádelos en la pantalla de límites.", Ui.TEXT_3);
        for (String hab : vista.habitos) filaRegla(c3, hab);

        error = Ui.texto(this, "", 14, LimitesUi.BLOQ, true);
        error.setPadding(dp(4), 0, dp(4), dp(12));
        root.addView(error, lp(0));
        root.addView(LimitesUi.boton(this, nueva ? "Añadir" : "Guardar", LimitesUi.ACENTO, true, v -> guardar()), lp(dp(12)));
        if (!nueva)
            root.addView(LimitesUi.boton(this, "Quitar de la lista", LimitesUi.BLOQ, false, v -> confirmarQuitar()), lp(0));
    }

    private void valores(LinearLayout card, long[] rapidos, long actual, long max, String titulo, LimitesUi.AlDuracion cb) {
        LinearLayout fila = new LinearLayout(this);
        fila.setPadding(0, dp(12), 0, dp(4));
        boolean propio = true;
        for (long v : rapidos) {
            boolean marcado = v == actual;
            propio &= !marcado;
            fila.addView(LimitesUi.chip(this, Formato.duracion(v), marcado, x -> cb.elegida(v)), LimitesUi.margen(this, 8, 8));
        }
        fila.addView(LimitesUi.chip(this, propio ? Formato.duracion(actual) : "Otro…", propio,
                x -> LimitesUi.elegirDuracion(this, titulo, actual, max, cb)), LimitesUi.margen(this, 0, 8));
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(fila);
        card.addView(hs);
    }

    private void filaRegla(LinearLayout card, String hab) {
        boolean on = reglas.containsKey(hab);
        LinearLayout fila = new LinearLayout(this);
        fila.setGravity(Gravity.CENTER_VERTICAL);
        fila.setPadding(0, dp(10), 0, dp(4));
        fila.addView(LimitesUi.imagen(this, hab, 32));
        TextView t = Ui.texto(this, ContadorLimites.nombre(this, hab), 16, Ui.TEXT, false);
        t.setPadding(dp(12), 0, 0, 0);
        fila.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        Switch s = new Switch(this);
        Ui.tintar(s, LimitesUi.ACENTO);
        s.setChecked(on);
        s.setOnCheckedChangeListener((v, x) -> {
            // Al volver a encender un habito se recupera el objetivo que tenia (si no, 15 min)
            if (x) { Long antes = quitadas.remove(hab); reglas.put(hab, antes != null ? antes : 15 * MIN); }
            else { Long antes = reglas.remove(hab); if (antes != null) quitadas.put(hab, antes); }
            pintar();
        });
        fila.addView(s);
        card.addView(fila);
        if (on) {
            TextView q = Ui.texto(this, "Objetivo", 13, Ui.TEXT_2, false);
            q.setPadding(dp(44), dp(2), 0, 0);
            card.addView(q);
            LinearLayout cont = new LinearLayout(this);
            cont.setPadding(dp(44), 0, 0, 0);
            card.addView(cont);
            valores(cont, OBJETIVOS, reglas.get(hab), Configuracion.OBJETIVO_MAX, "Objetivo de " + ContadorLimites.nombre(this, hab),
                    v -> { reglas.put(hab, v); pintar(); });
        }
    }

    private void guardar() {
        final String p = paquete;
        final long l = limite, e = espera;
        final Map<String, Long> r = new LinkedHashMap<>(reglas);
        new Thread(() -> {
            String res;
            try { res = ControlLimites.restringirUi(this, p, l, e, r); }
            catch (Exception ex) { Diag.error(this, "UI", "fallo al guardar " + p, ex); res = "RECHAZADO: no se pudo guardar"; }
            final String fin = res;
            h.post(() -> {
                if (LimitesUi.rechazado(fin)) { error.setText(LimitesUi.mensaje(this, fin, todos())); return; }
                String msg = nueva ? ContadorLimites.nombre(this, p) + " añadida" : "Guardado: vale desde el próximo ciclo";
                if (fin != null && fin.contains("aviso:"))
                    msg += ". Ojo: los objetivos suman tanto como la espera, así que los hábitos no adelantarán el desbloqueo";
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                finish();
            });
        }, "limites-guardar").start();
    }

    private void confirmarQuitar() {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("¿Quitar " + ContadorLimites.nombre(this, paquete) + "?")
                .setMessage("Deja de contarse y de bloquearse.")
                .setPositiveButton("Quitar", (d, w) -> {
                    final String p = paquete;
                    new Thread(() -> {
                        String res;
                        try { res = ControlLimites.quitarUi(this, p); }
                        catch (Exception ex) { res = "RECHAZADO: no se pudo quitar"; }
                        final String fin = res;
                        h.post(() -> {
                            if (LimitesUi.rechazado(fin)) { error.setText(LimitesUi.mensaje(this, fin, todos())); return; }
                            Toast.makeText(this, ContadorLimites.nombre(this, p) + " quitada", Toast.LENGTH_SHORT).show();
                            finish();
                        });
                    }, "limites-quitar").start();
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private Set<String> todos() {
        Set<String> s = new HashSet<>(vista.habitos);
        for (ControlLimites.VistaApp a : vista.apps) s.add(a.paquete);
        s.add(paquete);
        return s;
    }

    // ---------- piezas ----------

    private LinearLayout tarjeta(String titulo, String desc) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(12));
        card.setBackground(Ui.superficie(this, Ui.SURFACE, 22, true));
        card.addView(Ui.texto(this, titulo, 17, Ui.TEXT, true));
        card.addView(Ui.texto(this, desc, 13, Ui.TEXT_2, false));
        root.addView(card, lp(dp(14)));
        return card;
    }

    private void nota(String s, int color) {
        TextView t = Ui.texto(this, s, 13, color, false);
        t.setPadding(dp(4), 0, dp(4), 0);
        root.addView(t, lp(dp(16)));
    }

    private void texto(LinearLayout card, String s, int color) {
        TextView t = Ui.texto(this, s, 13, color, false);
        t.setPadding(0, dp(10), 0, dp(4));
        card.addView(t);
    }

    private LinearLayout.LayoutParams lp(int bottom) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.bottomMargin = bottom;
        return l;
    }

    private int dp(float v) { return Ui.dp(this, v); }
}
