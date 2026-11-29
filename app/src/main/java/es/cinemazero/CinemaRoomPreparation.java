package es.cinemazero;

import android.content.Context;
import es.cinemazero.core.RoomHttpServer;
import es.cinemazero.core.SharedRoom;
import es.cinemazero.core.RoomCheckpointStore;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Prepares private room material before the service publishes a listening socket. */
final class CinemaRoomPreparation {
    static final class Prepared {
        final SharedRoom room;
        final RoomHttpServer server;
        final File createdDemo;
        Prepared(SharedRoom room,RoomHttpServer server,File createdDemo){this.room=room;this.server=server;this.createdDemo=createdDemo;}
    }
    static Prepared prepare(Context context,int port,String kind,String path,String title,String previousToken,String previousPin,String previousOwner,boolean recovering)throws IOException{
        File createdDemo=null;
        RoomHttpServer preparedServer=null;
        try{
                SharedRoom newRoom;
                if ("file".equals(kind)) {
                    if (path == null) throw new IOException("Falta seleccionar un vídeo");
                    File f = new File(path).getCanonicalFile();
                    File cache = context.getCacheDir().getCanonicalFile();
                    if (!f.getParentFile().equals(cache) || !f.getName().startsWith("cinema-video-")) {
                        throw new IOException("Solo se permiten archivos importados en la aplicación");
                    }
                    newRoom = new SharedRoom(title,f,null,previousToken,previousPin,previousOwner);
                } else if ("demo".equals(kind)) {
                    // The beginner's LIVE room must survive Activity recreation/rotation.
                    // Prepare its bounded local placeholder within this foreground service.
                    File example = new File(context.getCacheDir(),
                        "cinema-video-live-"+android.os.SystemClock.elapsedRealtime()+".mp4");
                    createdDemo=example;
                    try (InputStream source=context.getAssets().open("prueba-cinema-zero.mp4");
                         OutputStream destination=new BufferedOutputStream(new FileOutputStream(example))) {
                        byte[] block=new byte[32*1024];int got;long copied=0;
                        while((got=source.read(block))!=-1){
                            copied+=got;
                            if(copied>50_000_000L)throw new IOException("Vídeo de prueba demasiado grande");
                            destination.write(block,0,got);
                        }
                        if(copied==0)throw new IOException("Vídeo de prueba vacío");
                    }catch(IOException failure){
                        example.delete();
                        throw failure;
                    }
                    newRoom = new SharedRoom(title,example,null,previousToken,previousPin,previousOwner);
                } else if ("url".equals(kind)) {
                    newRoom = new SharedRoom(title,null,path,previousToken,previousPin,previousOwner);
                } else throw new IOException("Fuente de vídeo inválida");
                // App-private, excluded from Android backup. Restore before accepting requests.
                newRoom.attachCheckpoint(new RoomCheckpointStore(checkpointFile(context,newRoom.token)),recovering);
                String template;
                try (InputStream input = context.getAssets().open("watch.html")) {
                    ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                    byte[] bytes = new byte[4096]; int n;
                    while ((n = input.read(bytes)) != -1) buffer.write(bytes, 0, n);
                    template = buffer.toString(StandardCharsets.UTF_8.name());
                }
                byte[] hlsPlayer = new byte[0];
                // HLS can be introduced later by the playlist; keep its
                // browser decoder available for every room from the start.
                {
                    try (InputStream js = context.getAssets().open("hls.min.js")) {
                        ByteArrayOutputStream library = new ByteArrayOutputStream();
                        byte[] block = new byte[16384]; int count;
                        while ((count = js.read(block)) != -1) {
                            if (library.size() + count > 2_000_000) throw new IOException("HLS.js excede el límite");
                            library.write(block, 0, count);
                        }
                        hlsPlayer = library.toByteArray();
                    }catch(java.io.FileNotFoundException decoderMissing){
                        // The optional browser HLS decoder is injected by CI or
                        // the local build script. A direct Android Studio build
                        // must not prevent MP4, demo rooms or LIVE sharing.
                        android.util.Log.w("CinemaLive","HLS.js bundle unavailable; continuing with other formats");
                    }
                }
                RoomHttpServer server = new RoomHttpServer(newRoom, port, template, hlsPlayer,CinemaRelayTransport::open);
                preparedServer=server;
                // DASH.js is served entirely over the private host LAN; no CDN required.
                try(InputStream js=context.getAssets().open("dash.min.js");
                    ByteArrayOutputStream library=new ByteArrayOutputStream()){
                    byte[] block=new byte[16384];int n;
                    while((n=js.read(block))!=-1){
                        if(library.size()+n>4_000_000)throw new IOException("DASH.js excesivo");
                        library.write(block,0,n);
                    }
                    server.setDashPlayer(library.toByteArray());
                }catch(java.io.FileNotFoundException libraryNotBundled){
                    // Local IDE builds may not have run CI's npm bundling yet.
                    // Keep MP4/HLS/YouTube/Live/TV running instead of aborting the room.
                    // The guest DASH decoder explicitly reports that its JS asset is absent.
                }
            return new Prepared(newRoom,server,createdDemo);
        }catch(IOException|RuntimeException|LinkageError failure){
            if(preparedServer!=null)preparedServer.close();
            if(createdDemo!=null)createdDemo.delete();
            throw failure;
        }
    }
    static File checkpointFile(Context context,String token){
        if(token==null||!token.matches("[0-9a-f]{40}"))throw new IllegalArgumentException("Sala inválida");
        return new File(new File(context.getNoBackupFilesDir(),"room-checkpoints"),token+".bin");
    }
}
