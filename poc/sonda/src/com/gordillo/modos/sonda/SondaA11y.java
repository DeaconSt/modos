package com.gordillo.modos.sonda;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Servicio de accesibilidad de la sonda.
 * Registra los cambios de ventana y, si el bloqueo de prueba esta activo, redirige la app objetivo
 * con una actividad o con una superposicion de accesibilidad, y mide la latencia.
 */
public class SondaA11y extends AccessibilityService {
    static volatile boolean conectado;

    private final Handler h = new Handler(Looper.getMainLooper());
    private long ultimoDisparo;
    private View overlay;

    private final Runnable vivo = new Runnable() {
        @Override public void run() {
            Registro.log(SondaA11y.this, "VIVO", "a11y");
            h.postDelayed(this, 60000);
        }
    };

    @Override protected void onServiceConnected() {
        conectado = true;
        Registro.log(this, "A11Y", "onServiceConnected");
        h.postDelayed(vivo, 60000);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        try {
            int t = e.getEventType();
            long lat = SystemClock.uptimeMillis() - e.getEventTime();
            if (t == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                Registro.log(this, "A11Y", "WINDOW_STATE\t" + e.getPackageName() + "\t" + e.getClassName() + "\tlat_ms=" + lat);
                if (e.getPackageName() != null) revisar(e.getPackageName().toString(), "state");
            } else if (t == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
                StringBuilder sb = new StringBuilder("WINDOWS\tlat_ms=").append(lat);
                Rect b = new Rect();
                for (AccessibilityWindowInfo w : getWindows()) {
                    AccessibilityNodeInfo r = w.getRoot();
                    String wp = r == null ? "?" : String.valueOf(r.getPackageName());
                    w.getBoundsInScreen(b);
                    sb.append("\t[").append(tipoVentana(w.getType())).append(' ').append(wp)
                            .append(w.isActive() ? " activa" : "").append(w.isFocused() ? " foco" : "")
                            .append(w.isInPictureInPictureMode() ? " pip" : "")
                            .append(' ').append(b.toShortString()).append(']');
                    if (r != null) { r.recycle(); revisar(wp, "windows"); }
                }
                Registro.log(this, "A11Y", sb.toString());
            }
        } catch (Throwable ex) {
            Registro.log(this, "ERROR", "a11y: " + ex);
        }
    }

    private void revisar(String pkg, String via) {
        SharedPreferences p = Sonda.prefs(this);
        if (!p.getBoolean("bloqueo", false) || !Sonda.objetivos(this).contains(pkg)) return;
        long ahora = SystemClock.uptimeMillis();
        if (ahora - ultimoDisparo < 1500) return;
        ultimoDisparo = ahora;
        String modo = p.getString("modo_bloqueo", "actividad");
        boolean home = performGlobalAction(GLOBAL_ACTION_HOME);
        Registro.log(this, "BLOQUEO", "disparo\tpkg=" + pkg + "\tvia=" + via + "\tmodo=" + modo + "\thome=" + home + "\tt0=" + ahora);
        if ("superposicion".equals(modo)) {
            mostrarOverlay(ahora);
        } else {
            try {
                startActivity(new Intent(this, BloqueoActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        .putExtra("origen", "a11y").putExtra("t0", ahora));
            } catch (Exception ex) {
                Registro.log(this, "BLOQUEO", "ERROR startActivity " + ex);
            }
        }
    }

    private void mostrarOverlay(final long t0) {
        if (overlay != null) return;
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setBackgroundColor(0xF0101018);
        TextView tv = new TextView(this);
        tv.setText("Bloqueo de prueba (superposicion de la sonda)");
        tv.setTextColor(0xFFFFFFFF);
        tv.setTextSize(20);
        l.addView(tv);
        Button bt = new Button(this);
        bt.setText("Cerrar");
        bt.setOnClickListener(v -> quitarOverlay());
        l.addView(bt);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.OPAQUE);
        try {
            getSystemService(WindowManager.class).addView(l, lp);
            overlay = l;
            l.post(() -> Registro.log(this, "BLOQUEO", "superposicion visible\tlat_ms=" + (SystemClock.uptimeMillis() - t0)));
        } catch (Exception ex) {
            Registro.log(this, "BLOQUEO", "ERROR superposicion " + ex);
        }
    }

    private void quitarOverlay() {
        if (overlay == null) return;
        try { getSystemService(WindowManager.class).removeView(overlay); } catch (Exception ignored) {}
        overlay = null;
        Registro.log(this, "BLOQUEO", "superposicion cerrada");
    }

    private static String tipoVentana(int t) {
        switch (t) {
            case AccessibilityWindowInfo.TYPE_APPLICATION: return "app";
            case AccessibilityWindowInfo.TYPE_INPUT_METHOD: return "teclado";
            case AccessibilityWindowInfo.TYPE_SYSTEM: return "sistema";
            case AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY: return "a11y_overlay";
            case AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER: return "divisor";
            default: return "tipo" + t;
        }
    }

    @Override public void onInterrupt() { Registro.log(this, "A11Y", "onInterrupt"); }

    @Override public boolean onUnbind(Intent i) {
        conectado = false;
        Registro.log(this, "A11Y", "onUnbind");
        return super.onUnbind(i);
    }

    @Override public void onDestroy() {
        conectado = false;
        h.removeCallbacksAndMessages(null);
        quitarOverlay();
        Registro.log(this, "A11Y", "onDestroy");
        super.onDestroy();
    }
}
