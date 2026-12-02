package com.gordillo.modos;

import android.content.Context;

/** Version instalada, para el diagnostico. */
final class BuildInfo {
    private BuildInfo() {}

    static String version(Context c) {
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionName + "(" + pi.getLongVersionCode() + ")";
        } catch (Exception e) {
            return "?";
        }
    }
}
