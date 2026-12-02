package com.gordillo.modos.engine;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Ejecutor de pruebas minimo, sin dependencias (no hace falta JUnit).
 * Ejecuta cada metodo publico estatico sin parametros cuyo nombre empiece por "prueba"
 * en las clases que se le pasan. Sale con codigo 1 si alguna falla.
 *
 * Uso (lo hace build.ps1):  java -cp build\pruebas com.gordillo.modos.engine.Ejecutor <clase> ...
 */
public final class Ejecutor {
    public static void main(String[] clases) throws Exception {
        int ok = 0, fallos = 0;
        for (String nombre : clases) {
            Class<?> k = Class.forName(nombre);
            for (Method m : k.getDeclaredMethods()) {
                if (!m.getName().startsWith("prueba") || !Modifier.isStatic(m.getModifiers()) || m.getParameterCount() != 0) continue;
                try {
                    m.invoke(null);
                    ok++;
                } catch (InvocationTargetException e) {
                    fallos++;
                    System.out.println("FALLA " + k.getSimpleName() + "." + m.getName() + ": " + e.getCause());
                }
            }
        }
        System.out.println("Pruebas: " + ok + " correctas, " + fallos + " fallidas");
        if (fallos > 0 || ok == 0) System.exit(1);
    }

    // ---- comprobaciones ----

    public static void igual(Object esperado, Object real) {
        if (esperado == null ? real != null : !esperado.equals(real))
            throw new AssertionError("esperado <" + esperado + "> pero fue <" + real + ">");
    }

    public static void cierto(boolean c, String que) {
        if (!c) throw new AssertionError(que);
    }

    public static void lanza(Class<? extends Throwable> tipo, Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            if (tipo.isInstance(t)) return;
            throw new AssertionError("esperaba " + tipo.getSimpleName() + " pero lanzo " + t);
        }
        throw new AssertionError("esperaba " + tipo.getSimpleName() + " y no lanzo nada");
    }
}
