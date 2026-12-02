package com.gordillo.modos.sonda;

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
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.SystemClock;

import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Servicio en primer plano de la sonda.
 * Cada 5 s lee los UsageEvents nuevos desde un cursor persistente y los registra en bruto.
 * Detecta eventos que llegan tarde (con hora anterior al cursor) y duplicados.
 */
public class SondaService extends Service {
    static final String DIFERIDO = "diferido", RETENCION = "retencion";
    static volatile boolean vivo;

    private HandlerThread hilo;
    private Handler h;
    private long arranqueWall, ultimoVivo;
    private final Map<String, Long> vistos = new LinkedHashMap<>();

    private final BroadcastReceiver sistema = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { Registro.log(c, "BCAST", String.valueOf(i.getAction())); }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            try {
                leerEventos();
                long ahora = SystemClock.elapsedRealtime();
                if (ahora - ultimoVivo >= 60000) {
                    ultimoVivo = ahora;
                    Registro.log(SondaService.this, "VIVO", "servicio\ta11y_conectado=" + SondaA11y.conectado);
                }
            } catch (Throwable t) {
                Registro.log(SondaService.this, "ERROR", "tick: " + t);
            } finally {
                h.postDelayed(this, 5000);
            }
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        vivo = true;
        arranqueWall = System.currentTimeMillis();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("sonda", "Sonda", NotificationManager.IMPORTANCE_MIN));
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, SondaActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "sonda").setSmallIcon(android.R.drawable.ic_menu_info_details)
                .setContentTitle("Sonda de Modos registrando").setContentIntent(pi).setOngoing(true).build();
        startForeground(7, n);

        hilo = new HandlerThread("sonda");
        hilo.start();
        h = new Handler(hilo.getLooper());
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        f.addAction(Intent.ACTION_SHUTDOWN);
        registerReceiver(sistema, f, null, h);
        Registro.log(this, "SERVICIO", "onCreate\t" + Sonda.estado(this));
        h.post(tick);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String a = i == null ? "null(reinicio STICKY)" : String.valueOf(i.getAction());
        Registro.log(this, "SERVICIO", "onStartCommand\t" + a + "\tflags=" + flags);
        if (DIFERIDO.equals(a)) {
            Registro.log(this, "DIFERIDO", "programado en 10 s: ve a Inicio o abre otra app");
            h.postDelayed(() -> {
                long t0 = SystemClock.uptimeMillis();
                try {
                    startActivity(new Intent(this, BloqueoActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra("origen", "servicio").putExtra("t0", t0));
                    Registro.log(this, "DIFERIDO", "startActivity llamado t0=" + t0);
                } catch (Exception e) {
                    Registro.log(this, "DIFERIDO", "ERROR " + e);
                }
            }, 10000);
        } else if (RETENCION.equals(a)) {
            h.post(this::retencion);
        }
        return START_STICKY;
    }

    private void leerEventos() {
        SharedPreferences p = Sonda.prefs(this);
        long ahora = System.currentTimeMillis();
        long cursor = p.getLong("cursor", ahora - 600000);
        Set<String> borde = new HashSet<>(p.getStringSet("borde", Collections.<String>emptySet()));
        UsageStatsManager um = getSystemService(UsageStatsManager.class);
        // Se consulta con 2 min de solape para detectar eventos que llegan tarde
        UsageEvents ev = um.queryEvents(cursor - 120000, ahora);
        if (ev == null) { Registro.log(this, "EVENTOS", "consulta nula (usuario bloqueado o sin permiso)"); return; }
        UsageEvents.Event e = new UsageEvents.Event();
        long max = cursor;
        Set<String> enMax = new HashSet<>();
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e);
            long ts = e.getTimeStamp();
            String k = ts + "|" + e.getEventType() + "|" + e.getPackageName() + "|" + e.getClassName();
            boolean anterior = ts < cursor || (ts == cursor && borde.contains(k));
            if (anterior) {
                // Ya procesado antes, salvo que no lo hubieramos visto y sea posterior al arranque del servicio
                if (ts >= arranqueWall && !vistos.containsKey(k)) {
                    vistos.put(k, ts);
                    Registro.log(this, "EV", describir(e, ahora) + "\ttardio=1");
                }
                continue;
            }
            if (vistos.containsKey(k)) { Registro.log(this, "DUPLICADO", describir(e, ahora)); continue; }
            vistos.put(k, ts);
            Registro.log(this, "EV", describir(e, ahora) + "\ttardio=0");
            if (ts > max) { max = ts; enMax.clear(); }
            if (ts == max) enMax.add(k);
        }
        if (max > cursor) borde = enMax; else borde.addAll(enMax);
        if (max > cursor || !enMax.isEmpty()) p.edit().putLong("cursor", max).putStringSet("borde", borde).commit();
        for (Iterator<Map.Entry<String, Long>> it = vistos.entrySet().iterator(); it.hasNext(); )
            if (it.next().getValue() < ahora - 600000) it.remove();
    }

    private static String describir(UsageEvents.Event e, long ahora) {
        return Sonda.tipoEvento(e.getEventType()) + "\t" + e.getPackageName() + "\t" + e.getClassName()
                + "\tts=" + e.getTimeStamp() + "\t" + Registro.hora(e.getTimeStamp()) + "\tretraso_ms=" + (ahora - e.getTimeStamp());
    }

    /** Cuantos dias de eventos conserva el sistema. */
    private void retencion() {
        long ahora = System.currentTimeMillis();
        UsageEvents ev = getSystemService(UsageStatsManager.class).queryEvents(ahora - 60L * 86400000L, ahora);
        if (ev == null) { Registro.log(this, "RETENCION", "consulta nula"); return; }
        UsageEvents.Event e = new UsageEvents.Event();
        TreeMap<String, Integer> porDia = new TreeMap<>();
        long min = Long.MAX_VALUE; int total = 0;
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e);
            total++;
            min = Math.min(min, e.getTimeStamp());
            String d = Registro.hora(e.getTimeStamp()).substring(0, 10);
            Integer n = porDia.get(d);
            porDia.put(d, n == null ? 1 : n + 1);
        }
        Registro.log(this, "RETENCION", "eventos=" + total + "\tmas_antiguo=" + (total > 0 ? Registro.hora(min) : "-") + "\tdias=" + porDia.size());
        for (Map.Entry<String, Integer> d : porDia.entrySet()) Registro.log(this, "RETENCION", d.getKey() + "\t" + d.getValue());
    }

    @Override public void onTaskRemoved(Intent i) { Registro.log(this, "SERVICIO", "onTaskRemoved"); }

    @Override public void onDestroy() {
        Registro.log(this, "SERVICIO", "onDestroy");
        vivo = false;
        try { unregisterReceiver(sistema); } catch (Exception ignored) {}
        h.removeCallbacksAndMessages(null);
        hilo.quitSafely();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
