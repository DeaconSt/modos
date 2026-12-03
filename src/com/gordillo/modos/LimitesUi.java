package com.gordillo.modos;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.ScrollView;
import android.widget.TextView;

import com.gordillo.modos.engine.Formato;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

/** Piezas de interfaz del sistema de limites (fase 6), con la paleta de Ui. Solo en el hilo principal salvo lo indicado. */
final class LimitesUi {
    private LimitesUi() {}

    static final int ACENTO = 0xFFFF8A3D, ACENTO_2 = 0xFFFF5E62;   // naranja → coral
    static final int BLOQ = 0xFFFF5252, OK = 0xFF00E676, AVISO = 0xFFFFB300;

    interface AlElegir { void elegida(String paquete); }
    interface AlDuracion { void elegida(long ms); }

    // ---------- textos ----------

    static String hora(long wall) { return Formato.hora(wall, System.currentTimeMillis(), TimeZone.getDefault()); }

    /** Linea de estado de una app: "Bloqueada hasta las 18:40" o "12 min de 25 min · en uso". */
    static String estado(ControlLimites.VistaApp a) {
        if (a.bloqueada) return "Bloqueada hasta las " + hora(a.finWall);
        if (a.sinUso) return "Bloqueada: falta el acceso a datos de uso";
        if (!a.conCiclo) return "Empieza a contar ahora · límite " + Formato.duracion(a.limite);
        return Formato.usado(a.consumo) + " de " + Formato.duracion(a.limite) + (a.enUso ? " · en uso" : "")
                + " · quedan " + Formato.falta(a.restante);
    }

    /** Configuracion en una linea: "25 min · espera 4 h · 2 hábitos". */
    static String resumen(Context c, long limite, long espera, int reglas) {
        return "Límite " + Formato.duracion(limite) + " · espera " + Formato.duracion(espera)
                + (reglas == 0 ? "" : " · " + reglas + (reglas == 1 ? " hábito" : " hábitos"));
    }

    /** Quita "RECHAZADO: " y cambia los nombres de paquete por los de las apps. */
    static String mensaje(Context c, String s, Iterable<String> paquetes) {
        if (s == null) return null;
        String r = s.startsWith("RECHAZADO: ") ? s.substring(11) : s;
        for (String p : paquetes) r = r.replace(p, ContadorLimites.nombre(c, p));
        r = r.replace("bloqueo activo", "Bloqueo activo").replace("habito", "hábito").replace("limite", "límite")
                .replace("esta en", "está en").replace(" mas ", " más ");
        return r.isEmpty() ? r : Character.toUpperCase(r.charAt(0)) + r.substring(1);
    }

    static boolean rechazado(String s) { return s != null && s.startsWith("RECHAZADO"); }

    // ---------- piezas ----------

    static Drawable icono(Context c, String paquete) {
        try { return c.getPackageManager().getApplicationIcon(paquete); }
        catch (Exception e) { return c.getDrawable(R.mipmap.ic_launcher); }
    }

    static ImageView imagen(Context c, String paquete, int dp) {
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(icono(c, paquete));
        iv.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(c, dp), Ui.dp(c, dp)));
        return iv;
    }

    /** Boton: primario (relleno degradado) o secundario (tinte del acento). */
    static TextView boton(Context c, String texto, int acento, boolean primario, View.OnClickListener l) {
        TextView b = Ui.texto(c, texto, 15, primario ? 0xFF16121F : acento, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Ui.dp(c, 18), Ui.dp(c, 13), Ui.dp(c, 18), Ui.dp(c, 13));
        b.setBackground(primario ? Ui.degradado(c, new int[]{acento, ACENTO_2}, 16)
                : Ui.superficie(c, (acento & 0x00FFFFFF) | 0x1F000000, 16, false));
        b.setOnClickListener(l);
        Ui.pulsable(b);
        return b;
    }

    /** Chip seleccionable para valores rapidos. */
    static TextView chip(Context c, String texto, boolean marcado, View.OnClickListener l) {
        TextView t = Ui.texto(c, texto, 14, marcado ? 0xFF16121F : Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(c, 14), Ui.dp(c, 9), Ui.dp(c, 14), Ui.dp(c, 9));
        t.setBackground(marcado ? Ui.degradado(c, new int[]{ACENTO, ACENTO_2}, 50) : Ui.superficie(c, Ui.SURFACE_2, 50, true));
        t.setOnClickListener(l);
        Ui.pulsable(t);
        return t;
    }

    static LinearLayout.LayoutParams margen(Context c, int derecha, int abajo) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.dp(c, derecha);
        lp.bottomMargin = Ui.dp(c, abajo);
        return lp;
    }

    /** Barra de progreso redondeada. */
    static final class Barra extends View {
        private final Paint fondo = new Paint(Paint.ANTI_ALIAS_FLAG), relleno = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float valor;

        Barra(Context c) {
            super(c);
            fondo.setColor(0xFF2C2A47);
            relleno.setColor(ACENTO);
        }

        Barra set(float fraccion, int color) {
            valor = Math.max(0f, Math.min(1f, fraccion));
            relleno.setColor(color);
            invalidate();
            return this;
        }

        @Override protected void onDraw(Canvas cv) {
            float h = getHeight(), rad = h / 2f;
            r.set(0, 0, getWidth(), h);
            cv.drawRoundRect(r, rad, rad, fondo);
            if (valor <= 0) return;
            r.set(0, 0, Math.max(h, getWidth() * valor), h);
            cv.drawRoundRect(r, rad, rad, relleno);
        }
    }

    static Barra barra(Context c, float fraccion, int color) {
        Barra b = new Barra(c).set(fraccion, color);
        b.setLayoutParams(new LinearLayout.LayoutParams(-1, Ui.dp(c, 8)));
        return b;
    }

    /** Color de la barra de consumo: verde, ambar al pasar del 80 % y rojo bloqueada. */
    static int colorConsumo(ControlLimites.VistaApp a) {
        if (a.bloqueada || a.sinUso) return BLOQ;
        return Formato.fraccion(a.consumo, a.limite) >= 0.8f ? AVISO : OK;
    }

    // ---------- dialogos ----------

    /** Horas y minutos con dos selectores; max en ms. */
    static void elegirDuracion(Activity a, String titulo, long actual, long max, AlDuracion cb) {
        LinearLayout l = new LinearLayout(a);
        l.setGravity(Gravity.CENTER);
        l.setPadding(0, Ui.dp(a, 12), 0, 0);
        NumberPicker h = new NumberPicker(a), m = new NumberPicker(a);
        h.setMinValue(0); h.setMaxValue((int) (max / 3_600_000L));
        m.setMinValue(0); m.setMaxValue(59);
        long min = Math.max(1, actual / 60_000);
        h.setValue((int) Math.min(h.getMaxValue(), min / 60)); m.setValue((int) (min % 60));
        l.addView(h);
        l.addView(texto(a, "h"));
        l.addView(m);
        l.addView(texto(a, "min"));
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(titulo).setView(l)
                .setPositiveButton("Aceptar", (d, w) -> cb.elegida((h.getValue() * 60L + m.getValue()) * 60_000L))
                .setNegativeButton("Cancelar", null).show();
    }

    private static TextView texto(Context c, String s) {
        TextView t = Ui.texto(c, s, 16, Ui.TEXT_2, false);
        t.setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 18), 0);
        return t;
    }

    /** Selector de apps con lanzador, con busqueda. Las etiquetas e iconos se cargan en un hilo aparte. */
    static void elegirApp(Activity a, String titulo, Set<String> excluir, AlElegir cb) {
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(a, 20), Ui.dp(a, 8), Ui.dp(a, 20), 0);
        EditText buscar = new EditText(a);
        buscar.setHint("Buscar");
        buscar.setSingleLine();
        col.addView(buscar);
        LinearLayout lista = new LinearLayout(a);
        lista.setOrientation(LinearLayout.VERTICAL);
        TextView cargando = Ui.texto(a, "Cargando apps…", 14, Ui.TEXT_2, false);
        cargando.setPadding(0, Ui.dp(a, 16), 0, Ui.dp(a, 16));
        lista.addView(cargando);
        ScrollView sv = new ScrollView(a);
        sv.addView(lista);
        col.addView(sv, new LinearLayout.LayoutParams(-1, Ui.dp(a, 420)));
        AlertDialog d = new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(titulo).setView(col).setNegativeButton("Cancelar", null).create();
        d.show();
        Handler h = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            PackageManager pm = a.getPackageManager();
            Set<String> vistos = new HashSet<>();
            List<ResolveInfo> ri = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
            List<Object[]> filas = new ArrayList<>();
            for (ResolveInfo r : ri) {
                String p = r.activityInfo.packageName;
                if (excluir.contains(p) || p.equals(a.getPackageName()) || !vistos.add(p)) continue;
                filas.add(new Object[]{r.loadLabel(pm).toString(), p, r.loadIcon(pm)});
            }
            Collections.sort(filas, (x, y) -> ((String) x[0]).compareToIgnoreCase((String) y[0]));
            h.post(() -> {
                if (!d.isShowing()) return;
                lista.removeAllViews();
                List<View> vistas = new ArrayList<>();
                List<String> nombres = new ArrayList<>();
                for (Object[] f : filas) {
                    LinearLayout fila = new LinearLayout(a);
                    fila.setGravity(Gravity.CENTER_VERTICAL);
                    fila.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
                    ImageView iv = new ImageView(a);
                    iv.setImageDrawable((Drawable) f[2]);
                    fila.addView(iv, new LinearLayout.LayoutParams(Ui.dp(a, 36), Ui.dp(a, 36)));
                    TextView t = Ui.texto(a, (String) f[0], 16, Ui.TEXT, false);
                    t.setPadding(Ui.dp(a, 14), 0, 0, 0);
                    fila.addView(t);
                    String p = (String) f[1];
                    fila.setOnClickListener(v -> { d.dismiss(); cb.elegida(p); });
                    lista.addView(fila);
                    vistas.add(fila);
                    nombres.add(((String) f[0]).toLowerCase());
                }
                if (filas.isEmpty()) lista.addView(Ui.texto(a, "No hay apps disponibles", 14, Ui.TEXT_2, false));
                buscar.addTextChangedListener(new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int i, int j, int k) {}
                    public void onTextChanged(CharSequence s, int i, int j, int k) {}
                    public void afterTextChanged(Editable s) {
                        String q = s.toString().trim().toLowerCase();
                        for (int i = 0; i < vistas.size(); i++) vistas.get(i).setVisibility(nombres.get(i).contains(q) ? View.VISIBLE : View.GONE);
                    }
                });
            });
        }, "limites-apps").start();
    }

    /** Intent para abrir una app (su actividad de lanzador), o null. */
    static Intent abrir(Context c, String paquete) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(paquete);
        if (i != null) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }
}
