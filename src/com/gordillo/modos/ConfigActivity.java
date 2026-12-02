package com.gordillo.modos;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

public class ConfigActivity extends Activity {
    private SharedPreferences p;
    private LinearLayout root;
    private final List<View> filasJuegos = new ArrayList<>();
    private final List<String> nombresJuegos = new ArrayList<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.ventana(this);
        p = Modes.prefs(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(40));

        TextView atras = Ui.texto(this, "←  Volver", 15, Ui.TEXT_2, true);
        atras.setPadding(0, dp(4), 0, dp(12));
        atras.setOnClickListener(v -> finish());
        root.addView(atras);
        root.addView(Ui.texto(this, "Ajustes", 32, Ui.TEXT, true), lp(dp(20)));

        int[] cj = Ui.colores(Modes.JUEGO), ca = Ui.colores(Modes.AHORRO), cn = Ui.colores(Modes.NOCHE);

        LinearLayout j = tarjeta(R.drawable.ic_game, cj[0], "Modo juego");
        slider(j, cj[0], "Brillo", "brillo_juego", 200, 10, 255, v -> v * 100 / 255 + " %", 1);
        slider(j, cj[0], "Apagar pantalla tras", "apagado_juego", 10, 1, 30, v -> v + " min", 60000);
        sw(j, cj[0], "Bloquear rotacion", "Fija la orientacion actual al entrar", "bloquear_rotacion");
        sw(j, cj[0], "No molestar", "Silencia notificaciones mientras juegas", "dnd_juego");
        sw(j, cj[0], "Indicador en pantalla", "RAM, temperatura y bateria encima del juego", "overlay");
        sw(j, cj[0], "Modo juego automatico", "Se activa al abrir un juego de tu lista", "auto_juego");

        LinearLayout a = tarjeta(R.drawable.ic_battery, ca[0], "Modo ahorro");
        slider(a, ca[0], "Apagar pantalla tras", "apagado_ahorro", 2, 1, 15, v -> v + " min", 60000);

        LinearLayout n = tarjeta(R.drawable.ic_moon, cn[0], "Modo noche");
        slider(n, cn[0], "Brillo", "brillo_noche", 8, 1, 80, String::valueOf, 1);

        LinearLayout bt = tarjeta(R.drawable.ic_battery, 0xFF00E676, "Cuidado de la bateria");
        sw(bt, 0xFF00E676, "Aviso de carga", "Te avisa para desconectar el cargador", "aviso_carga");
        slider(bt, 0xFF00E676, "Limite de carga", "limite_carga", 80, 60, 100, v -> v + " %", 1);

        int cg = 0xFFFFB300;
        LinearLayout gb = tarjeta(R.drawable.ic_memory, cg, "GBox");
        sw(gb, cg, "Cerrar GBox al salir", "30 s despues de dejar una app de GBox, cierra sus procesos de fondo", "cerrar_gbox");
        boton(gb, cg, "Cerrar GBox ahora", v -> {
            final android.content.Context app = getApplicationContext();
            new Thread(() -> {
                Modes.cerrarGbox(app);
                long ram = Modes.ramLibreMb(app);
                runOnUiThread(() -> android.widget.Toast.makeText(app, "GBox cerrado · RAM libre: " + ram + " MB",
                        android.widget.Toast.LENGTH_SHORT).show());
            }, "cerrar-gbox").start();
        });
        boton(gb, cg, "Restringir GBox en ajustes de Huawei", v -> abrirInicioApps());

        LinearLayout jg = tarjeta(R.drawable.ic_game, cj[1], "Mis juegos");
        jg.addView(Ui.texto(this, "Marca las apps que deben activar el modo juego automaticamente.", 13, Ui.TEXT_2, false), lp(dp(12)));
        EditText buscar = new EditText(this);
        buscar.setHint("Buscar app…");
        buscar.setHintTextColor(Ui.TEXT_3);
        buscar.setTextColor(Ui.TEXT);
        buscar.setTextSize(15);
        buscar.setSingleLine(true);
        buscar.setBackground(Ui.superficie(this, Ui.SURFACE_2, 14, false));
        buscar.setPadding(dp(16), dp(12), dp(16), dp(12));
        jg.addView(buscar, lp(dp(8)));
        listaJuegos(jg, cj[1]);
        buscar.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a1, int a2, int a3) {}
            public void onTextChanged(CharSequence s, int a1, int a2, int a3) {}
            public void afterTextChanged(Editable e) {
                String q = e.toString().toLowerCase();
                for (int i = 0; i < filasJuegos.size(); i++)
                    filasJuegos.get(i).setVisibility(nombresJuegos.get(i).contains(q) ? View.VISIBLE : View.GONE);
            }
        });

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(root);
        setContentView(sv);
    }

    private void listaJuegos(LinearLayout parent, int acento) {
        PackageManager pm = getPackageManager();
        List<ResolveInfo> apps = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        Collections.sort(apps, (x, y) -> x.loadLabel(pm).toString().compareToIgnoreCase(y.loadLabel(pm).toString()));
        Set<String> juegos = Modes.juegos(this);
        Set<String> vistos = new java.util.HashSet<>();
        for (ResolveInfo r : apps) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || !vistos.add(pkg)) continue;
            String nombre = r.loadLabel(pm).toString();

            LinearLayout fila = new LinearLayout(this);
            fila.setGravity(Gravity.CENTER_VERTICAL);
            fila.setPadding(0, dp(8), 0, dp(8));
            ImageView ic = new ImageView(this);
            ic.setImageDrawable(r.loadIcon(pm));
            fila.addView(ic, new LinearLayout.LayoutParams(dp(40), dp(40)));
            TextView t = Ui.texto(this, nombre, 16, Ui.TEXT, false);
            t.setPadding(dp(14), 0, dp(8), 0);
            fila.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            Switch s = new Switch(this);
            Ui.tintar(s, acento);
            s.setChecked(juegos.contains(pkg));
            s.setOnCheckedChangeListener((v, on) -> {
                Set<String> set = Modes.juegos(this);
                if (on) set.add(pkg); else set.remove(pkg);
                p.edit().putStringSet("juegos", set).apply();
            });
            fila.addView(s);
            fila.setOnClickListener(v -> s.toggle());
            parent.addView(fila);
            filasJuegos.add(fila);
            nombresJuegos.add(nombre.toLowerCase());
        }
    }

    // ---- piezas ----
    interface Fmt { String f(int v); }

    private LinearLayout tarjeta(int icono, int color, String titulo) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(18), dp(20), dp(14));
        card.setBackground(Ui.superficie(this, Ui.SURFACE, 26, true));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, 0, 0, dp(10));
        ImageView ic = new ImageView(this);
        ic.setImageResource(icono);
        ic.setColorFilter(color);
        ic.setBackground(Ui.circulo((color & 0x00FFFFFF) | 0x26000000));
        ic.setPadding(dp(8), dp(8), dp(8), dp(8));
        head.addView(ic, new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView t = Ui.texto(this, titulo, 19, Ui.TEXT, true);
        t.setPadding(dp(14), 0, 0, 0);
        head.addView(t);
        card.addView(head);
        root.addView(card, lp(dp(16)));
        return card;
    }

    private void sw(LinearLayout card, int acento, String titulo, String desc, String key) {
        LinearLayout fila = new LinearLayout(this);
        fila.setGravity(Gravity.CENTER_VERTICAL);
        fila.setPadding(0, dp(10), 0, dp(10));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Ui.texto(this, titulo, 16, Ui.TEXT, false));
        tx.addView(Ui.texto(this, desc, 13, Ui.TEXT_2, false));
        fila.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        Switch s = new Switch(this);
        Ui.tintar(s, acento);
        s.setChecked(p.getBoolean(key, true));
        s.setOnCheckedChangeListener((v, on) -> p.edit().putBoolean(key, on).apply());
        fila.addView(s);
        fila.setOnClickListener(v -> s.toggle());
        card.addView(fila);
    }

    private void boton(LinearLayout card, int acento, String texto, View.OnClickListener l) {
        TextView b = Ui.texto(this, texto, 15, acento, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(16), dp(14), dp(16), dp(14));
        b.setBackground(Ui.superficie(this, (acento & 0x00FFFFFF) | 0x1F000000, 16, false));
        b.setOnClickListener(l);
        Ui.pulsable(b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        card.addView(b, lp);
    }

    /** Abre "Inicio de aplicaciones" de Huawei; si no existe, la ficha de GBox en Ajustes. */
    private void abrirInicioApps() {
        android.widget.Toast.makeText(this,
                "Busca GBox → Gestionar manualmente → desactiva \"Ejecucion en segundo plano\"",
                android.widget.Toast.LENGTH_LONG).show();
        try {
            startActivity(new Intent().setClassName("com.huawei.systemmanager",
                    "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"));
        } catch (Exception e) {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:com.gbox.android")));
        }
    }

    /** factor: lo que se guarda = valor del slider * factor */
    private void slider(LinearLayout card, int acento, String titulo, String key, int def, int min, int max, Fmt fmt, int factor) {
        LinearLayout fila = new LinearLayout(this);
        fila.setPadding(0, dp(10), 0, 0);
        fila.addView(Ui.texto(this, titulo, 16, Ui.TEXT, false), new LinearLayout.LayoutParams(0, -2, 1));
        int val = p.getInt(key, def * factor) / factor;
        TextView valor = Ui.texto(this, fmt.f(val), 14, Ui.TEXT, true);
        valor.setPadding(dp(10), dp(3), dp(10), dp(3));
        valor.setBackground(Ui.superficie(this, (acento & 0x00FFFFFF) | 0x33000000, 50, false));
        fila.addView(valor);
        card.addView(fila);
        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(val - min);
        sb.setProgressTintList(ColorStateList.valueOf(acento));
        sb.setThumbTintList(ColorStateList.valueOf(acento));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF3A3856));
        sb.setPadding(dp(4), dp(14), dp(4), dp(10));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar x, int pr, boolean u) {
                valor.setText(fmt.f(pr + min));
                p.edit().putInt(key, (pr + min) * factor).apply();
            }
            public void onStartTrackingTouch(SeekBar x) {}
            public void onStopTrackingTouch(SeekBar x) {}
        });
        card.addView(sb);
    }

    private LinearLayout.LayoutParams lp(int bottom) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.bottomMargin = bottom;
        return l;
    }

    private int dp(float v) { return Ui.dp(this, v); }
}
