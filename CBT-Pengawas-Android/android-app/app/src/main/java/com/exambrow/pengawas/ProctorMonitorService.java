package com.exambrow.pengawas;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import androidx.core.app.NotificationCompat;
import org.json.JSONObject;
import java.net.URLEncoder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ProctorMonitorService extends Service {
    public static final String ACTION_START = "com.exambrow.pengawas.ACTION_START";
    public static final String ACTION_FORCE_POLL = "com.exambrow.pengawas.ACTION_FORCE_POLL";
    public static final String ACTION_STOP = "com.exambrow.pengawas.ACTION_STOP";
    public static final String EXTRA_SCHEDULE_ID = "schedule_id";

    public static final String BROADCAST_LIVE_DATA = "com.exambrow.pengawas.LIVE_DATA";
    public static final String BROADCAST_CONN_ERR = "com.exambrow.pengawas.CONN_ERR";
    public static final String BROADCAST_AUTH_EXPIRED = "com.exambrow.pengawas.AUTH_EXPIRED";

    private static final String CH_SERVICE = "cbt_pengawas_fg_service";
    private static final String CH_ALARM = "cbt_pengawas_alarm_high";
    private static final int NOTIF_FG_ID = 1001;
    private static int alertNotifCounter = 2000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService netExec = Executors.newSingleThreadExecutor();
    private PrefStore prefs;
    private boolean running = false;
    private long lastSeq = 0;
    private String lastScopeSig = "";
    private String manualScheduleId = "";
    private String lastTokenDisplay = "------";

    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            executePoll(false);
            handler.postDelayed(this, 3000);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new PrefStore(this);
        createNotificationChannels();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            running = false;
            handler.removeCallbacks(pollTask);
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        if (intent != null && intent.hasExtra(EXTRA_SCHEDULE_ID)) {
            manualScheduleId = intent.getStringExtra(EXTRA_SCHEDULE_ID);
            if (manualScheduleId == null) manualScheduleId = "";
            lastSeq = 0;
            lastScopeSig = "";
        }

        Notification fgNotif = buildForegroundNotif("Memantau Ruang Live...", "Menunggu sinkronisasi server ExamBrow");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_FG_ID, fgNotif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIF_FG_ID, fgNotif);
        }

        if (!running) {
            running = true;
            lastSeq = 0;
            lastScopeSig = "";
            if (NativeCore.isLoaded()) NativeCore.nativeResetState();
            handler.removeCallbacks(pollTask);
            handler.post(pollTask);
        } else if (ACTION_FORCE_POLL.equals(action)) {
            lastSeq = 0;
            lastScopeSig = "";
            executePoll(true);
        }
        return START_STICKY;
    }

    private void executePoll(boolean forceFull) {
        netExec.execute(() -> {
            if (!prefs.isLoggedIn()) return;
            try {
                StringBuilder qs = new StringBuilder("?");
                if (!forceFull && lastSeq > 0) qs.append("since=").append(lastSeq).append("&");
                if (!forceFull && !lastScopeSig.isEmpty()) {
                    qs.append("sinceSig=").append(URLEncoder.encode(lastScopeSig, "UTF-8")).append("&");
                }
                if (!prefs.getUsername().isEmpty()) {
                    qs.append("username=").append(URLEncoder.encode(prefs.getUsername(), "UTF-8")).append("&");
                }
                if (!manualScheduleId.isEmpty()) {
                    qs.append("scheduleId=").append(URLEncoder.encode(manualScheduleId, "UTF-8")).append("&");
                }

                ApiClient.HttpResult res = ApiClient.get(prefs.getServerUrl(), "/api/proctor/live" + qs, prefs.getToken());
                if (res.code == 401) {
                    running = false;
                    handler.removeCallbacks(pollTask);
                    Intent exp = new Intent(BROADCAST_AUTH_EXPIRED);
                    exp.setPackage(getPackageName());
                    sendBroadcast(exp);
                    stopForeground(true);
                    stopSelf();
                    return;
                }

                if (!res.isOk()) {
                    String errMsg = res.error != null ? res.error : ("HTTP " + res.code);
                    Intent errIntent = new Intent(BROADCAST_CONN_ERR);
                    errIntent.setPackage(getPackageName());
                    errIntent.putExtra("error", errMsg);
                    sendBroadcast(errIntent);

                    if (NativeCore.isLoaded()) {
                        String alertJson = NativeCore.nativeReportNetworkError(errMsg);
                        handleCppAlertDecision(alertJson);
                    }
                    updateForegroundNotif("Koneksi Terputus!", errMsg);
                    return;
                }

                String cppDecision = NativeCore.isLoaded()
                        ? NativeCore.nativeAnalyzeLiveJson(res.body, System.currentTimeMillis())
                        : "{\"ok\":true,\"alarmLevel\":0,\"shouldRing\":false}";

                JSONObject liveObj = new JSONObject(res.body);
                if (liveObj.has("seq")) lastSeq = liveObj.optLong("seq", lastSeq);
                if (liveObj.has("scopeSig")) lastScopeSig = liveObj.optString("scopeSig", lastScopeSig);

                JSONObject tokObj = liveObj.optJSONObject("tokenInfo");
                if (tokObj != null && !tokObj.optString("token", "").isEmpty()) {
                    lastTokenDisplay = tokObj.optString("token", "------");
                }

                JSONObject decObj = new JSONObject(cppDecision);
                handleCppAlertDecision(cppDecision);

                JSONObject stats = decObj.optJSONObject("stats");
                if (stats != null && liveObj.optBoolean("changed", true)) {
                    int akt = stats.optInt("active", 0);
                    int pel = stats.optInt("violation", 0);
                    int susp = stats.optInt("suspended", 0);
                    updateForegroundNotif(
                            "Token: " + lastTokenDisplay + " \u2022 Aktif: " + akt,
                            "Pelanggaran: " + pel + " \u2022 Terkunci: " + susp + " (Live C++ Monitor)"
                    );
                }

                Intent dataIntent = new Intent(BROADCAST_LIVE_DATA);
                dataIntent.setPackage(getPackageName());
                dataIntent.putExtra("live_json", res.body);
                dataIntent.putExtra("cpp_json", cppDecision);
                sendBroadcast(dataIntent);
            } catch (Exception e) {
                Intent errIntent = new Intent(BROADCAST_CONN_ERR);
                errIntent.setPackage(getPackageName());
                errIntent.putExtra("error", e.getMessage());
                sendBroadcast(errIntent);
            }
        });
    }

    private void handleCppAlertDecision(String alertJson) {
        try {
            JSONObject obj = new JSONObject(alertJson);
            boolean shouldRing = obj.optBoolean("shouldRing", false);
            int level = obj.optInt("alarmLevel", 0);
            if (!shouldRing || level <= 0) return;

            int bellMode = prefs.getBellMode();
            boolean allowSound = (bellMode == 2) || (bellMode == 1 && level >= 3);
            if (allowSound) {
                BellPlayer.ringBell(this, level, prefs.isBypassSilent(), prefs.isVibrateEnabled());
            }

            String title = obj.optString("title", "Notifikasi CBT-Pengawas");
            String msg = obj.optString("message", "Ada perubahan data ruang ujian.");
            postAlertNotification(title, msg, level);
        } catch (Exception ignored) {
        }
    }

    private void postAlertNotification(String title, String message, int level) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CH_ALARM)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(level >= 3 ? NotificationCompat.PRIORITY_MAX : NotificationCompat.PRIORITY_HIGH)
                .setCategory(level >= 3 ? NotificationCompat.CATEGORY_ALARM : NotificationCompat.CATEGORY_EVENT)
                .setAutoCancel(true)
                .setContentIntent(pi);

        nm.notify(++alertNotifCounter, b.build());
    }

    private Notification buildForegroundNotif(String title, String text) {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                this, 1, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(this, CH_SERVICE)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pi)
                .build();
    }

    private void updateForegroundNotif(String title, String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_FG_ID, buildForegroundNotif(title, text));
    }

    private void createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;

            NotificationChannel fg = new NotificationChannel(
                    CH_SERVICE, "Pemantauan Live Pengawas", NotificationManager.IMPORTANCE_LOW);
            fg.setDescription("Menjaga koneksi pemantauan ruang ujian dan lonceng tetap aktif.");
            nm.createNotificationChannel(fg);

            NotificationChannel al = new NotificationChannel(
                    CH_ALARM, "Alarm Lonceng & Pelanggaran", NotificationManager.IMPORTANCE_HIGH);
            al.setDescription("Notifikasi darurat pelanggaran ujian, tukar jadwal, dan perubahan token.");
            al.setSound(null, null);
            al.enableVibration(false);
            nm.createNotificationChannel(al);
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacks(pollTask);
        netExec.shutdownNow();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}