package com.gordillo.modos;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Servicio en primer plano:
 *  - detecta cuando abres un juego de tu lista y cambia a modo juego (y vuelve al salir)
 *  - avisa cuando la bateria llega al limite de carga
 *  - muestra un indicador de RAM, temperatura y bateria encima del juego
 */
public class MonitorService extends Service {
    public static final String ACTION_REFRESH = "refresh";
    private static final int ID_FG = 1, ID_80 = 2;

    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout overlay;
    private TextView ovRam, ovTemp, ovBat;
    private ImageView icTemp, icBat;
    private String ultimaApp = "";
    private boolean autoActivo = false;   // el modo juego lo puso el automatico
    private int nivel = -1; private float temp = 0; private boolean cargando = false;
    private boolean avisado80 = false;

    private final BroadcastReceiver bateria = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            nivel = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
            temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
            int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
            cargando = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
            SharedPreferences p = Modes.prefs(c);
            if (!cargando || nivel < 75) avisado80 = false;
            if (cargando && nivel >= p.getInt("limite_carga", 80) && !avisado80 && p.getBoolean("aviso_carga", true)) {
                avisado80 = true;
                notificar80();
            }
            actualizarNotificacion();
        }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            revisarAppActual();
            actualizarOverlay();
            h.postDelayed(this, 2000);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("fg", "Servicio de modos", NotificationManager.IMPORTANCE_MIN));
        NotificationChannel c80 = new NotificationChannel("carga", "Aviso de carga", NotificationManager.IMPORTANCE_HIGH);
        c80.setBypassDnd(true);
        nm.createNotificationChannel(c80);
        startForeground(ID_FG, notificacion());
        registerReceiver(bateria, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        h.post(tick);
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        startForeground(ID_FG, notificacion());
        actualizarOverlay();
        return START_STICKY;
    }

    private Notification notificacion() {
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        String m = Modes.actual(this);
        String t = Ui.nombre(m) + (nivel >= 0 ? "  •  " + nivel + "%  •  " + temp + "°C" : "");
        return new Notification.Builder(this, "fg").setSmallIcon(Ui.icono(m))
                .setColor(Ui.colores(m)[0])
                .setContentTitle(t).setContentIntent(pi).setOngoing(true).build();
    }

    private void actualizarNotificacion() {
        getSystemService(NotificationManager.class).notify(ID_FG, notificacion());
    }

    private void notificar80() {
        Notification n = new Notification.Builder(this, "carga").setSmallIcon(R.drawable.ic_battery)
                .setColor(0xFF00E676)
                .setContentTitle("Bateria al " + nivel + "%")
                .setContentText("Desconecta el cargador para cuidar la bateria.")
                .setAutoCancel(true).build();
        getSystemService(NotificationManager.class).notify(ID_80, n);
    }

    private long salioDeGbox = 0;   // momento en que se dejo de usar GBox (0 = no pendiente)

    private void revisarAppActual() {
        SharedPreferences p = Modes.prefs(this);
        // Cierre diferido de GBox: 30 s despues de salir, si no volviste
        if (salioDeGbox > 0 && System.currentTimeMillis() - salioDeGbox > 30000) {
            salioDeGbox = 0;
            if (p.getBoolean("cerrar_gbox", true)) Modes.cerrarGbox(this);
        }
        UsageStatsManager um = getSystemService(UsageStatsManager.class);
        long ahora = System.currentTimeMillis();
        UsageEvents ev = um.queryEvents(ahora - 10000, ahora);
        UsageEvents.Event e = new UsageEvents.Event();
        String fg = null;
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e);
            if (e.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED) fg = e.getPackageName();
        }
        if (fg == null || fg.equals(ultimaApp)) return;
        String anterior = ultimaApp;
        ultimaApp = fg;
        if (fg.equals("com.android.systemui")) return;
        if (Modes.esGbox(fg)) salioDeGbox = 0;
        else if (Modes.esGbox(anterior)) salioDeGbox = System.currentTimeMillis();
        if (fg.equals(getPackageName()) || !p.getBoolean("auto_juego", true)) return;
        boolean esJuego = Modes.juegos(this).contains(fg);
        String modo = Modes.actual(this);
        if (esJuego && !Modes.JUEGO.equals(modo)) {
            p.edit().putString("modo_antes_auto", modo).apply();
            Modes.aplicar(this, Modes.JUEGO);
            autoActivo = true;
        } else if (!esJuego && autoActivo && Modes.JUEGO.equals(modo)) {
            Modes.aplicar(this, p.getString("modo_antes_auto", Modes.AHORRO));
            autoActivo = false;
        }
    }

    // ---------- Indicador flotante ----------

    private int dp(float v) { return Ui.dp(this, v); }

    private TextView dato(LinearLayout fila, int icono, int color, boolean separador, ImageView[] salida) {
        if (separador) {
            View sep = new View(this);
            sep.setBackgroundColor(0x33FFFFFF);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(1), dp(12));
            sp.leftMargin = dp(8); sp.rightMargin = dp(8);
            fila.addView(sep, sp);
        }
        ImageView ic = new ImageView(this);
        ic.setImageResource(icono);
        ic.setColorFilter(color);
        fila.addView(ic, new LinearLayout.LayoutParams(dp(13), dp(13)));
        TextView t = new TextView(this);
        t.setTextColor(0xFFF4F3FF);
        t.setTextSize(11.5f);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setPadding(dp(4), 0, 0, 0);
        fila.addView(t);
        if (salida != null) salida[0] = ic;
        return t;
    }

    private void crearOverlay() {
        overlay = new LinearLayout(this);
        overlay.setGravity(Gravity.CENTER_VERTICAL);
        overlay.setPadding(dp(10), dp(5), dp(12), dp(5));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xB30E0D1A);
        g.setCornerRadius(dp(50));
        g.setStroke(dp(1), 0x26FFFFFF);
        overlay.setBackground(g);
        overlay.setAlpha(0.92f);

        // punto verde de "modo juego activo"
        View punto = new View(this);
        punto.setBackground(Ui.circulo(0xFF00E676));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(6), dp(6));
        pp.rightMargin = dp(8);
        overlay.addView(punto, pp);

        ImageView[] tmp = new ImageView[1];
        ovRam = dato(overlay, R.drawable.ic_memory, 0xFF00B8D4, false, null);
        ovTemp = dato(overlay, R.drawable.ic_temp, 0xFF00E676, true, tmp); icTemp = tmp[0];
        ovBat = dato(overlay, R.drawable.ic_battery, 0xFF00E676, true, tmp); icBat = tmp[0];

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(6);
        try {
            getSystemService(WindowManager.class).addView(overlay, lp);
            overlay.setScaleX(0.8f); overlay.setScaleY(0.8f); overlay.setAlpha(0f);
            overlay.animate().scaleX(1f).scaleY(1f).alpha(0.92f).setDuration(220).start();
        } catch (Exception ex) { overlay = null; }
    }

    private void actualizarOverlay() {
        boolean quiero = Modes.JUEGO.equals(Modes.actual(this)) && Modes.prefs(this).getBoolean("overlay", true)
                && Settings.canDrawOverlays(this);
        if (quiero && overlay == null) crearOverlay();
        else if (!quiero && overlay != null) {
            try { getSystemService(WindowManager.class).removeView(overlay); } catch (Exception ignored) {}
            overlay = null;
        }
        if (overlay == null) return;

        long ram = Modes.ramLibreMb(this);
        ovRam.setText(ram >= 1024 ? String.format(java.util.Locale.US, "%.1f GB", ram / 1024f) : ram + " MB");
        int cTemp = temp >= 42 ? 0xFFFF5252 : temp >= 38 ? 0xFFFFB300 : 0xFF00E676;
        ovTemp.setText(Math.round(temp) + "°C");
        icTemp.setColorFilter(cTemp);
        int cBat = nivel <= 20 ? 0xFFFF5252 : nivel <= 40 ? 0xFFFFB300 : 0xFF00E676;
        ovBat.setText(nivel + "%" + (cargando ? " ⚡" : ""));
        icBat.setColorFilter(cBat);
    }

    @Override public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        try { unregisterReceiver(bateria); } catch (Exception ignored) {}
        if (overlay != null) try { getSystemService(WindowManager.class).removeView(overlay); } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
