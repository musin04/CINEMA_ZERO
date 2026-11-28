import es.cinemazero.core.RoomHttpServer;
import es.cinemazero.core.SharedRoom;
import java.nio.file.Files;
import java.nio.file.Path;

/** Local-only test fixture for the actual LAN viewer and HTTP room implementation. */
public final class LanBrowserFixture {
    public static void main(String[] args)throws Exception{
        Path media=Path.of("demo","prueba-cinema-zero.mp4");
        if(!Files.isRegularFile(media))throw new IllegalStateException("Bundled demo is missing");
        SharedRoom room=new SharedRoom("LAN browser regression",media.toFile(),null);
        try(RoomHttpServer server=new RoomHttpServer(room,0,Files.readString(Path.of("app/src/main/assets/watch.html")))){
            server.start();
            System.out.println("READY http://127.0.0.1:"+server.port()+server.path()+"#pin="+room.access.pin+"&owner="+room.access.ownerSecret);
            System.out.flush();
            System.in.read();
        }
    }
}
