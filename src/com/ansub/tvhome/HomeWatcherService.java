package com.ansub.tvhome;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import java.io.BufferedReader;
import java.io.InputStreamReader;

// Experimental Fire OS 6 only. Uses ordinary activity launches; never elevates privileges.
public final class HomeWatcherService extends Service {
    private static final String TAG = "DetoxHomeWatcher";
    private static final String STOCK = "com.amazon.tv.launcher/.ui.HomeActivity_vNext";
    private static final String FOCUS = "am_focused_activity";
    private static final String HOME = "FireTVKeyPolicyManager.handleShortPressOnHome";
    private static final String CONFIGURE = "configure_home_watcher";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile boolean running;
    private volatile Process readerProcess;
    private Thread readerThread;
    private String focused = "";
    private long lastHome = -100000L;
    private long lastAttempt = -100000L;

    private static boolean supported(Context c) {
        return Build.VERSION.SDK_INT == 25 &&
            (c.getPackageManager().hasSystemFeature("amazon.hardware.fire_tv") ||
             Build.MANUFACTURER.toLowerCase(java.util.Locale.ROOT).contains("amazon") ||
             Build.MODEL.startsWith("AFT"));
    }
    private static boolean granted(Context c) {
        return supported(c) && c.checkSelfPermission(Manifest.permission.READ_LOGS) ==
            PackageManager.PERMISSION_GRANTED;
    }
    private static boolean enabled(Context c) {
        return c.getSharedPreferences("fire_watcher", MODE_PRIVATE).getBoolean("enabled", false);
    }
    private static void setEnabled(Context c, boolean value) {
        c.getSharedPreferences("fire_watcher", MODE_PRIVATE).edit().putBoolean("enabled", value).apply();
    }
    static void configure(Activity a, Intent intent) {
        if (intent == null || !intent.getBooleanExtra(CONFIGURE, false)) return;
        intent.removeExtra(CONFIGURE);
        if (!granted(a)) {
            new AlertDialog.Builder(a).setMessage("Fire OS 6 and approved READ_LOGS access required.")
                .setPositiveButton("OK", null).show();
            return;
        }
        new AlertDialog.Builder(a).setTitle("Experimental Home redirect")
            .setMessage("Watch filtered system events locally; no logs are saved or sent. Amazon Home remains available by holding Back on Detox. Enable?")
            .setPositiveButton("Enable", (d, w) -> { setEnabled(a, true); startIfEnabled(a); })
            .setNegativeButton("Disable", (d, w) -> {
                setEnabled(a, false);
                a.stopService(new Intent(a, HomeWatcherService.class));
            }).setNeutralButton("Cancel", null).show();
    }
    static void startIfEnabled(Context c) {
        if (granted(c) && enabled(c)) {
            try { c.startService(new Intent(c, HomeWatcherService.class)); }
            catch (RuntimeException e) { Log.w(TAG, "Service start unavailable"); }
        }
    }
    public static final class BootReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) {
                c.getSharedPreferences("home_button", MODE_PRIVATE).edit()
                    .remove("fire_tv_boot").remove("fire_tv_boot_count").apply();
                startIfEnabled(c);
            }
        }
    }
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (!granted(this) || !enabled(this)) { stopSelf(); return START_NOT_STICKY; }
        if (running) return START_STICKY;
        Intent settings = new Intent(this, MainActivity.class).putExtra(CONFIGURE, true);
        PendingIntent tap = PendingIntent.getActivity(this, 0, settings,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("TV Detox Fire").setContentText("Home redirect enabled")
            .setContentIntent(tap).setOngoing(true).build();
        startForeground(31, n);
        running = true;
        readerThread = new Thread(this::readEvents, "detox-home-events");
        readerThread.start();
        Log.i(TAG, "Watcher started");
        return START_STICKY;
    }
    private void readEvents() {
        while (running && granted(this)) {
            Process p = null;
            try {
                p = new ProcessBuilder("logcat", "-T", "1", "-b", "events", "-b", "system",
                    "-v", "brief", "am_focused_activity:I", "ContextImpl:W", "*:S")
                    .redirectErrorStream(true).start();
                readerProcess = p;
                if (!running) { p.destroy(); break; }
                try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                    boolean skipHistory = true;
                    String line;
                    while (running && (line = in.readLine()) != null) {
                        if (line.startsWith("---------")) continue;
                        if (skipHistory) { skipHistory = false; continue; }
                        if (line.contains(FOCUS) || line.contains(HOME)) {
                            final String event = line;
                            handler.post(() -> consume(event));
                        }
                    }
                }
            } catch (Exception ignored) {
                // No raw logs or exceptions containing log content are persisted.
            } finally {
                if (p != null) p.destroy();
                readerProcess = null;
            }
            if (running) {
                handler.post(() -> { focused = ""; lastHome = -100000L; handler.removeCallbacks(redirect); pending = false; });
                try { Thread.sleep(5000); } catch (InterruptedException e) { break; }
            }
        }
        if (running) handler.post(this::stopSelf);
    }
    private boolean escaped() {
        return getSharedPreferences("home_button", MODE_PRIVATE).contains("fire_tv_boot");
    }
    private static boolean knownApp(String component) {
        int slash = component.indexOf('/');
        String pkg = slash < 0 ? component : component.substring(0, slash);
        return pkg.equals("com.amazon.firetv.youtube") || pkg.equals("in.startv.hotstar")
            || pkg.equals("org.smarttube.stable") || pkg.equals("com.metrolist.music")
            || pkg.equals("com.amazon.bueller.music");
    }
    private void consume(String line) {
        if (!running) return;
        long now = SystemClock.elapsedRealtime();
        if (line.contains(HOME)) {
            lastHome = now;
            if (STOCK.equals(focused)) schedule();
            return;
        }
        if (!line.contains(FOCUS)) return;
        int first = line.indexOf('[');
        int comma = first < 0 ? -1 : line.indexOf(',', first);
        int end = comma < 0 ? -1 : line.indexOf(',', comma + 1);
        if (end < 0 || !line.substring(first + 1, comma).trim().equals("0")) return;
        String previous = focused;
        focused = line.substring(comma + 1, end).trim();
        if (!STOCK.equals(focused)) {
            handler.removeCallbacks(redirect); pending = false;
            return;
        }
        if (now - lastHome <= 8000 || knownApp(previous)) schedule();
    }
    private boolean pending;
    private void schedule() {
        if (escaped() || SystemClock.elapsedRealtime() - lastAttempt < 8000 ||
            pending) return;
        pending = true;
        handler.postDelayed(redirect, 5500);
    }
    private final Runnable redirect = () -> {
        pending = false;
        if (!running || !granted(this) || !enabled(this) || escaped() || !STOCK.equals(focused)) return;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm == null || !pm.isInteractive() ||
            Settings.Secure.getInt(getContentResolver(), "user_setup_complete", 1) != 1) return;
        lastAttempt = SystemClock.elapsedRealtime();
        lastHome = -100000L;
        try {
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Log.i(TAG, "Redirect requested");
        } catch (RuntimeException e) { Log.w(TAG, "Redirect unavailable"); }
    };
    @Override public void onDestroy() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        Process p = readerProcess;
        if (p != null) p.destroy();
        if (readerThread != null) readerThread.interrupt();
        stopForeground(true);
        super.onDestroy();
    }
}
