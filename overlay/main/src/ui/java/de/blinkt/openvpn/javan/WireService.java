package de.blinkt.openvpn.javan;

import android.app.*;
import android.content.*;
import android.os.*;
import android.widget.Toast;
import com.wireguard.android.backend.*;
import com.wireguard.config.Config;
import java.util.*;
import java.util.concurrent.*;

public final class WireService extends Service {
    private static final String CHANNEL = "javan_wire";
    private static final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    static volatile Session current;

    static final class Session implements Tunnel {
        final String id;
        final Set<String> direct;
        volatile boolean stopping, up, confirmed, userStopped;
        volatile long rx, tx, started;
        private WireService owner;
        private GoBackend backend;
        private ScheduledFuture<?> polling;
        private long tunnelUpAt;

        Session(String id, Set<String> direct) {
            this.id = id;
            this.direct = new HashSet<>(direct);
        }
        @Override public String getName() { return "jv"+id.substring(id.indexOf(':')+1,id.indexOf(':')+9); }
        @Override public void onStateChange(State state) {
            if (state == State.DOWN) stop();
        }
        private void start() {
            if (stopping) return;
            try {
                Config config = new WireProfiles(owner).read(id,direct);
                if (stopping) return;
                backend = new GoBackend(owner.getApplicationContext());
                if (backend.setState(this,State.UP,config) != State.UP) throw new IllegalStateException();
                tunnelUpAt = SystemClock.elapsedRealtime();
                up = true;
                sample();
            } catch (Exception | LinkageError e) {
                if (!stopping) owner.error();
                stop();
            }
        }
        private void sample() {
            if (stopping) return;
            try {
                Statistics stats = backend.getStatistics(this);
                rx = stats.totalRx();
                tx = stats.totalTx();
                long latest = 0;
                for (var key : stats.peers()) {
                    var peer = stats.peer(key);
                    if (peer != null) latest = Math.max(latest,peer.latestHandshakeEpochMillis());
                }
                boolean recent = latest > 0 && Math.abs(System.currentTimeMillis()-latest) < 180000;
                if (recent != confirmed) {
                    if(recent)started=SystemClock.elapsedRealtime();else started=0;
                    confirmed = recent;
                    owner.main.post(() -> { if (current == this && !stopping) owner.notifyState(); });
                }
            } catch (RuntimeException | LinkageError e) { stop(); }
            // Observe the actual backend handshake quickly at startup; relax polling once active.
            if(!stopping)polling=worker.schedule(this::sample,
                    !confirmed && SystemClock.elapsedRealtime()-tunnelUpAt<12000 ? 250 : 1000,TimeUnit.MILLISECONDS);
        }
        synchronized void stop() {
            if (stopping) return;
            stopping = true;
            if (owner != null) worker.execute(this::close);
        }
        private void close() {
            if (polling != null) polling.cancel(false);
            try {
                if (backend != null) backend.setState(this,State.DOWN,null);
            } catch (Exception | LinkageError e) { owner.error(); }
            if (!up) owner.stopService(new Intent(owner,GoBackend.VpnService.class));
            owner.main.post(() -> {
                if (current == this) {
                    current = null;
                    owner.stopForeground(STOP_FOREGROUND_REMOVE);
                    owner.stopSelf();
                }
            });
        }
    }

    static void connect(Context context, String id, Set<String> direct) {
        if (current != null) return;
        current = new Session(id,direct);
        try { context.startForegroundService(new Intent(context,WireService.class)); }
        catch (RuntimeException e) {
            current = null;
            Toast.makeText(context,"راه‌اندازی سرویس "+Protocol.of(id).label+" ممکن نشد",Toast.LENGTH_LONG).show();
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private void error() {
        main.post(() -> Toast.makeText(this,"خطای وایرگارد؛ فایل، شبکه و مجوز VPN را بررسی کنید",Toast.LENGTH_LONG).show());
    }
    private void notifyState() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        Session s=current;if(s==null)return;
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"VPN",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this,0,new Intent(this,JavanHomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this,1,new Intent(this,WireService.class)
                .setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        startForeground(701,new Notification.Builder(this,CHANNEL)
                .setSmallIcon(de.blinkt.openvpn.R.drawable.javan_vpn_icon)
                .setContentTitle("Javan VPN · "+Protocol.of(s.id).label)
                .setContentText(s.confirmed?"متصل":"در انتظار پاسخ سرور")
                .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"قطع اتصال",stop).build()).build());
    }
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        Session session = current;
        if (session == null) { stopSelf(); return START_NOT_STICKY; }
        notifyState();
        synchronized (session) {
            if (session.owner == null) {
                session.owner = this;
                if (session.stopping) worker.execute(session::close);
                else worker.execute(session::start);
            }
        }
        if (intent != null && "stop".equals(intent.getAction())) {session.userStopped=true;session.stop();}
        return START_NOT_STICKY;
    }
    @Override public void onDestroy() {
        Session s = current;
        if (s != null && s.owner == this) s.stop();
        super.onDestroy();
    }
}

