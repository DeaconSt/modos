package com.gordillo.modos;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.widget.Switch;
import android.widget.TextView;

/** Paleta y piezas de interfaz compartidas. */
public class Ui {
    public static final int BG_TOP = 0xFF0E0D1A, BG_BOTTOM = 0xFF15112A;
    public static final int SURFACE = 0xFF1B1A2E, SURFACE_2 = 0xFF24223B, STROKE = 0x22FFFFFF;
    public static final int TEXT = 0xFFF4F3FF, TEXT_2 = 0xFFA9A6C8, TEXT_3 = 0xFF6F6C8F;

    // Colores por modo: [inicio, fin]
    public static int[] colores(String modo) {
        switch (modo) {
            case Modes.JUEGO: return new int[]{0xFF00C853, 0xFF00B8D4};
            case Modes.NOCHE: return new int[]{0xFF7C4DFF, 0xFFE040FB};
            default:          return new int[]{0xFF2979FF, 0xFF00B0FF};
        }
    }

    public static int icono(String modo) {
        switch (modo) {
            case Modes.JUEGO: return R.drawable.ic_game;
            case Modes.NOCHE: return R.drawable.ic_moon;
            default:          return R.drawable.ic_battery;
        }
    }

    public static String nombre(String modo) {
        switch (modo) {
            case Modes.JUEGO: return "Modo juego";
            case Modes.NOCHE: return "Modo noche";
            default:          return "Modo ahorro";
        }
    }

    public static int dp(Context c, float v) { return (int) (v * c.getResources().getDisplayMetrics().density); }

    public static void ventana(Activity a) {
        Window w = a.getWindow();
        w.setStatusBarColor(BG_TOP);
        w.setNavigationBarColor(BG_BOTTOM);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{BG_TOP, BG_BOTTOM});
        w.getDecorView().setBackground(g);
    }

    public static GradientDrawable superficie(Context c, int color, float radio, boolean borde) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radio));
        if (borde) g.setStroke(dp(c, 1), STROKE);
        return g;
    }

    public static GradientDrawable degradado(Context c, int[] cols, float radio) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, cols);
        g.setCornerRadius(dp(c, radio));
        return g;
    }

    public static GradientDrawable circulo(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    public static TextView texto(Context c, String s, float sp, int color, boolean negrita) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif" + (negrita ? "-medium" : ""), Typeface.NORMAL));
        if (negrita) t.setLetterSpacing(-0.01f);
        return t;
    }

    /** Efecto de pulsado: se encoge un poco. */
    public static void pulsable(View v) {
        v.setOnTouchListener((x, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN)
                x.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start();
            else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL)
                x.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
            return false;
        });
    }

    public static void tintar(Switch s, int acento) {
        int[][] st = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(st, new int[]{Color.WHITE, 0xFFB8B6D0}));
        s.setTrackTintList(new ColorStateList(st, new int[]{acento, 0xFF3A3856}));
    }

    /** Anillo de progreso para la bateria. */
    public static class Anillo extends View {
        private final Paint fondo = new Paint(Paint.ANTI_ALIAS_FLAG), arco = new Paint(Paint.ANTI_ALIAS_FLAG),
                txt = new Paint(Paint.ANTI_ALIAS_FLAG), sub = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float valor = 0, mostrado = 0;
        private int color = 0xFF00E676;
        private String subtitulo = "";

        public Anillo(Context c) {
            super(c);
            float w = dp(c, 10);
            fondo.setStyle(Paint.Style.STROKE); fondo.setStrokeWidth(w); fondo.setColor(0xFF2C2A47);
            arco.setStyle(Paint.Style.STROKE); arco.setStrokeWidth(w); arco.setStrokeCap(Paint.Cap.ROUND);
            txt.setColor(TEXT); txt.setTextAlign(Paint.Align.CENTER);
            txt.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            sub.setColor(TEXT_2); sub.setTextAlign(Paint.Align.CENTER);
        }

        public void set(int nivel, String subt) {
            valor = nivel;
            subtitulo = subt;
            color = nivel <= 20 ? 0xFFFF5252 : nivel <= 40 ? 0xFFFFB300 : 0xFF00E676;
            invalidate();
        }

        @Override protected void onDraw(Canvas cv) {
            if (Math.abs(mostrado - valor) > 0.5f) { mostrado += (valor - mostrado) * 0.18f; postInvalidateOnAnimation(); }
            else mostrado = valor;
            float pad = fondo.getStrokeWidth() / 2 + 2;
            r.set(pad, pad, getWidth() - pad, getHeight() - pad);
            cv.drawArc(r, 0, 360, false, fondo);
            arco.setColor(color);
            cv.drawArc(r, -90, 360 * mostrado / 100f, false, arco);
            txt.setTextSize(getHeight() * 0.26f);
            sub.setTextSize(getHeight() * 0.10f);
            float cy = getHeight() / 2f;
            cv.drawText(Math.round(mostrado) + "%", getWidth() / 2f, cy + txt.getTextSize() * 0.3f, txt);
            cv.drawText(subtitulo, getWidth() / 2f, cy + txt.getTextSize() * 0.3f + sub.getTextSize() * 1.6f, sub);
        }
    }
}
