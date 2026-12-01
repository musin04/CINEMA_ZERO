package es.cinemazero;

import android.os.SystemClock;
import java.io.IOException;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import org.json.JSONObject;

/** One outstanding revision per host. HTTPS snapshots remain authoritative. */
final class RemoteWakeChannel extends WebSocketListener {
    private static final OkHttpClient CLIENT=new OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false).build();
    private final WebSocket.Factory factory;
    private WebSocket socket;
    private boolean open,cursorDue;
    private int failures;
    private long revision=-1,nextAttempt,lastSnapshot;

    RemoteWakeChannel(){this(CLIENT);}
    RemoteWakeChannel(WebSocket.Factory factory){this.factory=factory;}
    synchronized boolean shouldConnect(long now){return socket==null&&now>=nextAttempt;}
    synchronized void connect(String origin,String room,String ticket)throws IOException{
        if(!ticket.matches("[0-9a-f]{64}"))throw new IOException("Ticket WebSocket inválido");
        if(socket!=null)return;
        Request request=new Request.Builder().url(origin+"/api/rooms/"+room+"/host/socket")
            .header("Origin",origin).header("Sec-WebSocket-Protocol","cinema.v1, ticket."+ticket).build();
        socket=factory.newWebSocket(request,this);
    }
    synchronized void retry(){
        failures=Math.min(6,failures+1);
        nextAttempt=SystemClock.elapsedRealtime()+(1000L<<failures);
    }
    synchronized boolean needsSnapshot(long now){return !open||cursorDue||revision>=0||now-lastSnapshot>=20000;}
    synchronized long pending(){return revision;}
    synchronized void applied(long notice,boolean needsCursorAck){
        cursorDue=needsCursorAck;lastSnapshot=SystemClock.elapsedRealtime();
        if(notice>=0&&notice==revision&&socket!=null&&socket.send("{\"ack\":"+notice+"}"))revision=-1;
    }
    synchronized void close(){
        WebSocket old=socket;socket=null;open=false;cursorDue=false;revision=-1;failures=0;lastSnapshot=0;nextAttempt=0;
        if(old!=null)old.cancel();
    }
    @Override public synchronized void onOpen(WebSocket ws,Response response){
        if(socket!=ws)return;
        if(!"cinema.v1".equals(response.header("Sec-WebSocket-Protocol"))){ws.cancel();return;}
        open=true;lastSnapshot=0;
    }
    @Override public synchronized void onMessage(WebSocket ws,String text){
        if(socket!=ws)return;
        try{
            if(text.length()>80)throw new IOException();
            long value=new JSONObject(text).getLong("revision");
            if(value<0)throw new IOException();
            revision=value;failures=0;
        }catch(Exception invalid){ws.cancel();}
    }
    @Override public synchronized void onClosing(WebSocket ws,int code,String reason){ws.close(code,null);}
    @Override public synchronized void onClosed(WebSocket ws,int code,String reason){lost(ws);}
    @Override public synchronized void onFailure(WebSocket ws,Throwable error,Response response){lost(ws);}
    private void lost(WebSocket ws){if(socket==ws){socket=null;open=false;revision=-1;retry();}}
}
