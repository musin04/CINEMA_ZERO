package es.cinemazero;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;

/** The foreground notification owns its channel, immutable actions and service type. */
final class CinemaForegroundNotification {
    private static final String CHANNEL="cinemazero-local-stream";
    private static final int NOTIF_ID=731;
    private final Service service;
    CinemaForegroundNotification(Service service){this.service=service;}
    void createChannel(){
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel channel=new NotificationChannel(CHANNEL,"Sala CINEMA ZERO",NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Servidor local activo para compartir vídeos");
            ((NotificationManager)service.getSystemService(android.content.Context.NOTIFICATION_SERVICE)).createNotificationChannel(channel);
        }
    }
    void show(boolean live) {
        // Return to the running task without destroying a visible controller.
        // CLEAR_TOP previously removed child screens when tapping service notification.
        Intent open=service.getPackageManager().getLaunchIntentForPackage(service.getPackageName());
        if(open==null)open=new Intent(service,MainActivity.class)
            .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        PendingIntent pending = PendingIntent.getActivity(service, 0, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stopPending = PendingIntent.getService(service, 1,
            new Intent(service, ShareService.class).setAction(live?ShareService.ACTION_LIVE_STOP:ShareService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent closeRoomPending = PendingIntent.getService(service, 2,
            new Intent(service, ShareService.class).setAction(ShareService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder notificationBuilder = new Notification.Builder(service, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(live?"CINEMA ZERO · LIVE SHARE activo":"CINEMA ZERO · Compartiendo vídeo")
            .setContentText(live?"Pantalla en directo · detener LIVE no cierra la sala":"Sala de invitados abierta · puedes cerrarla")
            .setContentIntent(pending)
            .addAction(new Notification.Action.Builder(
                android.R.drawable.ic_media_pause, live?"Detener LIVE":"Cerrar sala", stopPending).build())
            .setOngoing(true);
        if(live)notificationBuilder.addAction(new Notification.Action.Builder(
            android.R.drawable.ic_delete, "Cerrar sala", closeRoomPending).build());
        Notification notification=notificationBuilder.build();
        if (Build.VERSION.SDK_INT >= 29) {
            int type=ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
            if(live)type|=ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
            service.startForeground(NOTIF_ID, notification, type);
        } else service.startForeground(NOTIF_ID, notification);
    }
}
