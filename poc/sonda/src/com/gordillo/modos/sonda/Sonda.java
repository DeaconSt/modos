package com.gordillo.modos.sonda;

import android.app.AppOpsManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.PowerManager;
import android.os.Process;
import android.provider.Settings;

import java.util.HashSet;
import java.util.Set;

/** Utilidades comunes de la sonda. */
final class Sonda {
    static final String TIKTOK = "com.zhiliaoapp.musically";

    private Sonda() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("sonda", Context.MODE_PRIVATE); }

    /** Paquetes que dispara el bloqueo de prueba (separados por coma). Por defecto TikTok. */
    static Set<String> objetivos(Context c) {
        Set<String> s = new HashSet<>();
        for (String p : prefs(c).getString("objetivos", TIKTOK).split(",")) if (!p.trim().isEmpty()) s.add(p.trim());
        return s;
    }

    /** Activa o desactiva el servicio de accesibilidad escribiendo Settings.Secure (necesita WRITE_SECURE_SETTINGS). */
    static void accesibilidad(Context c, boolean on) {
        ContentResolver cr = c.getContentResolver();
        String comp = new ComponentName(c, SondaA11y.class).flattenToString();
        String antes = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        StringBuilder nuevo = new StringBuilder();
        if (antes != null) {
            for (String s : antes.split(":")) {
                if (s.isEmpty() || s.equalsIgnoreCase(comp)) continue;
                if (nuevo.length() > 0) nuevo.append(':');
                nuevo.append(s);
            }
        }
        if (on) { if (nuevo.length() > 0) nuevo.append(':'); nuevo.append(comp); }
        try {
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, nuevo.toString());
            if (on) Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
            Registro.log(c, "A11Y_CFG", (on ? "activar" : "desactivar") + "\tantes=" + antes
                    + "\tdespues=" + Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                    + "\taccessibility_enabled=" + Settings.Secure.getInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, -1));
        } catch (SecurityException e) {
            Registro.log(c, "A11Y_CFG", "ERROR sin WRITE_SECURE_SETTINGS: " + e.getMessage());
        }
    }

    static String estado(Context c) {
        AppOpsManager ao = c.getSystemService(AppOpsManager.class);
        int uso = ao.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
        boolean wss = c.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED;
        PowerManager pm = c.getSystemService(PowerManager.class);
        SharedPreferences p = prefs(c);
        return "uso=" + (uso == AppOpsManager.MODE_ALLOWED ? "si" : "NO(" + uso + ")")
                + "\tsuperposicion=" + (Settings.canDrawOverlays(c) ? "si" : "NO")
                + "\twrite_secure=" + (wss ? "si" : "NO")
                + "\tsin_optim_bateria=" + (pm.isIgnoringBatteryOptimizations(c.getPackageName()) ? "si" : "NO")
                + "\tservicio=" + (SondaService.vivo ? "vivo" : "parado")
                + "\ta11y_conectado=" + (SondaA11y.conectado ? "si" : "NO")
                + "\ta11y_setting=" + Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                + "\tbloqueo=" + p.getBoolean("bloqueo", false) + "/" + p.getString("modo_bloqueo", "actividad")
                + "\tobjetivos=" + objetivos(c);
    }

    static String tipoEvento(int t) {
        switch (t) {
            case 1: return "ACTIVITY_RESUMED";
            case 2: return "ACTIVITY_PAUSED";
            case 3: return "END_OF_DAY";
            case 4: return "CONTINUE_PREVIOUS_DAY";
            case 5: return "CONFIGURATION_CHANGE";
            case 6: return "SYSTEM_INTERACTION";
            case 7: return "USER_INTERACTION";
            case 8: return "SHORTCUT_INVOCATION";
            case 9: return "CHOOSER_ACTION";
            case 10: return "NOTIFICATION_SEEN";
            case 11: return "STANDBY_BUCKET_CHANGED";
            case 12: return "NOTIFICATION_INTERRUPTION";
            case 13: return "SLICE_PINNED_PRIV";
            case 14: return "SLICE_PINNED";
            case 15: return "SCREEN_INTERACTIVE";
            case 16: return "SCREEN_NON_INTERACTIVE";
            case 17: return "KEYGUARD_SHOWN";
            case 18: return "KEYGUARD_HIDDEN";
            case 19: return "FOREGROUND_SERVICE_START";
            case 20: return "FOREGROUND_SERVICE_STOP";
            case 21: return "CONTINUING_FOREGROUND_SERVICE";
            case 22: return "ROLLOVER_FOREGROUND_SERVICE";
            case 23: return "ACTIVITY_STOPPED";
            case 24: return "ACTIVITY_DESTROYED";
            case 25: return "FLUSH_TO_DISK";
            case 26: return "DEVICE_SHUTDOWN";
            case 27: return "DEVICE_STARTUP";
            default: return "TIPO_" + t;
        }
    }
}
