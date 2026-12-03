package com.gordillo.modos;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.WindowManager;

import com.gordillo.modos.engine.Instantanea;

/**
 * Lado del servicio en primer plano del bloqueo (fase 5). Vive en MonitorService, en el hilo principal.
 *
 *  - D24: con BLOQUEO (y LIMITES) encendido anade Modos a la accesibilidad; al apagarlo la quita.
 *  - D25: mientras el bloqueo siga encendido, si alguien desactiva la accesibilidad de Modos se vuelve a activar
 *    (se vigila el ajuste y se comprueba al arrancar el servicio). La salida es RESCATE por ADB (D8).
 *  - D26: respaldo mientras el Guardian no este conectado (p. ej. tras forzar la detencion y hasta que vuelve a
 *    vincularse): si el contador ve delante una app bloqueada, abre el escritorio y pone una superposicion normal de
 *    app (Modos tiene SYSTEM_ALERT_WINDOW). Detecta en <= 5 s (la cadencia del contador con algo delante).
 * Nada de aqui toca los modos; los fallos se capturan.
 */
final class ControlBloqueo implements Bloqueo.Bloqueador {
    private final Context c;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean activo;
    private ContentObserver vigia;
    private Superposicion respaldo;
    /** Instancia activa, para el aviso de desconexion del Guardian (mismo proceso, hilo principal). */
    private static ControlBloqueo actual;
    /** Margen para que el sistema vincule el Guardian por su cuenta (al desbloquear tarda 1-2,5 s). */
    static final long GRACIA_MS = 15000;
    private static final int ID_SIN_GUARDIAN = 998;
    private boolean avisado;
    private final Runnable vigilar = this::vigilarGuardian;

    ControlBloqueo(Context c) { this.c = c.getApplicationContext(); }

    /** Segun los interruptores; se llama al crear el servicio y al cambiar BLOQUEO o LIMITES. */
    void sincronizar() {
        boolean quiero = Funciones.activa(c, Funciones.BLOQUEO) && Funciones.activa(c, Funciones.LIMITES);
        if (quiero && !activo) {
            activo = true;
            actual = this;
            Reparacion.reactivarComponente(c);   // la 3.6.1 lo desactivaba y reactivaba; por si quedo desactivado
            Reparacion.activarAccesibilidad(c, "bloqueo encendido");
            vigia = new ContentObserver(h) {
                @Override public void onChange(boolean propio, Uri uri) { revisarAccesibilidad(); }
            };
            c.getContentResolver().registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, vigia);
            c.getContentResolver().registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ACCESSIBILITY_ENABLED), false, vigia);
            Bloqueo.escuchar(this);
            Diag.log(c, "BLOQUEO", "control iniciado guardian=" + GuardianService.conectado() + " uso=" + Reparacion.accesoUso(c));
            alCambiar(Bloqueo.actual());
            programarVigilancia();
        } else if (!quiero && activo) {
            parar();
            Reparacion.quitarAccesibilidad(c, "bloqueo apagado");
            Diag.log(c, "BLOQUEO", "control detenido");
        } else if (!quiero) {
            Reparacion.quitarAccesibilidad(c, "bloqueo apagado");   // sin efecto si no estaba
        }
    }

    /** Deja de vigilar sin tocar la accesibilidad (al destruirse el servicio). */
    void parar() {
        activo = false;
        if (actual == this) actual = null;
        h.removeCallbacks(vigilar);
        avisoSinGuardian(false);
        if (vigia != null) try { c.getContentResolver().unregisterContentObserver(vigia); } catch (Exception ignored) {}
        vigia = null;
        Bloqueo.dejar(this);
        quitarRespaldo();
    }

    private void revisarAccesibilidad() {
        try {
            if (activo && !Reparacion.accesibilidadActiva(c)) {
                Reparacion.activarAccesibilidad(c, "desactivada desde fuera");
                programarVigilancia();
            }
        } catch (Throwable t) {
            Diag.error(c, "REPARACION", "fallo al revisar la accesibilidad", t);
        }
    }

    /** Lo llama el Guardian al desvincularse (en el hilo principal). */
    static void guardianDesconectado() {
        ControlBloqueo cb = actual;
        if (cb != null && cb.activo) cb.programarVigilancia();
    }

    private void programarVigilancia() {
        h.removeCallbacks(vigilar);
        h.postDelayed(vigilar, GRACIA_MS);
    }

    /**
     * Si tras el margen la accesibilidad de Modos esta activa pero el Guardian no esta conectado, la conexion del
     * sistema se ha quedado muerta (p. ej. tras forzar la detencion). En Android 10 la app no puede deshacerlo (se
     * probo a cambiar el componente, la lista y la accesibilidad general): solo reiniciar o actualizar. Se registra y
     * se avisa con una notificacion fija; mientras tanto bloquea el respaldo (D26). Sin temporizador periodico: solo se
     * programa al iniciar el control, al reparar la accesibilidad y al desconectarse el Guardian; el aviso se quita
     * cuando el Guardian se conecta.
     */
    private void vigilarGuardian() {
        try {
            if (!activo || GuardianService.conectado()) return;
            if (!Reparacion.accesibilidadActiva(c)) return;   // la repara el vigia, que vuelve a programar esto
            Diag.log(c, "REPARACION", "guardian sin vincular tras " + (GRACIA_MS / 1000) + " s; sigue el respaldo, hace falta reiniciar");
            avisoSinGuardian(true);
        } catch (Throwable t) {
            Diag.error(c, "REPARACION", "fallo al vigilar el guardian", t);
        }
    }

    /** Lo llama el Guardian al conectarse (en el hilo principal). */
    static void guardianConectado() {
        ControlBloqueo cb = actual;
        if (cb != null) { cb.h.removeCallbacks(cb.vigilar); cb.avisoSinGuardian(false); }
    }

    private void avisoSinGuardian(boolean mostrar) {
        try {
            if (mostrar == avisado) return;
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (!mostrar) {
                nm.cancel(ID_SIN_GUARDIAN);
                avisado = false;
                Diag.log(c, "REPARACION", "guardian vinculado; aviso quitado");
                return;
            }
            nm.createNotificationChannel(new NotificationChannel("limites", "Limites de uso", NotificationManager.IMPORTANCE_DEFAULT));
            nm.notify(ID_SIN_GUARDIAN, new Notification.Builder(c, "limites").setSmallIcon(R.drawable.ic_timer)
                    .setContentTitle("Bloqueo inmediato no disponible")
                    .setContentText("Reinicia la tablet. Mientras tanto las apps se bloquean en unos segundos")
                    .setOngoing(true).build());
            avisado = true;
        } catch (Exception e) {
            Diag.error(c, "REPARACION", "no se pudo avisar del guardian", e);
        }
    }

    /** Respaldo sin accesibilidad (D26). */
    @Override public void alCambiar(Instantanea i) {
        if (!activo) return;
        try {
            if (GuardianService.conectado()) { quitarRespaldo(); return; }
            if (i == null) return;
            if (respaldo != null && respaldo.visible()) {
                Instantanea.App a = i.app(respaldo.paquete());
                if (a == null) quitarRespaldo(); else respaldo.mostrar(a);
            }
            for (String p : i.bloqueadasDelante()) {
                if (respaldo == null)
                    respaldo = new Superposicion(c, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, new Superposicion.Acciones() {
                        @Override public void entendido() { quitarRespaldo(); }
                        @Override public void abrir(Intent x) {
                            quitarRespaldo();
                            try { c.startActivity(x); } catch (Exception e) { Diag.error(c, "BLOQUEO", "respaldo: no se pudo abrir " + x, e); }
                        }
                    });
                boolean home = false;
                try {
                    c.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    home = true;
                } catch (Exception e) { Diag.error(c, "BLOQUEO", "respaldo: no se pudo abrir el escritorio", e); }
                boolean ok = Settings.canDrawOverlays(c) && respaldo.mostrar(i.app(p));
                Diag.log(c, "BLOQUEO", p + " via=respaldo home=" + home + " superposicion=" + ok + " motivo=" + i.app(p).motivo);
                break;
            }
        } catch (Throwable t) {
            Diag.error(c, "BLOQUEO", "fallo en el respaldo", t);
        }
    }

    private void quitarRespaldo() { if (respaldo != null) respaldo.quitar(); }
}
