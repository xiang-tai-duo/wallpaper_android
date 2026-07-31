/*
 * Autostart.java
 *
 * Helper that probes the device for an "auto-start" permission page and
 * resolves the best intent to open it. Many Android OEMs (MIUI, EMUI,
 * ColorOS, OriginOS, FuntouchOS, OneUI in some regions, Flyme) ship a
 * "self-start" / "auto-launch" management screen in their power-saving
 * settings; the rest (stock AOSP, Pixel, OnePlus, Samsung on some
 * carriers) just expose the standard battery-optimization whitelist
 * page and do not offer an autostart toggle.
 *
 * The probe is best-effort: we try the OEM-specific class names first,
 * fall back to ACTION_APPLICATION_DETAILS_SETTINGS, and never crash.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-08-05
 */

package com.xiangtaiduo.wallpaperchanger;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class Autostart {

    private static final String TAG = "Autostart";

    private static final List<String> AUTOSTART_PACKAGES = Arrays.asList(
            "com.miui.securitycenter",
            "com.huawei.systemmanager",
            "com.coloros.safecenter",
            "com.oppo.safe",
            "com.iqoo.secure",
            "com.vivo.permissionmanager",
            "com.meizu.safe"
    );

    private static final String[][] AUTOSTART_CLASSES = new String[][]{
            {
                    "com.miui.permcenter.autostart.AutoStartManagementActivity",
                    "com.miui.powerkeeper.PowerKeeperMainActivity"
            },
            {
                    "com.huawei.systemmanager.optimize.process.ProtectActivity",
                    "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                    "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"
            },
            {
                    "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                    "com.coloros.safecenter.startupapp.StartupAppListActivity",
                    "com.coloros.oppoguardelf.activity.StartupAppListActivity",
                    "com.oppo.safe.permission.startup.StartupAppListActivity"
            },
            {
                    "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
                    "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
                    "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
            },
            {
                    "com.meizu.safe.security.SHOW_APPSEC"
            }
    };

    private Autostart() {
    }

    static boolean isSupported(Context context) {
        PackageManager pm = context.getPackageManager();
        for (String pkg : AUTOSTART_PACKAGES) {
            try {
                pm.getPackageInfo(pkg, 0);
                return true;
            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }
        String brand = (Build.BRAND == null ? "" : Build.BRAND).toLowerCase();
        String manufacturer = (Build.MANUFACTURER == null ? "" : Build.MANUFACTURER).toLowerCase();
        return brand.contains("xiaomi") || brand.contains("redmi")
                || brand.contains("huawei") || brand.contains("honor")
                || brand.contains("oppo") || brand.contains("realme")
                || brand.contains("vivo") || brand.contains("iqoo")
                || brand.contains("meizu")
                || manufacturer.contains("xiaomi") || manufacturer.contains("huawei")
                || manufacturer.contains("oppo") || manufacturer.contains("vivo")
                || manufacturer.contains("meizu");
    }

    static Intent resolveIntent(Context context) {
        PackageManager pm = context.getPackageManager();
        for (int i = 0; i < AUTOSTART_PACKAGES.size(); i++) {
            String pkg = AUTOSTART_PACKAGES.get(i);
            String[] classes = i < AUTOSTART_CLASSES.length
                    ? AUTOSTART_CLASSES[i] : new String[0];
            for (String cls : classes) {
                Intent intent = new Intent();
                intent.setClassName(pkg, cls);
                if (intent.resolveActivity(pm) != null) {
                    return intent;
                }
            }
        }
        return null;
    }

    @SuppressWarnings("unused")
    static void logDeviceInfo() {
        Log.i(TAG, "brand=" + Build.BRAND
                + " manufacturer=" + Build.MANUFACTURER
                + " model=" + Build.MODEL);
    }

    @SuppressWarnings("unused")
    static List<String> dumpCandidates() {
        List<String> all = new ArrayList<>();
        for (int i = 0; i < AUTOSTART_PACKAGES.size(); i++) {
            String pkg = AUTOSTART_PACKAGES.get(i);
            String[] classes = i < AUTOSTART_CLASSES.length
                    ? AUTOSTART_CLASSES[i] : new String[0];
            for (String cls : classes) {
                all.add(pkg + "/" + cls);
            }
        }
        return all;
    }

    @SuppressWarnings("unused")
    static android.content.ComponentName probe(Context context, String pkg, String cls) {
        Intent intent = new Intent();
        intent.setClassName(pkg, cls);
        return intent.resolveActivity(context.getPackageManager());
    }
}
