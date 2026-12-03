package com.gordillo.modos;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.gordillo.modos.engine.Ciclo;
import com.gordillo.modos.engine.ConfigRestringida;
import com.gordillo.modos.engine.Configuracion;
import com.gordillo.modos.engine.MotorCiclos;
import com.gordillo.modos.engine.ReconstructorSesiones;
import com.gordillo.modos.engine.ReconstructorSesiones.SesionAbierta;
import com.gordillo.modos.engine.Reloj;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.gordillo.modos.ContadorLimites.seg;

/**
 * Configuracion del sistema de limites y consulta de su estado (sin interfaz hasta la fase 6; se usa desde Rescate
 * y desde LimitesActivity). Solo escribe la configuracion DESEADA, validada con engine.Configuracion; los ciclos los
 * escribe unicamente el contador, que congela la configuracion al empezar cada ciclo (D4).
 * Todo se hace con el mismo cerrojo que el contador (que puede cerrar la base). Cada cambio avisa al contador, que
 * recarga su estado en memoria. Devuelve un texto que empieza por "RECHAZADO" si no se aplica.
 */
final class ControlLimites {
    private ControlLimites() {}

    // ---- entradas: cerrojo + aviso al contador (dentro del cerrojo, para que no escriba con el estado viejo) ----

    static String observar(Context c, Collection<String> paquetes) {
        synchronized (ContadorLimites.CERROJO) { try { return observarSin(c, paquetes); } finally { ContadorLimites.configCambiada(); } }
    }

    static String restringir(Context c, String paquete, long limiteMs, long esperaMs, Map<String, Long> reglas) {
        synchronized (ContadorLimites.CERROJO) { try { return restringirSin(c, paquete, limiteMs, esperaMs, reglas); } finally { ContadorLimites.configCambiada(); } }
    }

    static String quitar(Context c, String paquete) {
        synchronized (ContadorLimites.CERROJO) { try { return quitarSin(c, paquete); } finally { ContadorLimites.configCambiada(); } }
    }

    static String habito(Context c, String paquete, boolean poner) {
        synchronized (ContadorLimites.CERROJO) { try { return habitoSin(c, paquete, poner); } finally { ContadorLimites.configCambiada(); } }
    }

    static String regla(Context c, String restringida, String habito, long objetivoMs) {
        synchronized (ContadorLimites.CERROJO) { try { return reglaSin(c, restringida, habito, objetivoMs); } finally { ContadorLimites.configCambiada(); } }
    }

    // ---- interfaz (fase 6) ----

    /** Alta o cambio desde la app: los rangos de D34 y, despues, la misma validacion que por ADB. */
    static String restringirUi(Context c, String paquete, long limiteMs, long esperaMs, Map<String, Long> reglas) {
        String rango = Configuracion.validarRangos(new ConfigRestringida(paquete, limiteMs, esperaMs, reglas));
        return registrarUi(c, rango != null ? "RECHAZADO: " + rango : restringir(c, paquete, limiteMs, esperaMs, reglas));
    }

    static String quitarUi(Context c, String paquete) { return registrarUi(c, quitar(c, paquete)); }

    static String habitoUi(Context c, String paquete, boolean poner) { return registrarUi(c, habito(c, paquete, poner)); }

    /** Los cambios hechos desde la app quedan en Diag igual que los de ADB (Rescate), marcados como de la app. */
    private static String registrarUi(Context c, String r) {
        Diag.log(c, "CONFIG", "desde la app: " + r);
        return r;
    }

    /** D35: apagar `limites` o `bloqueo` desde la app solo sin ninguna app bloqueada. Encender, siempre. */
    static String ponerFuncionUi(Context c, String f, boolean on) {
        synchronized (ContadorLimites.CERROJO) {
            if (!on) {
                String error = Configuracion.validarApagar(ciclos(LimitesDb.get(c).getReadableDatabase()));
                if (error != null) { Diag.log(c, "FUNCION", "RECHAZADO desde la app: " + f + "=false (" + error + ")"); return "RECHAZADO: " + error; }
            }
        }
        return Funciones.poner(c, f, on) ? null : "RECHAZADO: " + f + " necesita los limites activos";
    }

    /** Estado de una app restringida para la interfaz. */
    static final class VistaApp {
        String paquete;
        boolean conCiclo, bloqueada, enUso, pendiente;
        boolean sinUso;   // sin acceso a datos de uso: no se cuenta y queda bloqueada (D7/D26)
        int ciclo;
        long consumo, limite, espera, restante, finWall;
        Map<String, Long> reglas = new LinkedHashMap<>(), progreso = new LinkedHashMap<>();
        Set<String> cumplidas = new LinkedHashSet<>();
        ConfigRestringida deseada;
    }

    static final class Vista {
        final List<VistaApp> apps = new ArrayList<>();
        final List<String> habitos = new ArrayList<>();
        boolean hayBloqueadas;
    }

    static Vista vista(Context c) {
        synchronized (ContadorLimites.CERROJO) {
            Vista v = new Vista();
            SQLiteDatabase db = LimitesDb.get(c).getReadableDatabase();
            Reloj reloj = ContadorLimites.reloj(c);
            Map<String, SesionAbierta> abiertas = new LinkedHashMap<>();
            for (SesionAbierta a : ContadorLimites.abiertas(db)) abiertas.put(a.paquete, a);
            Map<String, Ciclo> ciclos = ciclos(db);
            boolean sinUso = !Reparacion.accesoUso(c);
            for (ConfigRestringida d : ContadorLimites.deseada(db, null).values()) {
                VistaApp a = new VistaApp();
                a.paquete = d.paquete;
                a.deseada = d;
                a.sinUso = sinUso;
                Ciclo k = ciclos.get(d.paquete);
                ConfigRestringida cfg = k != null ? k.config : d;
                a.limite = cfg.limiteMs;
                a.espera = cfg.esperaMs;
                a.reglas.putAll(cfg.reglas);
                if (k != null) {
                    a.conCiclo = true;
                    a.ciclo = k.numero;
                    a.consumo = k.consumo;
                    a.bloqueada = k.estado == Ciclo.Estado.BLOQUEADO;
                    a.pendiente = !k.config.equals(d);
                    for (String h : cfg.reglas.keySet()) a.progreso.put(h, k.progreso(h));
                    a.cumplidas.addAll(k.cumplidas);
                    if (a.bloqueada) {
                        a.restante = k.esperaRestante(reloj);
                        a.finWall = reloj.wall + a.restante;
                        v.hayBloqueadas = true;
                    } else {
                        SesionAbierta s = abiertas.get(d.paquete);
                        long desde = s != null && s.pausa == ReconstructorSesiones.SIN_PAUSA ? s.inicio : -1;
                        a.enUso = desde >= 0;
                        a.restante = MotorCiclos.restante(k, desde, reloj.wall);
                        a.consumo = Math.max(0, a.limite - a.restante);
                    }
                } else {
                    a.restante = a.limite;
                }
                v.apps.add(a);
            }
            v.habitos.addAll(ContadorLimites.habitos(db));
            return v;
        }
    }

    static List<String> estado(Context c) {
        synchronized (ContadorLimites.CERROJO) { return estadoSin(c); }
    }

    static List<String> transiciones(Context c, int n) {
        synchronized (ContadorLimites.CERROJO) { return transicionesSin(c, n); }
    }

    /** Sustituye la lista de observadas. Las nuevas cuentan desde ahora (D5); las quitadas conservan sus intervalos. */
    private static String observarSin(Context c, Collection<String> paquetes) {
        synchronized (ContadorLimites.CERROJO) {
            SQLiteDatabase db = LimitesDb.get(c).getWritableDatabase();
            long ahora = System.currentTimeMillis();
            Set<String> antes = ContadorLimites.observadas(db).keySet(), nuevas = new LinkedHashSet<>(paquetes);
            List<String> altas = new ArrayList<>(), bajas = new ArrayList<>();
            db.beginTransaction();
            try {
                for (String p : antes) if (!nuevas.contains(p)) { db.delete("observada", "paquete=?", new String[]{p}); bajas.add(p); }
                for (String p : nuevas) if (!antes.contains(p)) {
                    ContentValues v = new ContentValues();
                    v.put("paquete", p);
                    v.put("desde_wall", ahora);
                    db.insert("observada", null, v);
                    altas.add(p);
                }
                asegurarCursor(db, ahora);
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            return "observadas=" + nuevas + " altas=" + altas + " bajas=" + bajas;
        }
    }

    /** Alta de una app restringida o cambio de su limite y espera (se aplica en el siguiente ciclo). */
    /** reglas: null conserva las que haya; si no, las sustituye (en un alta, el primer ciclo ya las congela). */
    private static String restringirSin(Context c, String paquete, long limiteMs, long esperaMs, Map<String, Long> reglas) {
        if (paquete == null || paquete.isEmpty() || limiteMs <= 0 || esperaMs <= 0)
            return "RECHAZADO: hace falta paquete, limite_ms > 0 y espera_ms > 0";
        synchronized (ContadorLimites.CERROJO) {
            SQLiteDatabase db = LimitesDb.get(c).getWritableDatabase();
            Map<String, ConfigRestringida> actual = ContadorLimites.deseada(db, null);
            ConfigRestringida antes = actual.get(paquete);
            if (antes == null) {
                String protegida = Configuracion.validarNoProtegida(paquete, Reparacion.protegidas(c));   // D27
                if (protegida != null) return "RECHAZADO: " + protegida;
            }
            ConfigRestringida nueva = new ConfigRestringida(paquete, limiteMs, esperaMs, reglas != null ? reglas : antes == null ? null : antes.reglas);
            String error = Configuracion.validarRestringida(nueva, actual, ContadorLimites.habitos(db), ciclos(db));
            if (error != null) return "RECHAZADO: " + error;
            long ahora = System.currentTimeMillis();
            db.beginTransaction();
            try {
                ContentValues v = new ContentValues();
                v.put("limite_ms", limiteMs);
                v.put("espera_ms", esperaMs);
                if (antes == null) {
                    v.put("paquete", paquete);
                    v.put("alta_wall", ahora);
                    db.insert("restringida", null, v);
                } else {
                    db.update("restringida", v, "paquete=?", new String[]{paquete});
                }
                if (reglas != null) {
                    db.delete("regla", "restringida=?", new String[]{paquete});
                    for (Map.Entry<String, Long> r : nueva.reglas.entrySet()) {
                        ContentValues rv = new ContentValues();
                        rv.put("restringida", paquete);
                        rv.put("habito", r.getKey());
                        rv.put("objetivo_ms", r.getValue());
                        db.insert("regla", null, rv);
                    }
                }
                asegurarCursor(db, ahora);
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            String aviso = Configuracion.avisoReglas(nueva);
            return (antes == null ? "alta " : "cambio (siguiente ciclo) ") + nueva + (aviso == null ? "" : "; " + aviso);
        }
    }

    private static String quitarSin(Context c, String paquete) {
        synchronized (ContadorLimites.CERROJO) {
            SQLiteDatabase db = LimitesDb.get(c).getWritableDatabase();
            String error = Configuracion.validarQuitarRestringida(paquete, ciclos(db));
            if (error != null) return "RECHAZADO: " + error;
            db.beginTransaction();
            try {
                int n = db.delete("restringida", "paquete=?", new String[]{paquete});
                db.delete("regla", "restringida=?", new String[]{paquete});
                db.setTransactionSuccessful();
                return n == 0 ? "RECHAZADO: " + paquete + " no esta restringida" : "baja " + paquete;
            } finally {
                db.endTransaction();
            }
        }
    }

    private static String habitoSin(Context c, String paquete, boolean poner) {
        synchronized (ContadorLimites.CERROJO) {
            SQLiteDatabase db = LimitesDb.get(c).getWritableDatabase();
            Map<String, ConfigRestringida> actual = ContadorLimites.deseada(db, null);
            String error = poner ? Configuracion.validarHabito(paquete, actual)
                    : Configuracion.validarQuitarHabito(paquete, actual, ciclos(db));
            if (error != null) return "RECHAZADO: " + error;
            db.beginTransaction();
            try {
                if (poner) {
                    ContentValues v = new ContentValues();
                    v.put("paquete", paquete);
                    db.insertWithOnConflict("habito", null, v, SQLiteDatabase.CONFLICT_IGNORE);
                } else {
                    db.delete("habito", "paquete=?", new String[]{paquete});
                    db.delete("regla", "habito=?", new String[]{paquete});
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            return (poner ? "habito anadido " : "habito quitado ") + paquete;
        }
    }

    /** Pone (objetivo > 0) o quita (objetivo 0) la regla (restringida, habito). */
    private static String reglaSin(Context c, String restringida, String habito, long objetivoMs) {
        synchronized (ContadorLimites.CERROJO) {
            SQLiteDatabase db = LimitesDb.get(c).getWritableDatabase();
            Map<String, ConfigRestringida> actual = ContadorLimites.deseada(db, null);
            ConfigRestringida antes = actual.get(restringida);
            if (antes == null) return "RECHAZADO: " + restringida + " no esta restringida";
            Map<String, Long> reglas = new LinkedHashMap<>(antes.reglas);
            if (objetivoMs > 0) reglas.put(habito, objetivoMs); else reglas.remove(habito);
            String error = Configuracion.validarRestringida(antes.conReglas(reglas), actual, ContadorLimites.habitos(db), ciclos(db));
            if (error != null) return "RECHAZADO: " + error;
            db.beginTransaction();
            try {
                db.delete("regla", "restringida=? AND habito=?", new String[]{restringida, habito});
                if (objetivoMs > 0) {
                    ContentValues v = new ContentValues();
                    v.put("restringida", restringida);
                    v.put("habito", habito);
                    v.put("objetivo_ms", objetivoMs);
                    db.insert("regla", null, v);
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            String aviso = Configuracion.avisoReglas(antes.conReglas(reglas));
            return "regla " + restringida + " / " + habito + " = " + objetivoMs + " ms (siguiente ciclo)"
                    + (aviso == null ? "" : "; " + aviso);
        }
    }

    /** Totales de las observadas, ciclos de las restringidas y datos del contador; una linea por dato. */
    private static List<String> estadoSin(Context c) {
        List<String> r = new ArrayList<>();
        SQLiteDatabase db = LimitesDb.get(c).getReadableDatabase();
        Reloj reloj = ContadorLimites.reloj(c);
        long ahora = reloj.wall;
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0);
        long medianoche = cal.getTimeInMillis();
        Map<String, SesionAbierta> abiertas = new LinkedHashMap<>();
        for (SesionAbierta a : ContadorLimites.abiertas(db)) abiertas.put(a.paquete, a);

        Map<String, Long> obs = ContadorLimites.observadas(db);
        for (Map.Entry<String, Long> o : obs.entrySet()) {
            String p = o.getKey();
            long total = 0, hoy = 0, n = 0;
            try (Cursor k = db.rawQuery("SELECT inicio_wall, fin_wall FROM intervalo WHERE paquete=?", new String[]{p})) {
                while (k.moveToNext()) {
                    long a = Math.max(k.getLong(0), o.getValue()), b = k.getLong(1);
                    if (b <= a) continue;
                    total += b - a;
                    hoy += Math.max(0, b - Math.max(a, medianoche));
                    n++;
                }
            }
            String abierta = "no";
            SesionAbierta a = abiertas.get(p);
            if (a != null) {
                long ini = Math.max(a.inicio, o.getValue()), fin = Math.max(ini, a.finProvisional(ahora));
                abierta = "desde " + a.inicio + " lleva " + seg(fin - ini) + (a.pausa != ReconstructorSesiones.SIN_PAUSA ? " (pausada)" : "");
                hoy += Math.max(0, fin - Math.max(ini, medianoche));
                total += fin - ini;
            }
            r.add("observada " + p + " desde=" + o.getValue() + " hoy=" + seg(hoy) + " total=" + seg(total) + " sesiones=" + n + " abierta=" + abierta);
        }

        Map<String, ConfigRestringida> deseada = ContadorLimites.deseada(db, null);
        Map<String, Ciclo> ciclos = ciclos(db);
        for (ConfigRestringida d : deseada.values()) {
            Ciclo k = ciclos.get(d.paquete);
            if (k == null) { r.add("restringida " + d.paquete + " sin ciclo todavia (" + d + ")"); continue; }
            SesionAbierta a = abiertas.get(d.paquete);
            long desde = a != null && a.pausa == ReconstructorSesiones.SIN_PAUSA ? a.inicio : -1;
            StringBuilder sb = new StringBuilder("restringida " + d.paquete + " ciclo=" + k.numero + " " + k.estado
                    + " consumo=" + seg(k.consumo) + "/" + seg(k.config.limiteMs));
            if (k.estado == Ciclo.Estado.BLOQUEADO)
                sb.append(" bloqueadoEn=").append(k.bloqueadoEn).append(" espera_restante=").append(seg(k.esperaRestante(reloj)))
                        .append("/").append(seg(k.config.esperaMs));
            else
                sb.append(" restante=").append(seg(MotorCiclos.restante(k, desde, ahora))).append(desde >= 0 ? " (en uso)" : "");
            if (!k.config.equals(d)) sb.append(" pendiente_siguiente_ciclo=[").append(d).append("]");
            if (!k.config.reglas.isEmpty()) {
                // Progreso confirmado por regla (solo avanza durante el bloqueo); "ok" si ya se anuncio cumplida
                sb.append(" reglas=");
                boolean primera = true;
                for (Map.Entry<String, Long> e : k.config.reglas.entrySet()) {
                    sb.append(primera ? "" : ",").append(e.getKey()).append(':').append(seg(k.progreso(e.getKey())))
                            .append('/').append(seg(e.getValue())).append(k.cumplidas.contains(e.getKey()) ? "(cumplida)" : "");
                    primera = false;
                }
            }
            r.add(sb.toString());
        }
        Set<String> habitos = ContadorLimites.habitos(db);
        if (!habitos.isEmpty()) r.add("habitos=" + habitos);
        if (obs.isEmpty() && deseada.isEmpty()) r.add("sin apps observadas ni restringidas");
        r.add("cursor_ts=" + ContadorLimites.meta(db, "cursor_ts", "-") + " latido_wall=" + ContadorLimites.meta(db, "latido_wall", "-")
                + " pulso=" + ContadorLimites.pulso(db) + " reloj=" + reloj + " abiertas=" + abiertas.keySet());
        // Fase 5: estado del bloqueo real
        r.add("bloqueo=" + Funciones.activa(c, Funciones.BLOQUEO) + " guardian=" + GuardianService.conectado()
                + " accesibilidad=" + Reparacion.accesibilidadActiva(c) + " uso=" + Reparacion.accesoUso(c)
                + " instantanea=" + Bloqueo.actual());
        return r;
    }

    /** Ultimas transiciones registradas, de la mas reciente a la mas antigua. */
    private static List<String> transicionesSin(Context c, int n) {
        List<String> r = new ArrayList<>();
        SQLiteDatabase db = LimitesDb.get(c).getReadableDatabase();
        try (Cursor k = db.rawQuery("SELECT paquete, ciclo, tipo, wall, detectada_wall, detalle FROM transicion ORDER BY id DESC LIMIT " + n, null)) {
            while (k.moveToNext())
                r.add(k.getString(2) + " " + k.getString(0) + " #" + k.getInt(1) + " @" + k.getLong(3)
                        + " (detectada +" + seg(k.getLong(4) - k.getLong(3)) + ") " + k.getString(5));
        }
        return r;
    }

    private static Map<String, Ciclo> ciclos(SQLiteDatabase db) {
        Map<String, Ciclo> m = new LinkedHashMap<>();
        for (Ciclo k : ContadorLimites.ciclos(db)) m.put(k.paquete, k);
        return m;
    }

    private static void asegurarCursor(SQLiteDatabase db, long ahora) {
        if (ContadorLimites.meta(db, "cursor_ts", null) == null)
            ContadorLimites.ponerMeta(db, "cursor_ts", String.valueOf(ahora - ContadorLimites.VENTANA_INICIAL_MS));
    }
}
