package com.gordillo.modos.sonda;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Pantalla minima de la sonda: estado y las mismas acciones que el control por ADB. */
public class SondaActivity extends Activity {
    private TextView estado;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(32, 48, 32, 48);
        TextView t = new TextView(this);
        t.setText("Modos Sonda (fase 0)");
        t.setTextSize(24);
        l.addView(t);
        estado = new TextView(this);
        estado.setTextSize(13);
        estado.setPadding(0, 16, 0, 16);
        l.addView(estado);

        boton(l, "Iniciar servicio", v -> startForegroundService(new Intent(this, SondaService.class).setAction("manual")));
        boton(l, "Activar accesibilidad (Settings.Secure)", v -> Sonda.accesibilidad(this, true));
        boton(l, "Desactivar accesibilidad (Settings.Secure)", v -> Sonda.accesibilidad(this, false));
        boton(l, "Bloqueo de prueba: activar / desactivar", v -> {
            SharedPreferences p = Sonda.prefs(this);
            p.edit().putBoolean("bloqueo", !p.getBoolean("bloqueo", false)).commit();
            Registro.log(this, "UI", "bloqueo=" + p.getBoolean("bloqueo", false));
        });
        boton(l, "Modo de bloqueo: actividad / superposicion", v -> {
            SharedPreferences p = Sonda.prefs(this);
            String m = "actividad".equals(p.getString("modo_bloqueo", "actividad")) ? "superposicion" : "actividad";
            p.edit().putString("modo_bloqueo", m).commit();
            Registro.log(this, "UI", "modo_bloqueo=" + m);
        });
        boton(l, "Abrir pantalla de bloqueo desde el servicio en 10 s", v ->
                startForegroundService(new Intent(this, SondaService.class).setAction(SondaService.DIFERIDO)));
        boton(l, "Medir retencion de eventos", v ->
                startForegroundService(new Intent(this, SondaService.class).setAction(SondaService.RETENCION)));

        EditText marca = new EditText(this);
        marca.setHint("Texto del marcador (escenario)");
        l.addView(marca);
        boton(l, "Registrar marcador", v -> { Registro.log(this, "MARCA", marca.getText().toString()); marca.setText(""); });

        TextView ruta = new TextView(this);
        ruta.setTextSize(12);
        ruta.setText("Registro: " + getExternalFilesDir("diag"));
        l.addView(ruta);

        ScrollView sv = new ScrollView(this);
        sv.addView(l);
        setContentView(sv);
        startForegroundService(new Intent(this, SondaService.class).setAction("ui"));
    }

    @Override protected void onResume() {
        super.onResume();
        refrescar();
    }

    private void refrescar() { estado.setText(Sonda.estado(this).replace('\t', '\n')); }

    private void boton(LinearLayout l, String texto, View.OnClickListener cl) {
        Button b = new Button(this);
        b.setText(texto);
        b.setAllCaps(false);
        b.setOnClickListener(v -> { cl.onClick(v); estado.postDelayed(this::refrescar, 500); });
        l.addView(b);
    }
}
