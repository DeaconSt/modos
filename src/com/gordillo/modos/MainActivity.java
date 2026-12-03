package com.gordillo.modos;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.LinkedHashMap;
import java.util.Map;

public class MainActivity extends Activity {
    static final int CAPACIDAD_MAH = 5100;   // capacidad de fabrica MatePad T10s

    private Ui.Anillo anillo;
    private TextView chipModo, statTemp, statSalud, statRam, statCarga, aviso;
    private final Map<String, LinearLayout> tarjetas = new LinkedHashMap<>();
    private TarjetaLimites limites;   // fase 6 (D31): solo lee el sistema de limites

    private final BroadcastReceiver recv = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { pintarBateria(i); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.ventana(this);
        int g = dp(20);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(g, dp(28), g, dp(32));

        // --- Cabecera ---
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tit = new LinearLayout(this);
        tit.setOrientation(LinearLayout.VERTICAL);
        tit.addView(Ui.texto(this, "Hola 👋", 15, Ui.TEXT_2, false));
        tit.addView(Ui.texto(this, "Modos", 34, Ui.TEXT, true));
        head.addView(tit, new LinearLayout.LayoutParams(0, -2, 1));
        chipModo = Ui.texto(this, "", 13, Ui.TEXT, true);
        chipModo.setPadding(dp(14), dp(8), dp(14), dp(8));
        head.addView(chipModo);
        root.addView(head, lp(dp(24)));

        // --- Tarjeta de bateria ---
        LinearLayout bat = new LinearLayout(this);
        bat.setGravity(Gravity.CENTER_VERTICAL);
        bat.setPadding(dp(20), dp(20), dp(20), dp(20));
        bat.setBackground(Ui.superficie(this, Ui.SURFACE, 28, true));
        anillo = new Ui.Anillo(this);
        bat.addView(anillo, new LinearLayout.LayoutParams(dp(128), dp(128)));
        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.VERTICAL);
        stats.setPadding(dp(20), 0, 0, 0);
        statCarga = stat(stats, "Estado");
        statTemp = stat(stats, "Temperatura");
        statSalud = stat(stats, "Salud de la bateria");
        statRam = stat(stats, "RAM libre");
        bat.addView(stats, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(bat, lp(dp(28)));

        // --- Modos ---
        root.addView(seccion("Elige un modo"), lp(dp(12)));
        tarjetas.put(Modes.JUEGO, tarjeta(Modes.JUEGO, "Sin animaciones, brillo alto, No molestar y RAM liberada"));
        tarjetas.put(Modes.AHORRO, tarjeta(Modes.AHORRO, "Brillo automatico, pantalla corta y sin escaneos de fondo"));
        tarjetas.put(Modes.NOCHE, tarjeta(Modes.NOCHE, "Brillo minimo, filtro de luz azul y No molestar"));
        for (LinearLayout t : tarjetas.values()) root.addView(t, lp(dp(12)));

        // --- Limites de uso (fase 6) ---
        limites = new TarjetaLimites(this);
        root.addView(limites, lp(dp(12)));

        aviso = Ui.texto(this, "", 14, Ui.TEXT_2, false);
        aviso.setGravity(Gravity.CENTER);
        aviso.setPadding(0, dp(4), 0, dp(16));
        root.addView(aviso, lp(0));

        // --- Ajustes ---
        LinearLayout aj = fila(R.drawable.ic_tune, 0xFF3A3856, "Ajustes y juegos", "Brillo, tiempos, lista de juegos y avisos");
        aj.setBackground(Ui.superficie(this, Ui.SURFACE, 22, true));
        aj.setOnClickListener(v -> startActivity(new Intent(this, ConfigActivity.class)));
        Ui.pulsable(aj);
        root.addView(aj, lp(0));

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(root);
        setContentView(sv);

        try { startForegroundService(new Intent(this, MonitorService.class)); }
        catch (Exception e) { Diag.error(this, "UI", "no se pudo arrancar el servicio", e); }
    }

    @Override protected void onResume() {
        super.onResume();
        Intent i = registerReceiver(recv, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i != null) pintarBateria(i);
        pintarModo();
        limites.empezar();
    }

    @Override protected void onPause() { super.onPause(); unregisterReceiver(recv); limites.parar(); }

    /** El cambio de modo se hace fuera del hilo principal (liberar RAM puede tardar); el resultado se pinta al terminar. */
    private void aplicar(String modo) {
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            String r = Modes.aplicar(app, modo);
            long ram = Modes.ramLibreMb(app);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                aviso.setText(r.contains("\n") ? r.substring(r.indexOf('\n') + 1) : "");
                if (r.startsWith("Falta")) aviso.setText(r);
                pintarModo();
                statRam.setText(ram + " MB");
            });
        }, "aplicar-modo").start();
    }

    private void pintarModo() {
        String actual = Modes.actual(this);
        int[] c = Ui.colores(actual);
        chipModo.setText("● " + Ui.nombre(actual).replace("Modo ", "").toUpperCase());
        chipModo.setBackground(Ui.degradado(this, c, 50));
        for (Map.Entry<String, LinearLayout> e : tarjetas.entrySet()) {
            boolean on = e.getKey().equals(actual);
            LinearLayout t = e.getValue();
            int[] col = Ui.colores(e.getKey());
            t.setBackground(on ? Ui.degradado(this, col, 26) : Ui.superficie(this, Ui.SURFACE, 26, true));
            ImageView ic = (ImageView) ((FrameLayout) t.getChildAt(0)).getChildAt(0);
            t.getChildAt(0).setBackground(Ui.circulo(on ? 0x33FFFFFF : (col[0] & 0x00FFFFFF) | 0x26000000));
            ic.setColorFilter(on ? 0xFFFFFFFF : col[0]);
            LinearLayout txt = (LinearLayout) t.getChildAt(1);
            ((TextView) txt.getChildAt(1)).setTextColor(on ? 0xE6FFFFFF : Ui.TEXT_2);
            TextView check = (TextView) t.getChildAt(2);
            check.setText(on ? "ACTIVO" : "");
            t.setElevation(on ? dp(8) : 0);
        }
    }

    private void pintarBateria(Intent i) {
        int nivel = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
        float temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
        int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
        int plug = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        boolean carg = st == BatteryManager.BATTERY_STATUS_CHARGING;
        anillo.set(nivel, st == BatteryManager.BATTERY_STATUS_FULL ? "llena" : carg ? "⚡ cargando" : "bateria");
        statCarga.setText(st == BatteryManager.BATTERY_STATUS_FULL ? "Cargada"
                : carg ? (plug == BatteryManager.BATTERY_PLUGGED_AC ? "Cargando · enchufe" : "Cargando · USB") : "Descargando");
        statTemp.setText(temp + " °C" + (temp >= 42 ? "  · caliente" : temp >= 38 ? "  · tibia" : "  · normal"));
        statTemp.setTextColor(temp >= 42 ? 0xFFFF5252 : temp >= 38 ? 0xFFFFB300 : Ui.TEXT);
        BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
        int cc = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
        if (cc > 0 && nivel > 10) {
            long llena = (long) cc / 10 / nivel;
            statSalud.setText("~" + Math.min(100, llena * 100 / CAPACIDAD_MAH) + " %  · " + llena + " mAh");
        } else statSalud.setText("—");
        statRam.setText(Modes.ramLibreMb(this) + " MB");
    }

    // ---- piezas ----
    private TextView stat(LinearLayout parent, String etiqueta) {
        parent.addView(Ui.texto(this, etiqueta.toUpperCase(), 10, Ui.TEXT_3, true));
        TextView v = Ui.texto(this, "", 16, Ui.TEXT, true);
        v.setPadding(0, dp(1), 0, dp(9));
        parent.addView(v);
        return v;
    }

    private TextView seccion(String s) {
        TextView t = Ui.texto(this, s, 15, Ui.TEXT_2, true);
        t.setPadding(dp(4), 0, 0, 0);
        return t;
    }

    private LinearLayout tarjeta(String modo, String desc) {
        LinearLayout t = fila(Ui.icono(modo), Ui.colores(modo)[0], Ui.nombre(modo), desc);
        t.setPadding(dp(18), dp(22), dp(18), dp(22));
        TextView check = Ui.texto(this, "", 11, 0xFFFFFFFF, true);
        check.setLetterSpacing(0.1f);
        t.addView(check);
        t.setOnClickListener(v -> aplicar(modo));
        Ui.pulsable(t);
        return t;
    }

    private LinearLayout fila(int icono, int color, String titulo, String desc) {
        LinearLayout t = new LinearLayout(this);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(18), dp(18), dp(18), dp(18));
        FrameLayout ic = new FrameLayout(this);
        ic.setBackground(Ui.circulo((color & 0x00FFFFFF) | 0x26000000));
        ImageView iv = new ImageView(this);
        iv.setImageResource(icono);
        iv.setColorFilter(color == 0xFF3A3856 ? Ui.TEXT : color);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER);
        ic.addView(iv, ip);
        t.addView(ic, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(16), 0, dp(8), 0);
        tx.addView(Ui.texto(this, titulo, 20, Ui.TEXT, true));
        TextView d = Ui.texto(this, desc, 13, Ui.TEXT_2, false);
        d.setPadding(0, dp(2), 0, 0);
        tx.addView(d);
        t.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        return t;
    }

    private LinearLayout.LayoutParams lp(int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = bottom;
        return p;
    }

    private int dp(float v) { return Ui.dp(this, v); }
}
