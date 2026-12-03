package com.gordillo.modos;

import android.app.AppOpsManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.Process;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Permisos y configuracion que necesita el bloqueo (fase 5).
 *  - Accesibilidad: se activa y se quita escribiendo Settings.Secure (Modos tiene WRITE_SECURE_SETTINGS; en EMUI
 *    funciona sin aviso, PoC A1). Solo se toca la entrada de Modos: las demas (la sonda) se conservan (D24, D25).
 *  - Acceso a uso: Modos no puede devolverselo; solo se comprueba (D7, D26).
 *  - Apps protegidas que no se pueden restringir (D27).
 * Nada de aqui lanza: un fallo se registra y se devuelve false.
 */
final class Reparacion {
    static final ComponentName GUARDIAN = new ComponentName("com.gordillo.modos", "com.gordillo.modos.GuardianService");

    private Reparacion() {}

    /** La entrada de Modos esta en enabled_accessibility_services y la accesibilidad esta encendida. */
    static boolean accesibilidadActiva(Context c) {
        try {
            if (Settings.Secure.getInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 1) return false;
            return contiene(Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES));
        } catch (Exception e) {
            return false;
        }
    }

    /** Anade Modos a la lista de accesibilidad (si faltaba) y la enciende. true si cambio algo. */
    static boolean activarAccesibilidad(Context c, String porque) {
        try {
            String lista = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            boolean cambia = false;
            if (!contiene(lista)) {
                String nueva = TextUtils.isEmpty(lista) ? GUARDIAN.flattenToString() : lista + ":" + GUARDIAN.flattenToString();
                Settings.Secure.putString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, nueva);
                cambia = true;
            }
            if (Settings.Secure.getInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 1) {
                Settings.Secure.putInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 1);
                cambia = true;
            }
            if (cambia) Diag.log(c, "REPARACION", "accesibilidad activada (" + porque + ")");
            return cambia;
        } catch (Exception e) {
            Diag.error(c, "REPARACION", "no se pudo activar la accesibilidad", e);
            return false;
        }
    }

    /** Quita solo la entrada de Modos; apaga la accesibilidad si no queda ningun servicio. */
    static void quitarAccesibilidad(Context c, String porque) {
        try {
            String lista = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (!contiene(lista)) return;
            StringBuilder sb = new StringBuilder();
            for (String s : lista.split(":")) {
                if (s.isEmpty() || GUARDIAN.equals(ComponentName.unflattenFromString(s))) continue;
                if (sb.length() > 0) sb.append(':');
                sb.append(s);
            }
            Settings.Secure.putString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, sb.toString());
            if (sb.length() == 0) Settings.Secure.putInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0);
            Diag.log(c, "REPARACION", "accesibilidad de Modos quitada (" + porque + ")");
        } catch (Exception e) {
            Diag.error(c, "REPARACION", "no se pudo quitar la accesibilidad", e);
        }
    }

    /** Deja el componente del Guardian en su estado por defecto (activo): la 3.6.1 lo desactivaba y reactivaba. */
    static void reactivarComponente(Context c) {
        try {
            android.content.pm.PackageManager pm = c.getPackageManager();
            if (pm.getComponentEnabledSetting(GUARDIAN) == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) return;
            pm.setComponentEnabledSetting(GUARDIAN, android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                    android.content.pm.PackageManager.DONT_KILL_APP);
            Diag.log(c, "REPARACION", "componente del guardian reactivado");
        } catch (Exception e) {
            Diag.error(c, "REPARACION", "no se pudo reactivar el componente del guardian", e);
        }
    }

    private static boolean contiene(String lista) {
        if (TextUtils.isEmpty(lista)) return false;
        for (String s : lista.split(":")) if (GUARDIAN.equals(ComponentName.unflattenFromString(s))) return true;
        return false;
    }

    /** Acceso a los datos de uso (appop GET_USAGE_STATS). */
    static boolean accesoUso(Context c) {
        try {
            AppOpsManager ao = c.getSystemService(AppOpsManager.class);
            int m = ao.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
            if (m == AppOpsManager.MODE_DEFAULT)
                return c.checkSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) == android.content.pm.PackageManager.PERMISSION_GRANTED;
            return m == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return true;   // si no se puede comprobar, no se bloquea todo por un fallo de la comprobacion
        }
    }

    /**
     * D27: Modos, la interfaz del sistema, los escritorios y los teclados activos. Ajustes no: su FallbackHome
     * responde a Inicio, pero solo se usa antes del primer desbloqueo, y restringir Ajustes esta permitido.
     */
    static Set<String> protegidas(Context c) {
        Set<String> s = new LinkedHashSet<>();
        s.add(c.getPackageName());
        s.add("com.android.systemui");
        try {
            for (ResolveInfo ri : c.getPackageManager().queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0))
                if (ri.activityInfo != null && !"com.android.settings".equals(ri.activityInfo.packageName))
                    s.add(ri.activityInfo.packageName);
        } catch (Exception ignored) {}
        try {
            for (InputMethodInfo im : c.getSystemService(InputMethodManager.class).getEnabledInputMethodList())
                s.add(im.getPackageName());
        } catch (Exception ignored) {}
        return s;
    }
}
