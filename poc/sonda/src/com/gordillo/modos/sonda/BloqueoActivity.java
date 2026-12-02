package com.gordillo.modos.sonda;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Pantalla de bloqueo de prueba. Solo registra cuanto tarda en aparecer. */
public class BloqueoActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        medir("onCreate", getIntent());
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setBackgroundColor(0xFF101018);
        TextView tv = new TextView(this);
        tv.setText("Bloqueo de prueba (actividad de la sonda)");
        tv.setTextColor(0xFFFFFFFF);
        tv.setTextSize(20);
        l.addView(tv);
        Button bt = new Button(this);
        bt.setText("Ir a Inicio");
        bt.setOnClickListener(v -> irAInicio());
        l.addView(bt);
        setContentView(l);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        medir("onNewIntent", i);
    }

    @Override protected void onResume() {
        super.onResume();
        medir("onResume", getIntent());
    }

    @Override public void onBackPressed() { irAInicio(); }

    private void irAInicio() {
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }

    private void medir(String fase, Intent i) {
        long t0 = i == null ? -1 : i.getLongExtra("t0", -1);
        String origen = i == null ? "?" : i.getStringExtra("origen");
        Registro.log(this, "BLOQUEO", "actividad " + fase + "\torigen=" + origen
                + "\tlat_ms=" + (t0 > 0 ? SystemClock.uptimeMillis() - t0 : -1));
    }
}
