package io.github.aaxianyu.mainscreenswitch;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.os.ParcelFileDescriptor;
import android.view.Display;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuService;
import rikka.shizuku.Shizuku;

public final class SwapScripts {

    // Swapped state comes from display 0's physical panel size; supported modes
    // ignore wm size overrides, so custom resolutions do not affect detection.
    public static boolean isSwappedFast(Context ctx) {
        DisplayManager dm = (DisplayManager) ctx.getSystemService(Context.DISPLAY_SERVICE);
        if (dm == null) return false;
        Display display = dm.getDisplay(Display.DEFAULT_DISPLAY);
        if (display == null) return false;
        Display.Mode[] modes = display.getSupportedModes();
        if (modes != null) {
            for (Display.Mode mode : modes) {
                int w = mode.getPhysicalWidth();
                int h = mode.getPhysicalHeight();
                if (w == 800 && h == 573) return true;
                if (w == 1080 && h == 2400) return false;
            }
        }
        android.graphics.Point size = new android.graphics.Point();
        display.getRealSize(size);
        return (size.x == 800 && size.y == 573) || (size.x == 573 && size.y == 800)
                || (size.x == 1400 && size.y == 1000) || (size.x == 1000 && size.y == 1400);
    }

    public static boolean isSwapped(Context ctx) {
        return isSwappedFast(ctx);
    }

    // One-time move of the old single-slot prefs to the panel they belonged to,
    // using the current display 0 panel as the owner.
    public static void ensurePrefs(Context ctx) {
        try {
            SharedPreferences prefs = ctx.createDeviceProtectedStorageContext()
                    .getSharedPreferences("main_screen_switch", Context.MODE_PRIVATE);
            if (prefs.contains("res_inner") || prefs.contains("res_outer")) return;
            String legacyRes = prefs.getString("res_main", "");
            int legacyDpi = prefs.getInt("dpi_main", 0);
            boolean swapped = isSwappedFast(ctx);
            SharedPreferences.Editor e = prefs.edit();
            if (legacyRes != null && !legacyRes.isEmpty()) {
                e.putString(swapped ? "res_outer" : "res_inner", legacyRes);
            }
            if (legacyDpi > 0) {
                e.putInt(swapped ? "dpi_outer" : "dpi_inner", legacyDpi);
            }
            e.remove("res_main").remove("dpi_main").apply();
        } catch (Exception ignored) {
        }
    }

    // Launch a detached root shell script that survives zygote restart.
    public static boolean launch(Context ctx, String script, String name) {
        try {
            ensurePrefs(ctx);
            android.content.SharedPreferences prefs = ctx.createDeviceProtectedStorageContext()
                    .getSharedPreferences("main_screen_switch", Context.MODE_PRIVATE);
            boolean outerTarget = name.endsWith("_on.sh");
            String res = prefs.getString(outerTarget ? PresetActivity.KEY_RES : "res_inner", "");
            if (res == null || res.isEmpty()) {
                res = outerTarget ? "1400x1000" : "1080x2400";
            }
            int dpi;
            if (outerTarget) {
                dpi = prefs.getInt(PresetActivity.KEY_DPI, 0);
                if (dpi <= 0) {
                    int legacyDpi = prefs.getInt("dpi_outer", 0);
                    dpi = legacyDpi > 0 ? legacyDpi : 360;
                }
            } else {
                dpi = prefs.getInt("dpi_inner", 0);
            }
            String cutout = prefs.getBoolean(PresetActivity.KEY_CUTOUT, true)
                    ? "settings put secure display_cutout_emulation com.android.internal.display.cutout.emulation.waterfall >> $LOG 2>&1\n"
                            + "cmd overlay enable --user 0 com.android.internal.display.cutout.emulation.waterfall >> $LOG 2>&1"
                    : "";
            String fold = prefs.getString(PresetActivity.KEY_FOLD, "5");
            String foldLines = "cmd device_state state " + fold + " >> $LOG 2>&1"
                    + ("reset".equals(fold) ? "" : "\nsetprop persist.sys.cli.devicestate " + fold);
            String ftr = prefs.getString(PresetActivity.KEY_FTR, "disabled");
            String rot = prefs.getString(PresetActivity.KEY_ROT, "free");
            String rotSet = "free".equals(rot) ? "free" : "lock " + rot;
            String filled = script
                    .replace("__OUTER_RES__", res)
                    .replace("__RES__", res)
                    .replace("__DPI__", String.valueOf(dpi))
                    .replace("__CUTOUT_LINES__", cutout)
                    .replace("__FOLD_LINES__", foldLines)
                    .replace("__FTR__", ftr)
                    .replace("__ROTSET__", rotSet);
            File f = new File(ctx.getFilesDir(), name);
            try {
                writeScript(f, filled);
            } catch (Exception e) {
                f = new File(ctx.createDeviceProtectedStorageContext().getFilesDir(), name);
                writeScript(f, filled);
            }
            String cmd = "sh '" + f.getAbsolutePath() + "' >/data/local/tmp/main_screen_switch.log 2>&1 & echo ok";
            String out = execCmd(ctx, cmd, 20);
            android.util.Log.d("MainScreenSwitch", "launch " + name + " out=" + out);
            return out != null && out.contains("ok");
        } catch (Exception e) {
            return false;
        }
    }

    private static void writeScript(File f, String content) throws Exception {
        try (OutputStream os = new FileOutputStream(f)) {
            os.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }

    public static String execCmd(Context ctx, String cmd, int timeoutSec) {
        String backend = "root";
        try {
            backend = ctx.createDeviceProtectedStorageContext()
                    .getSharedPreferences("main_screen_switch", Context.MODE_PRIVATE)
                    .getString("backend", "root");
        } catch (Exception ignored) {
        }
        if ("shizuku".equals(backend)) {
            return execShizuku(cmd, timeoutSec);
        }
        return execSu(cmd, timeoutSec);
    }

    public static String execShizuku(String cmd, int timeoutSec) {
        IRemoteProcess proc = null;
        boolean launched = false;
        StringBuilder sb = new StringBuilder();
        try {
            if (!Shizuku.pingBinder()) return null;
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) return null;
            IShizukuService svc = IShizukuService.Stub.asInterface(Shizuku.getBinder());
            if (svc == null) return null;
            proc = svc.newProcess(new String[]{"sh", "-c", cmd + " 2>&1"}, null, null);
            if (proc == null) return null;
            launched = true;
            final IRemoteProcess remoteProc = proc;
            Thread reader = new Thread(() -> {
                try {
                    ParcelFileDescriptor pfd = remoteProc.getInputStream();
                    if (pfd != null) {
                        try (InputStream is = new FileInputStream(pfd.getFileDescriptor())) {
                            byte[] buf = new byte[4096];
                            int n;
                            while ((n = is.read(buf)) != -1) {
                                sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            });
            reader.setDaemon(true);
            reader.start();
            long deadline = System.currentTimeMillis() + timeoutSec * 1000L;
            boolean alive = true;
            while (System.currentTimeMillis() < deadline) {
                try {
                    alive = remoteProc.alive();
                } catch (Exception e) {
                    alive = false;
                    break;
                }
                if (!alive) break;
                Thread.sleep(100);
            }
            if (alive) {
                try {
                    remoteProc.destroy();
                } catch (Exception ignored) {
                }
                return null;
            }
            reader.join(1000);
            int code;
            try {
                code = remoteProc.exitValue();
            } catch (Exception e) {
                return null;
            }
            if (code != 0) return null;
            String out = sb.toString();
            String lower = out.toLowerCase();
            if (lower.contains("permission denied") || lower.contains("not allowed")
                    || lower.contains("denied") || lower.contains("not permitted")) {
                return null;
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    public static String execSu(String cmd, int timeoutSec) {
        Process p = null;
        try {
            p = new ProcessBuilder("su", "-c", cmd)
                    .redirectErrorStream(true).start();
            final Process proc = p;
            StringBuilder sb = new StringBuilder();
            Thread reader = new Thread(() -> {
                try (InputStream is = proc.getInputStream()) {
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = is.read(buf)) != -1) {
                        sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                    }
                } catch (Exception ignored) {
                }
            });
            reader.setDaemon(true);
            reader.start();
            if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return null;
            }
            reader.join(1000);
            int code = p.exitValue();
            if (code != 0) return null;
            String out = sb.toString();
            String lower = out.toLowerCase();
            if (lower.contains("permission denied") || lower.contains("not allowed")
                    || lower.contains("denied") || lower.contains("not permitted")) {
                return null;
            }
            return out;
        } catch (Exception e) {
            if (p != null) p.destroyForcibly();
            return null;
        }
    }

    private static final String COMMON_TAIL = """
            for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20 21 22 23 24 25 26 27 28 29 30; do
              sleep 2
              ds=$(cmd device_state print-state 2>/dev/null)
              if [ -n "$ds" ]; then break; fi
            done
            sleep 3
            """;

    public static final String SCRIPT_ON = """
            #!/system/bin/sh
            LOG=/data/local/tmp/main_screen_switch.log
            echo "ON start" > $LOG
            stop mlid
            cmd climanager force-lid-state closed >> $LOG 2>&1
            cmd device_state state 0 >> $LOG 2>&1
            setprop persist.sys.cli.lidstate 0
            setprop persist.sys.cli.devicestate 0
            wm size 1080x2400 -d 0 >> $LOG 2>&1
            wm size __OUTER_RES__ -d 1 >> $LOG 2>&1
            __CUTOUT_LINES__
            sleep 3
            setprop ctl.restart zygote
            echo "zygote restart sent" >> $LOG
            """ + COMMON_TAIL + """
            phys=$(wm size -d 0 2>/dev/null | head -1)
            case "$phys" in
              *800x573*)
                wm size __OUTER_RES__ -d 0 >> $LOG 2>&1
                [ "__DPI__" -ne 0 ] && wm density __DPI__ -d 0 >> $LOG 2>&1
                __FOLD_LINES__
                wm fixed-to-user-rotation -d 0 __FTR__ >> $LOG 2>&1
                wm user-rotation -d 0 __ROTSET__ >> $LOG 2>&1
                echo "ON done" >> $LOG ;;
            *)
                start mlid
                cmd climanager reset-lid-state >> $LOG 2>&1
                cmd device_state state reset >> $LOG 2>&1
                setprop persist.sys.cli.lidstate 1
                setprop persist.sys.cli.devicestate 5
                wm size reset -d 0 >> $LOG 2>&1
                wm size reset -d 1 >> $LOG 2>&1
                wm density reset -d 0 >> $LOG 2>&1
                wm density reset -d 1 >> $LOG 2>&1
                settings delete secure display_cutout_emulation >> $LOG 2>&1
                cmd overlay disable --user 0 com.android.internal.display.cutout.emulation.waterfall >> $LOG 2>&1
                echo "ON failed: primary is not outer panel" >> $LOG ;;
            esac
            """;

    public static final String SCRIPT_OFF = """
            #!/system/bin/sh
            LOG=/data/local/tmp/main_screen_switch.log
            echo "OFF start" > $LOG
            cmd climanager reset-lid-state >> $LOG 2>&1
            cmd device_state state reset >> $LOG 2>&1
            sleep 2
            setprop persist.sys.cli.keyswap 0
            setprop persist.sys.cli.lidstate 1
            setprop persist.sys.cli.devicestate 5
            wm size reset -d 0 >> $LOG 2>&1
            wm size reset -d 1 >> $LOG 2>&1
            wm density reset -d 0 >> $LOG 2>&1
            wm density reset -d 1 >> $LOG 2>&1
            wm fixed-to-user-rotation -d 0 disabled >> $LOG 2>&1
            wm user-rotation -d 0 free >> $LOG 2>&1
            wm fixed-to-user-rotation -d 1 disabled >> $LOG 2>&1
            wm user-rotation -d 1 free >> $LOG 2>&1
            settings put system user_rotation 0 >> $LOG 2>&1
            settings put system accelerometer_rotation 1 >> $LOG 2>&1
            settings delete secure display_cutout_emulation >> $LOG 2>&1
            cmd overlay disable --user 0 com.android.internal.display.cutout.emulation.waterfall >> $LOG 2>&1
            sleep 2
            echo "reboot sent" >> $LOG
            reboot
            """;
}
