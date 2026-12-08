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
import android.os.HandlerThread;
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

    /** Hilo principal: superposicion, notificacion y bateria. */
    private final Handler h = new Handler(Looper.getMainLooper());
    /** Hilo de trabajo: deteccion de la app visible y cambios de modo (pueden tardar por liberarRam). */
    private HandlerThread hilo;
    private Handler trabajo;
    private LinearLayout overlay;
    private TextView ovRam, ovTemp, ovBat;
    private ImageView icTemp, icBat;
    private String ultimaApp = "";        // solo se usa en el hilo de trabajo
    private boolean primeraConsulta = true;
    private volatile int nivel = -1; private volatile float temp = 0; private volatile boolean cargando = false;
    private boolean avisado80 = false;
    /** Contador de limites (hilo propio "limites"), solo con Funciones.LIMITES activa. */
    private ContadorLimites contador;
    /** Bloqueo real (fase 5): accesibilidad, reparacion y respaldo; solo con Funciones.BLOQUEO activa. */
    private ControlBloqueo bloqueo;
    private final SharedPreferences.OnSharedPreferenceChangeListener cambioFunciones = (sp, clave) -> {
        if (Funciones.LIMITES.equals(clave)) sincronizarContador();
        if (Funciones.LIMITES.equals(clave) || Funciones.BLOQUEO.equals(clave)) sincronizarBloqueo();
    };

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

    private final Runnable actualizarOverlay = this::actualizarOverlay;

    /** Se ejecuta en el hilo de trabajo cada 2 s. Un error aqui no debe parar el ciclo. */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            try {
                revisarAppActual();
            } catch (Exception e) {
                Diag.error(MonitorService.this, "SERVICIO", "fallo revisando la app visible", e);
            } finally {
                h.post(actualizarOverlay);
                trabajo.postDelayed(this, 2000);
            }
        }
    };

    /** Linea SALUD cada 15 min en el hilo de trabajo (fase 7, D41). Solo registra. */
    private final Runnable salud = new Runnable() {
        @Override public void run() {
            Salud.log(MonitorService.this, "periodo");
            trabajo.postDelayed(this, Salud.CADA_MS);
        }
    };
    private final BroadcastReceiver pantallaSalud = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            Salud.log(c, Intent.ACTION_SCREEN_ON.equals(i.getAction()) ? "pantalla_on" : "pantalla_off");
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
        hilo = new HandlerThread("monitor");
        hilo.start();
        trabajo = new Handler(hilo.getLooper());
        // Estado al arrancar; abre (y crea si falta) limites.db fuera del hilo principal
        trabajo.post(() -> Diag.log(this, "SERVICIO", "onCreate version=" + BuildInfo.version(this) + " modo="
                + Modes.actual(this) + " " + Funciones.estado(this) + " db_version=" + LimitesDb.version(this)));
        trabajo.post(tick);
        try {
            trabajo.post(() -> Salud.log(this, "inicio"));
            trabajo.postDelayed(salud, Salud.CADA_MS);
            IntentFilter fp = new IntentFilter(Intent.ACTION_SCREEN_ON);
            fp.addAction(Intent.ACTION_SCREEN_OFF);
            registerReceiver(pantallaSalud, fp, null, trabajo);
        } catch (Exception e) { Diag.error(this, "SALUD", "no se pudo preparar", e); }
        try {
            contador = new ContadorLimites(this);
            bloqueo = new ControlBloqueo(this);
            Funciones.prefs(this).registerOnSharedPreferenceChangeListener(cambioFunciones);
        } catch (Exception e) { Diag.error(this, "LIMITES", "no se pudo preparar el contador", e); }
        sincronizarContador();
        sincronizarBloqueo();
    }

    /** Arranca o para el lado del bloqueo segun los interruptores. Un fallo aqui no afecta a los modos. */
    private void sincronizarBloqueo() {
        try { if (bloqueo != null) bloqueo.sincronizar(); }
        catch (Exception e) { Diag.error(this, "BLOQUEO", "no se pudo sincronizar el bloqueo", e); }
    }

    /** Arranca o para el contador segun el interruptor. Un fallo aqui no afecta a los modos. */
    private void sincronizarContador() {
        try { if (contador != null) contador.sincronizar(); }
        catch (Exception e) { Diag.error(this, "LIMITES", "no se pudo sincronizar el contador", e); }
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        if (i == null) Diag.log(this, "SERVICIO", "reiniciado por el sistema (START_STICKY)");
        startForeground(ID_FG, notificacion());
        // startForeground no siempre refresca el texto de una notificacion ya visible: se publica de nuevo
        actualizarNotificacion();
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

    /**
     * Detecta la app visible (hilo de trabajo). El estado del automatico y del cierre de GBox se guarda en
     * preferencias para que sobreviva si el sistema reinicia el servicio.
     */
    private void revisarAppActual() {
        SharedPreferences p = Modes.prefs(this);
        // Cierre diferido de GBox: 30 s despues de salir, si no volviste
        long salioDeGbox = p.getLong("gbox_salio", 0);
        long desde = System.currentTimeMillis() - salioDeGbox;
        if (salioDeGbox > 0 && desde > 30000) {
            p.edit().remove("gbox_salio").apply();
            // Si el aviso es muy viejo (el servicio estuvo parado), se descarta en vez de cerrar GBox a destiempo
            if (desde < 600000 && p.getBoolean("cerrar_gbox", true)) Diag.log(this, "GBOX", "cerrados " + Modes.cerrarGbox(this) + " paquetes");
        }
        UsageStatsManager um = getSystemService(UsageStatsManager.class);
        long ahora = System.currentTimeMillis();
        // Al arrancar el servicio no sabemos que app esta delante: la primera vez se mira la ultima hora
        UsageEvents ev = um.queryEvents(ahora - (primeraConsulta ? 3600000 : 10000), ahora);
        primeraConsulta = false;
        if (ev == null) return;   // antes del primer desbloqueo no hay eventos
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
        if (Modes.esGbox(fg)) p.edit().remove("gbox_salio").apply();
        else if (Modes.esGbox(anterior)) p.edit().putLong("gbox_salio", System.currentTimeMillis()).apply();
        if (fg.equals(getPackageName()) || !p.getBoolean("auto_juego", true)) return;
        boolean esJuego = Modes.juegos(this).contains(fg);
        String modo = Modes.actual(this);
        if (esJuego && !Modes.JUEGO.equals(modo)) {
            p.edit().putString("modo_antes_auto", modo).apply();
            Diag.log(this, "AUTO", "juego por " + fg);
            Modes.aplicar(this, Modes.JUEGO);
            p.edit().putBoolean(Modes.AUTO_ACTIVO, true).apply();
        } else if (!esJuego && p.getBoolean(Modes.AUTO_ACTIVO, false) && Modes.JUEGO.equals(modo)) {
            Diag.log(this, "AUTO", "vuelta por " + fg);
            Modes.aplicar(this, p.getString("modo_antes_auto", Modes.AHORRO));   // tambien borra AUTO_ACTIVO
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
        } catch (Exception ex) { overlay = null; Diag.error(this, "SERVICIO", "no se pudo mostrar la superposicion", ex); }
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
        Diag.log(this, "SERVICIO", "onDestroy");
        h.removeCallbacksAndMessages(null);
        trabajo.removeCallbacksAndMessages(null);
        hilo.quitSafely();
        try {
            Funciones.prefs(this).unregisterOnSharedPreferenceChangeListener(cambioFunciones);
            if (contador != null) contador.detener();
            if (bloqueo != null) bloqueo.parar();
        } catch (Exception ignored) {}
        try { unregisterReceiver(bateria); } catch (Exception ignored) {}
        try { unregisterReceiver(pantallaSalud); } catch (Exception ignored) {}
        if (overlay != null) try { getSystemService(WindowManager.class).removeView(overlay); } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
