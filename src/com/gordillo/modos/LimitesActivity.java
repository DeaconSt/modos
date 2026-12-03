package com.gordillo.modos;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.gordillo.modos.engine.Formato;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Pantalla de limites (fase 6, D32): interruptores, apps restringidas, habitos y permisos. Solo lee en un hilo aparte
 * mientras esta visible (cada 5 s) y escribe a traves de ControlLimites, que valida. Nada de aqui toca los modos.
 */
public class LimitesActivity extends Activity {
    private static final long REFRESCO_MS = 5000;
    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout contenido;
    private volatile boolean visible;
    private String ultima = "";
    private ControlLimites.Vista vista;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.ventana(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(28), dp(20), dp(32));
        root.addView(Ui.texto(this, "Modos", 15, Ui.TEXT_2, false));
        root.addView(Ui.texto(this, "Límites de uso", 30, Ui.TEXT, true), lp(dp(20)));
        contenido = new LinearLayout(this);
        contenido.setOrientation(LinearLayout.VERTICAL);
        root.addView(contenido);
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(root);
        setContentView(sv);
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        ultima = "";
        refrescar();
    }

    @Override protected void onPause() {
        visible = false;
        h.removeCallbacksAndMessages(null);
        super.onPause();
    }

    private void refrescar() {
        new Thread(() -> {
            ControlLimites.Vista v;
            try { v = ControlLimites.vista(this); }
            catch (Exception e) { Diag.error(this, "UI", "no se pudo leer limites.db", e); v = null; }
            final ControlLimites.Vista fin = v;
            final String firma = firma(fin);
            h.post(() -> {
                if (!visible) return;
                if (!firma.equals(ultima)) { ultima = firma; vista = fin; pintar(); }
                h.postDelayed(this::refrescar, REFRESCO_MS);
            });
        }, "limites-ui").start();
    }

    /** Lo que se ve; si no cambia, no se repinta (conserva el desplazamiento y no gasta). */
    private String firma(ControlLimites.Vista v) {
        StringBuilder sb = new StringBuilder();
        sb.append(Funciones.activa(this, Funciones.LIMITES)).append(Funciones.activa(this, Funciones.BLOQUEO))
                .append(Reparacion.accesoUso(this)).append(Settings.canDrawOverlays(this))
                .append(Reparacion.accesibilidadActiva(this)).append(GuardianService.conectado());
        if (v == null) return sb.append("sin-db").toString();
        for (ControlLimites.VistaApp a : v.apps)
            sb.append('|').append(a.paquete).append(a.bloqueada).append(a.enUso).append(a.pendiente).append(a.ciclo)
                    .append(a.consumo / 60_000).append(a.finWall / 60_000).append(a.restante / 60_000).append(a.deseada)
                    .append(a.progreso).append(a.cumplidas);
        return sb.append(v.habitos).toString();
    }

    // ---------- pintar ----------

    private void pintar() {
        contenido.removeAllViews();
        boolean limites = Funciones.activa(this, Funciones.LIMITES), bloqueo = Funciones.activa(this, Funciones.BLOQUEO);

        LinearLayout sw = tarjeta();
        interruptor(sw, "Límites de uso", limites ? "Cuenta el tiempo de las apps restringidas" : "Apagado: no se cuenta nada",
                limites, true, on -> cambiarFuncion(Funciones.LIMITES, on));
        interruptor(sw, "Bloqueo real", !limites ? "Necesita los límites activos"
                        : bloqueo ? "Las apps bloqueadas no se pueden abrir" : "Apagado: solo se avisa (bloqueo simulado)",
                bloqueo, limites, on -> cambiarFuncion(Funciones.BLOQUEO, on));
        if (vista != null && vista.hayBloqueadas)
            nota(sw, "Con alguna app bloqueada no se pueden apagar ni quitar apps hasta que termine su espera.");

        seccion("Apps restringidas");
        if (vista == null) nota(contenido, "No se pudo leer el estado. Vuelve a intentarlo en unos segundos.");
        else {
            for (ControlLimites.VistaApp a : vista.apps) contenido.addView(tarjetaApp(a), lp(dp(12)));
            if (vista.apps.isEmpty())
                nota(contenido, "Aún no hay apps restringidas. Añade una y elige cuánto tiempo puedes usarla.");
        }
        contenido.addView(LimitesUi.boton(this, "+  Añadir app", LimitesUi.ACENTO, vista == null || vista.apps.isEmpty(),
                v -> startActivity(new Intent(this, EditorRestringidaActivity.class))), lp(dp(24)));

        seccion("Hábitos");
        LinearLayout hab = tarjeta();
        if (vista != null) for (String p : vista.habitos) filaHabito(hab, p);
        if (vista == null || vista.habitos.isEmpty())
            nota(hab, "Apps que desbloquean antes si las usas durante un bloqueo (por ejemplo, una de lectura). Se asignan en cada app restringida.");
        hab.addView(LimitesUi.boton(this, "+  Añadir hábito", LimitesUi.ACENTO, false, v -> anadirHabito()), lpTop(dp(8)));

        seccion("Permisos");
        LinearLayout per = tarjeta();
        permiso(per, "Acceso a datos de uso", Reparacion.accesoUso(this), "Sin él, las apps restringidas quedan bloqueadas",
                new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
        permiso(per, "Mostrar sobre otras apps", Settings.canDrawOverlays(this), "Para la pantalla de bloqueo de respaldo",
                new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        if (bloqueo) {
            boolean a11y = Reparacion.accesibilidadActiva(this), guardian = GuardianService.conectado();
            permiso(per, "Accesibilidad", a11y && guardian,
                    !a11y ? "Modos la activa sola en unos segundos" : guardian ? "Bloqueo inmediato activo"
                            : "Sin vincular: reinicia la tablet (mientras tanto bloquea en unos segundos)",
                    new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        }
        permiso(per, "Inicio de aplicaciones", null, "Modos en «Gestionar manualmente» con los tres interruptores activados",
                new Intent().setClassName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"));

        TextView det = Ui.texto(this, "Detalles técnicos", 14, Ui.TEXT_3, true);
        det.setGravity(Gravity.CENTER);
        det.setPadding(0, dp(20), 0, dp(8));
        det.setOnClickListener(v -> startActivity(new Intent(this, DetallesLimitesActivity.class)));
        contenido.addView(det, lp(0));
    }

    private View tarjetaApp(ControlLimites.VistaApp a) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        card.setBackground(Ui.superficie(this, Ui.SURFACE, 22, true));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(LimitesUi.imagen(this, a.paquete, 40));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(14), 0, 0, 0);
        tx.addView(Ui.texto(this, ContadorLimites.nombre(this, a.paquete), 17, Ui.TEXT, true));
        tx.addView(Ui.texto(this, LimitesUi.estado(a), 13, a.bloqueada || a.sinUso ? LimitesUi.BLOQ : Ui.TEXT_2, a.bloqueada || a.sinUso));
        head.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        TextView mas = Ui.texto(this, "›", 26, Ui.TEXT_3, false);
        head.addView(mas);
        card.addView(head);

        float f = a.bloqueada ? 1f - Formato.fraccion(a.restante, a.espera) : a.sinUso ? 1f : Formato.fraccion(a.consumo, a.limite);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, dp(8));
        bl.topMargin = dp(12);
        card.addView(LimitesUi.barra(this, f, LimitesUi.colorConsumo(a)), bl);

        TextView conf = Ui.texto(this, LimitesUi.resumen(this, a.limite, a.espera, a.reglas.size()), 12, Ui.TEXT_3, false);
        conf.setPadding(0, dp(8), 0, 0);
        card.addView(conf);
        for (Map.Entry<String, Long> r : a.reglas.entrySet()) {
            long hecho = a.bloqueada ? Math.min(a.progreso.getOrDefault(r.getKey(), 0L), r.getValue()) : 0;
            boolean ok = a.cumplidas.contains(r.getKey());
            String t = ContadorLimites.nombre(this, r.getKey()) + "  " + (a.bloqueada ? Formato.usado(hecho) + " / " : "")
                    + Formato.duracion(r.getValue()) + (ok ? "  ✓" : "");
            TextView rv = Ui.texto(this, t, 13, ok ? LimitesUi.OK : Ui.TEXT_2, false);
            rv.setPadding(0, dp(6), 0, dp(2));
            card.addView(rv);
            if (a.bloqueada) card.addView(LimitesUi.barra(this, Formato.fraccion(hecho, r.getValue()), ok ? LimitesUi.OK : LimitesUi.ACENTO));
        }
        if (a.pendiente && a.deseada != null) {
            TextView p = Ui.texto(this, "Próximo ciclo: " + LimitesUi.resumen(this, a.deseada.limiteMs, a.deseada.esperaMs, a.deseada.reglas.size()),
                    12, LimitesUi.AVISO, true);
            p.setPadding(0, dp(8), 0, 0);
            card.addView(p);
        }
        card.setOnClickListener(v -> startActivity(new Intent(this, EditorRestringidaActivity.class).putExtra("paquete", a.paquete)));
        Ui.pulsable(card);
        return card;
    }

    private void filaHabito(LinearLayout parent, String p) {
        LinearLayout fila = new LinearLayout(this);
        fila.setGravity(Gravity.CENTER_VERTICAL);
        fila.setPadding(0, dp(6), 0, dp(6));
        fila.addView(LimitesUi.imagen(this, p, 32));
        TextView t = Ui.texto(this, ContadorLimites.nombre(this, p), 16, Ui.TEXT, false);
        t.setPadding(dp(12), 0, 0, 0);
        fila.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView q = Ui.texto(this, "Quitar", 14, Ui.TEXT_3, true);
        q.setPadding(dp(12), dp(8), 0, dp(8));
        q.setOnClickListener(v -> new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("¿Quitar " + ContadorLimites.nombre(this, p) + " de los hábitos?")
                .setMessage("También se quitan sus reglas en todas las apps restringidas (desde el próximo ciclo).")
                .setPositiveButton("Quitar", (d, w) -> escribir(() -> ControlLimites.habitoUi(this, p, false)))
                .setNegativeButton("Cancelar", null).show());
        fila.addView(q);
        parent.addView(fila);
    }

    private void permiso(LinearLayout parent, String titulo, Boolean ok, String desc, Intent abrir) {
        LinearLayout fila = new LinearLayout(this);
        fila.setGravity(Gravity.CENTER_VERTICAL);
        fila.setPadding(0, dp(8), 0, dp(8));
        View punto = new View(this);
        punto.setBackground(Ui.circulo(ok == null ? Ui.TEXT_3 : ok ? LimitesUi.OK : LimitesUi.BLOQ));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(dp(10), dp(10));
        pl.rightMargin = dp(14);
        fila.addView(punto, pl);
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Ui.texto(this, titulo, 15, Ui.TEXT, false));
        tx.addView(Ui.texto(this, ok == Boolean.TRUE ? "Concedido" : desc, 12, Ui.TEXT_2, false));
        fila.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        TextView ir = Ui.texto(this, "Abrir", 14, LimitesUi.ACENTO, true);
        ir.setPadding(dp(12), dp(8), 0, dp(8));
        fila.addView(ir);
        fila.setOnClickListener(v -> {
            try { startActivity(abrir); }
            catch (Exception e) { Toast.makeText(this, "No se pudo abrir esa pantalla", Toast.LENGTH_SHORT).show(); }
        });
        parent.addView(fila);
    }

    // ---------- acciones ----------

    interface Escritura { String hacer(); }

    /** Escribe fuera del hilo principal, avisa si se rechaza y repinta. */
    private void escribir(Escritura e) {
        new Thread(() -> {
            String r;
            try { r = e.hacer(); }
            catch (Exception ex) { Diag.error(this, "UI", "fallo al guardar", ex); r = "RECHAZADO: no se pudo guardar"; }
            final String res = r;
            h.post(() -> {
                if (LimitesUi.rechazado(res)) aviso(LimitesUi.mensaje(this, res, paquetes()));
                ultima = "";
                h.removeCallbacksAndMessages(null);
                if (visible) refrescar();
            });
        }, "limites-guardar").start();
    }

    private void cambiarFuncion(String f, boolean on) {
        escribir(() -> ControlLimites.ponerFuncionUi(this, f, on));
    }

    private void anadirHabito() {
        Set<String> excluir = new HashSet<>(paquetes());
        LimitesUi.elegirApp(this, "Añadir hábito", excluir, p -> escribir(() -> ControlLimites.habitoUi(this, p, true)));
    }

    private Set<String> paquetes() {
        Set<String> s = new HashSet<>();
        if (vista != null) {
            for (ControlLimites.VistaApp a : vista.apps) s.add(a.paquete);
            s.addAll(vista.habitos);
        }
        return s;
    }

    private void aviso(String s) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setMessage(s).setPositiveButton("Entendido", null).show();
    }

    // ---------- piezas ----------

    interface AlCambiar { void cambio(boolean on); }

    private void interruptor(LinearLayout card, String titulo, String desc, boolean on, boolean activo, AlCambiar cb) {
        LinearLayout fila = new LinearLayout(this);
        fila.setGravity(Gravity.CENTER_VERTICAL);
        fila.setPadding(0, dp(8), 0, dp(8));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Ui.texto(this, titulo, 16, activo ? Ui.TEXT : Ui.TEXT_3, false));
        tx.addView(Ui.texto(this, desc, 13, Ui.TEXT_2, false));
        fila.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        Switch s = new Switch(this);
        Ui.tintar(s, LimitesUi.ACENTO);
        s.setChecked(on);
        s.setEnabled(activo);
        s.setOnCheckedChangeListener((v, x) -> cb.cambio(x));
        fila.addView(s);
        if (activo) fila.setOnClickListener(v -> s.toggle());
        card.addView(fila);
    }

    private LinearLayout tarjeta() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(10), dp(18), dp(10));
        card.setBackground(Ui.superficie(this, Ui.SURFACE, 22, true));
        contenido.addView(card, lp(dp(24)));
        return card;
    }

    private void seccion(String s) {
        TextView t = Ui.texto(this, s, 15, Ui.TEXT_2, true);
        t.setPadding(dp(4), 0, 0, 0);
        contenido.addView(t, lp(dp(10)));
    }

    private void nota(LinearLayout parent, String s) {
        TextView t = Ui.texto(this, s, 13, Ui.TEXT_2, false);
        t.setPadding(0, dp(6), 0, dp(6));
        parent.addView(t, lp(dp(4)));
    }

    private LinearLayout.LayoutParams lp(int bottom) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.bottomMargin = bottom;
        return l;
    }

    private LinearLayout.LayoutParams lpTop(int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = top;
        return l;
    }

    private int dp(float v) { return Ui.dp(this, v); }
}
