// SPDX-License-Identifier: GPL-2.0-only
package de.blinkt.openvpn.javan;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.VpnService;
import android.os.*;
import android.widget.Toast;
import java.util.concurrent.*;
import org.json.JSONObject;

public final class RayService extends VpnService {
    private static final String CHANNEL = "javan.xray";
    private static final int NOTICE = 6321;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    static volatile String key,userStoppedKey;
    static volatile int policy;
    static volatile long started;
    private ParcelFileDescriptor tun;
    private volatile boolean stopping;
    private boolean launched;

    private Notification notification(String title) {
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, JavanHomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 0,
                new Intent(this, RayService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentTitle(title).setContentIntent(open).setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "قطع اتصال", stop).build()).build();
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null || !"connect".equals(intent.getAction())) {
            if(intent!=null&&"stop".equals(intent.getAction()))userStoppedKey=key;
            shutdown();
            return START_NOT_STICKY;
        }
        if (launched || stopping) return START_NOT_STICKY;
        launched = true;
        policy = new java.util.HashSet<>(intent.getStringArrayListExtra("direct")).hashCode();
        userStoppedKey=null;key = intent.getStringExtra("node");
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Xray", NotificationManager.IMPORTANCE_LOW));
        startForeground(NOTICE, notification("در حال راه‌اندازی Xray"));
        WORK.execute(() -> {
            try {
                RayCore.stage = "خواندن سرور ذخیره‌شده";
                JSONObject node = RayUi.selected(new RayStore(this).read(), intent.getStringExtra("node"));
                RayCore.stage = "تنظیم مسیرها و برنامه‌ها";
                Builder vpn = new Builder().setSession("Javan Xray").setMtu(1500)
                        .addAddress("10.88.0.2", 32).addAddress("fd88::2", 128)
                        .addRoute("0.0.0.0", 0).addRoute("::", 0)
                        .addDnsServer("1.1.1.1").addDnsServer("8.8.8.8");
                // Keep the engine's own outbound sockets outside its TUN.
                vpn.addDisallowedApplication(getPackageName());
                for (String pkg : intent.getStringArrayListExtra("direct")) {
                    try { vpn.addDisallowedApplication(pkg); }
                    catch (PackageManager.NameNotFoundException ignored) { }
                }
                if (stopping) return;
                RayCore.stage = "ساخت تونل اندروید و مجوز VPN";
                tun = vpn.establish();
                if (tun == null) throw new IllegalStateException();
                RayCore.stage = "بارگذاری موتور";
                RayCore.start(tun.getFd(), node, this);
                main.post(() -> {
                    if (stopping) return;
                    started = SystemClock.elapsedRealtime();
                    startForeground(NOTICE, notification("تونل Xray فعال است"));
                });
            } catch (Exception | LinkageError e) {
                main.post(() -> {
                    android.util.Log.w("JavanRay", RayCore.stage+" "+e.getClass().getSimpleName());
                    if (!stopping) Toast.makeText(this, "خطای V2Ray در " + RayCore.stage + " (" + e.getClass().getSimpleName() + ")", Toast.LENGTH_LONG).show();
                    shutdown();
                });
            }
        });
        return START_NOT_STICKY;
    }

    private final Handler main = new Handler(Looper.getMainLooper());

    private void shutdown() {
        if (stopping) return;
        stopping = true;
        WORK.execute(() -> {
            try { if (tun != null) RayCore.stop(); } catch (Exception | LinkageError ignored) { }
            try { if (tun != null) tun.close(); } catch (Exception ignored) { }
            main.post(() -> {
                key = null;
                started = 0;
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
            });
        });
    }

    @Override public void onRevoke() { userStoppedKey=key;main.post(this::shutdown); }
    @Override public void onDestroy() { shutdown(); super.onDestroy(); }
}
