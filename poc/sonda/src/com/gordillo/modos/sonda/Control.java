package com.gordillo.modos.sonda;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Control por ADB (protegido por WRITE_SECURE_SETTINGS en el manifiesto). Ejemplos:
 *   adb shell am broadcast -a com.gordillo.modos.sonda.MARCA -n com.gordillo.modos.sonda/.Control -e texto "E1 inicio"
 *   adb shell am broadcast -a com.gordillo.modos.sonda.BLOQUEO -n com.gordillo.modos.sonda/.Control --ez on true -e modo actividad
 *   adb shell am broadcast -a com.gordillo.modos.sonda.RESCATE -n com.gordillo.modos.sonda/.Control
 */
public class Control extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = String.valueOf(i.getAction());
        String accion = a.substring(a.lastIndexOf('.') + 1);
        SharedPreferences p = Sonda.prefs(c);
        switch (accion) {
            case "MARCA":
                Registro.log(c, "MARCA", String.valueOf(i.getStringExtra("texto")));
                break;
            case "RESCATE":
                p.edit().putBoolean("bloqueo", false).commit();
                Registro.log(c, "RESCATE", "bloqueo de prueba desactivado");
                break;
            case "BLOQUEO": {
                SharedPreferences.Editor ed = p.edit().putBoolean("bloqueo", i.getBooleanExtra("on", true));
                if (i.hasExtra("modo")) ed.putString("modo_bloqueo", i.getStringExtra("modo"));
                if (i.hasExtra("objetivos")) ed.putString("objetivos", i.getStringExtra("objetivos"));
                ed.commit();
                Registro.log(c, "CONTROL", "BLOQUEO\t" + Sonda.estado(c));
                break;
            }
            case "A11Y_ON": Sonda.accesibilidad(c, true); break;
            case "A11Y_OFF": Sonda.accesibilidad(c, false); break;
            case "RETENCION":
                c.startForegroundService(new Intent(c, SondaService.class).setAction(SondaService.RETENCION));
                break;
            case "DIFERIDO":
                c.startForegroundService(new Intent(c, SondaService.class).setAction(SondaService.DIFERIDO));
                break;
            case "ESTADO":
                Registro.log(c, "ESTADO", Sonda.estado(c));
                break;
            default:
                Registro.log(c, "CONTROL", "accion desconocida " + a);
        }
    }
}
