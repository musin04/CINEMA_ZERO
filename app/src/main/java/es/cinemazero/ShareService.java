package es.cinemazero;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import es.cinemazero.core.RoomHttpServer;
import es.cinemazero.core.SharedRoom;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public final class ShareService extends Service {
    public static final String ACTION_START = "es.cinemazero.START";
    public static final String ACTION_STOP = "es.cinemazero.STOP";
    public static final String EXTRA_KIND = "kind";
    public static final String EXTRA_PATH = "path";
    public static final String EXTRA_TITLE = "title";
    private static final String CHANNEL = "cinemazero-local-stream";
    private static final int NOTIF_ID = 731;
    private static final int PORT = 8765;
    private final ExecutorService tasks = Executors.newSingleThreadExecutor();
    private RoomHttpServer roomServer;
    private final AtomicInteger generation = new AtomicInteger();

    @Override public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "Sala CINEMA ZERO",
                NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Servidor local activo para compartir vídeos");
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(channel);
        }
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        String action = intent.getAction();
        if (ACTION_STOP.equals(action)) {
            generation.incrementAndGet();
            stopSharing();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!ACTION_START.equals(action)) return START_NOT_STICKY;
        startVisibleNotification();
        final String kind = intent.getStringExtra(EXTRA_KIND);
        final String path = intent.getStringExtra(EXTRA_PATH);
        final String title = intent.getStringExtra(EXTRA_TITLE);
        final int epoch = generation.incrementAndGet();
        state("Preparando sala…", "");
        tasks.execute(() -> {
            try {
                stopEngineOnly();
                if (epoch != generation.get()) return;
                SharedRoom newRoom;
                if ("file".equals(kind)) {
                    if (path == null) throw new IOException("Falta seleccionar un vídeo");
                    File f = new File(path).getCanonicalFile();
                    File cache = getCacheDir().getCanonicalFile();
                    if (!f.getParentFile().equals(cache) || !f.getName().startsWith("cinema-video-")) {
                        throw new IOException("Solo se permiten archivos importados en la aplicación");
                    }
                    newRoom = new SharedRoom(title, f, null);
                } else if ("url".equals(kind)) {
                    newRoom = new SharedRoom(title, null, path);
                } else throw new IOException("Fuente de vídeo inválida");
                String template;
                try (InputStream input = getAssets().open("watch.html")) {
                    ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                    byte[] bytes = new byte[4096]; int n;
                    while ((n = input.read(bytes)) != -1) buffer.write(bytes, 0, n);
                    template = buffer.toString(StandardCharsets.UTF_8.name());
                }
                byte[] hlsPlayer = new byte[0];
                // HLS can be introduced later by the playlist; keep its
                // browser decoder available for every room from the start.
                {
                    try (InputStream js = getAssets().open("hls.min.js")) {
                        ByteArrayOutputStream library = new ByteArrayOutputStream();
                        byte[] block = new byte[16384]; int count;
                        while ((count = js.read(block)) != -1) {
                            if (library.size() + count > 2_000_000) throw new IOException("HLS.js excede el límite");
                            library.write(block, 0, count);
                        }
                        hlsPlayer = library.toByteArray();
                    }
                }
                RoomHttpServer server = new RoomHttpServer(newRoom, PORT, template, hlsPlayer);
                server.start();
                if (epoch != generation.get()) { server.close(); return; }
                synchronized (this) { roomServer = server; }
                state("EMITIENDO",newRoom.token,newRoom.access.pin,newRoom.access.ownerSecret);
            } catch (Exception e) {
                if (epoch == generation.get()) {
                    state("ERROR: " + e.getMessage(), "");
                    stopSelf();
                }
            }
        });
        return START_NOT_STICKY;
    }

    private void startVisibleNotification() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pending = PendingIntent.getActivity(this, 0, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stopPending = PendingIntent.getService(this, 1,
            new Intent(this, ShareService.class).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("CINEMA ZERO · Compartiendo vídeo")
            .setContentText("Toca para ver la sala y detener la emisión")
            .setContentIntent(pending)
            .addAction(new Notification.Action.Builder(
                android.R.drawable.ic_media_pause, "Detener", stopPending).build())
            .setOngoing(true).build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } else startForeground(NOTIF_ID, notification);
    }
    private void state(String message, String token) {
        state(message,token,"","");
    }
    private void state(String message, String token, String pin, String ownerSecret) {
        getSharedPreferences("session", MODE_PRIVATE).edit()
            .putString("status",message).putString("token",token)
            .putString("pin",pin).putString("ownerSecret",ownerSecret).apply();
    }
    private synchronized void stopEngineOnly() {
        if (roomServer != null) { roomServer.close(); roomServer = null; }
    }
    private void stopSharing() {
        stopEngineOnly();
        state("DETENIDO", "");
        stopForeground(STOP_FOREGROUND_REMOVE);
    }
    @Override public void onDestroy() {
        generation.incrementAndGet();
        stopEngineOnly();
        // Preserve the diagnostic error message if server startup failed.
        String status = getSharedPreferences("session", MODE_PRIVATE).getString("status", "");
        if ("EMITIENDO".equals(status) || status.startsWith("Preparando")) {
            state("DETENIDO", "");
        }
        tasks.shutdownNow();
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
