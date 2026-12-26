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
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserManager;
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
    private long startupUntil;
    private long latestFocusWall;
    private boolean wakeRegistered;
    private static final String BOOT_START = "boot_start";
    private static final long HISTORY_MS = 180000L;
    private static final long REDIRECT_MS = 5500L;
    private static volatile long settingsGuardUntil;
    private static volatile int settingsGeneration;
    private boolean stockBeforeSleep;
    static void beforeSettings() {
        settingsGeneration++;
        settingsGuardUntil = SystemClock.elapsedRealtime() + 4000L;
    }
    private static final long LIVE_GRACE_MS = 250L;
    private final BroadcastReceiver screenEvents = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            cancelRedirect();
            lastHome = -100000L;
            if (Intent.ACTION_USER_UNLOCKED.equals(i.getAction())) {
                startupUntil = SystemClock.elapsedRealtime() + 45000L;
                if (STOCK.equals(focused)) schedule(true);
                Log.i(TAG, "User unlocked");
                return;
            }
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                stockBeforeSleep = STOCK.equals(focused);
                startupUntil = 0;
                return;
            }
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                startupUntil = SystemClock.elapsedRealtime() + 15000L;
                if (stockBeforeSleep && STOCK.equals(focused)) schedule(true);
                stockBeforeSleep = false;
                Log.i(TAG, "Wake observed; checking stock focus");
            }
        }
    };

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
    private static Context bootStorage(Context c) {
        return Build.VERSION.SDK_INT >= 24 ? c.createDeviceProtectedStorageContext() : c;
    }
    private static boolean unlocked(Context c) {
        if (Build.VERSION.SDK_INT < 24) return true;
        UserManager um = (UserManager) c.getSystemService(USER_SERVICE);
        return um != null && um.isUserUnlocked();
    }
    private static boolean enabled(Context c) {
        android.content.SharedPreferences p = bootStorage(c).getSharedPreferences("fire_watcher", MODE_PRIVATE);
        if (p.contains("enabled")) return p.getBoolean("enabled", false);
        // Migrate the existing opt-in only when credential storage is accessible.
        if (!unlocked(c)) return false;
        boolean old = c.getSharedPreferences("fire_watcher", MODE_PRIVATE).getBoolean("enabled", false);
        p.edit().putBoolean("enabled", old).commit();
        return old;
    }
    private static void setEnabled(Context c, boolean value) {
        bootStorage(c).getSharedPreferences("fire_watcher", MODE_PRIVATE).edit().putBoolean("enabled", value).commit();
        if (unlocked(c)) c.getSharedPreferences("fire_watcher", MODE_PRIVATE).edit().putBoolean("enabled", value).commit();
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
            String action = i.getAction();
            if (Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action) || Intent.ACTION_BOOT_COMPLETED.equals(action)) {
                if (unlocked(c)) {
                    c.getSharedPreferences("home_button", MODE_PRIVATE).edit()
                        .remove("fire_tv_boot").remove("fire_tv_boot_count").apply();
                }
                if (granted(c) && enabled(c)) {
                    Log.i(TAG, "Boot receiver " + action + " elapsed ms=" + SystemClock.elapsedRealtime());
                    try { c.startService(new Intent(c, HomeWatcherService.class).putExtra(BOOT_START, true)); }
                    catch (RuntimeException e) { Log.w(TAG, "Boot service unavailable"); }
                }
            }
        }
    }
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (!granted(this) || !enabled(this)) { stopSelf(); return START_NOT_STICKY; }
        if (i != null && i.getBooleanExtra(BOOT_START, false)) {
            startupUntil = SystemClock.elapsedRealtime() + 45000L;
            Log.i(TAG, "Boot startup window opened");
            if (running && STOCK.equals(focused)) schedule(true);
        }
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
        IntentFilter screenFilter = new IntentFilter(Intent.ACTION_SCREEN_ON);
        screenFilter.addAction(Intent.ACTION_SCREEN_OFF);
        screenFilter.addAction(Intent.ACTION_USER_UNLOCKED);
        registerReceiver(screenEvents, screenFilter);
        wakeRegistered = true;
        readerThread = new Thread(this::readEvents, "detox-home-events");
        readerThread.start();
        Log.i(TAG, "Watcher started elapsed ms=" + SystemClock.elapsedRealtime());
        return START_STICKY;
    }
    private void readEvents() {
        while (running && granted(this)) {
            Process p = null;
            try {
                final long openedWall = System.currentTimeMillis();
                long since = Math.max(0L, openedWall - HISTORY_MS);
                String tail = String.format(java.util.Locale.US, "%d.%03d", since / 1000L, since % 1000L);
                p = new ProcessBuilder("logcat", "-T", tail, "-b", "events", "-b", "system",
                    "-v", "threadtime", "-v", "epoch", "am_focused_activity:I", "ContextImpl:W", "*:S")
                    .redirectErrorStream(true).start();
                readerProcess = p;
                if (!running) { p.destroy(); break; }
                try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                    String line;
                    while (running && (line = in.readLine()) != null) {
                        if (line.startsWith("---------")) continue;
                        if (line.contains(FOCUS) || line.contains(HOME)) {
                            final String event = line;
                            handler.post(() -> consume(event, openedWall));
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
                handler.post(() -> { focused = ""; latestFocusWall = 0; lastHome = -100000L; cancelRedirect(); Log.w(TAG, "Event reader reconnecting"); });
                try { Thread.sleep(5000); } catch (InterruptedException e) { break; }
            }
        }
        if (running) handler.post(this::stopSelf);
    }
    private boolean escaped() {
        return !unlocked(this) || getSharedPreferences("home_button", MODE_PRIVATE).contains("fire_tv_boot");
    }
    private static boolean knownApp(String component) {
        int slash = component.indexOf('/');
        String pkg = slash < 0 ? component : component.substring(0, slash);
        return pkg.equals("com.amazon.firetv.youtube") || pkg.equals("in.startv.hotstar")
            || pkg.equals("org.smarttube.stable") || pkg.equals("com.metrolist.music")
            || pkg.equals("com.amazon.bueller.music");
    }
    // Read only the timestamp prefix; historical Home presses never trigger a launch.
    private static long eventWall(String line) {
        String value = line.trim();
        int space = value.indexOf(' ');
        if (space < 0) return -1L;
        try { return (long)(Double.parseDouble(value.substring(0, space)) * 1000d); }
        catch (NumberFormatException e) { return -1L; }
    }
    private void consume(String line, long openedWall) {
        if (!running) return;
        long stamp = eventWall(line);
        long wallNow = System.currentTimeMillis();
        if (stamp < openedWall - HISTORY_MS || stamp > wallNow + 1000L) return;
        boolean live = stamp >= openedWall - LIVE_GRACE_MS && wallNow - stamp <= 8000L;
        long now = SystemClock.elapsedRealtime();
        if (line.contains(HOME)) {
            if (!live) return;
            lastHome = now;
            if (STOCK.equals(focused)) schedule(false);
            return;
        }
        if (!line.contains(FOCUS)) return;
        int first = line.indexOf('[');
        int comma = first < 0 ? -1 : line.indexOf(',', first);
        int end = comma < 0 ? -1 : line.indexOf(',', comma + 1);
        if (end < 0 || !line.substring(first + 1, comma).trim().equals("0") || stamp < latestFocusWall) return;
        String previous = focused;
        focused = line.substring(comma + 1, end).trim();
        latestFocusWall = stamp;
        if (!STOCK.equals(focused)) {
            cancelRedirect();
            if (live) startupUntil = 0;
            lastHome = -100000L;
            return;
        }
        if (live && (now - lastHome <= 8000 || knownApp(previous))) schedule(false);
        else if (now <= startupUntil) schedule(true);
    }
    private boolean pending;
    private boolean startupAttempt;
    private int scheduledSettingsGeneration;
    private long lastRequest = -100000L;
    private void cancelRedirect() {
        handler.removeCallbacks(redirect);
        pending = false;
    }
    private void schedule(boolean startup) {
        long now = SystemClock.elapsedRealtime();
        if (!running || escaped() || pending || !STOCK.equals(focused) ||
                now < settingsGuardUntil || now - lastRequest < 1000L) return;
        pending = true;
        startupAttempt = startup;
        scheduledSettingsGeneration = settingsGeneration;
        // A single conservative delay avoids queuing competing activity launches.
        handler.postDelayed(redirect, REDIRECT_MS);
        Log.i(TAG, startup ? "Startup/wake redirect scheduled" : "Home/Back redirect scheduled");
    }
    private final Runnable redirect = () -> {
        if (!pending || !running || !granted(this) || !enabled(this) ||
                escaped() || !STOCK.equals(focused) ||
                scheduledSettingsGeneration != settingsGeneration ||
                SystemClock.elapsedRealtime() < settingsGuardUntil ||
                (startupAttempt && SystemClock.elapsedRealtime() > startupUntil)) {
            cancelRedirect(); return;
        }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm == null || !pm.isInteractive() ||
                Settings.Secure.getInt(getContentResolver(), "user_setup_complete", 1) != 1) {
            cancelRedirect(); return;
        }
        pending = false;
        lastRequest = SystemClock.elapsedRealtime();
        lastHome = -100000L;
        startupUntil = 0;
        try {
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Log.i(TAG, "Redirect requested");
        } catch (RuntimeException e) { Log.w(TAG, "Redirect unavailable"); }
    };
    @Override public void onDestroy() {
        running = false;
        if (wakeRegistered) { unregisterReceiver(screenEvents); wakeRegistered = false; }
        handler.removeCallbacksAndMessages(null);
        Process p = readerProcess;
        if (p != null) p.destroy();
        if (readerThread != null) readerThread.interrupt();
        stopForeground(true);
        super.onDestroy();
    }
}
