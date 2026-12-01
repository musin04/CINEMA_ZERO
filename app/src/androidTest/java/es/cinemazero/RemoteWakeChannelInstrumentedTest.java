package es.cinemazero;

import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okio.ByteString;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class RemoteWakeChannelInstrumentedTest {
    private static final String TICKET=String.format(Locale.ROOT,"%064x",1);
    private static final class Socket implements WebSocket{
        final Request request;
        final List<String> messages=new ArrayList<>();
        boolean cancelled;
        Socket(Request request){this.request=request;}
        public Request request(){return request;}
        public long queueSize(){return 0L;}
        public boolean send(String text){messages.add(text);return true;}
        public boolean send(ByteString bytes){throw new AssertionError("Unexpected binary message");}
        public boolean close(int code,String reason){return true;}
        public void cancel(){cancelled=true;}
        Response response(String protocol){
            return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(101).message("Switching Protocols").header("Sec-WebSocket-Protocol",protocol).build();
        }
    }
    @Test public void onlyAppliedRevisionsAreAcknowledgedAndOldCallbacksAreIgnored()throws Exception{
        List<Socket> sockets=new ArrayList<>();
        RemoteWakeChannel channel=new RemoteWakeChannel((req,listener)->{Socket ws=new Socket(req);sockets.add(ws);return ws;});
        channel.connect("https://cinema.example","room",TICKET);
        Socket first=sockets.get(0);
        assertNull(first.request.url().query());
        assertEquals("cinema.v1, ticket."+TICKET,first.request.header("Sec-WebSocket-Protocol"));
        channel.onOpen(first,first.response("cinema.v1"));channel.onMessage(first,"{\"revision\":7}");
        channel.applied(6,false);assertTrue(first.messages.isEmpty());assertEquals(7,channel.pending());
        channel.applied(7,true);assertEquals("{\"ack\":7}",first.messages.get(0));
        assertTrue(channel.needsSnapshot(SystemClock.elapsedRealtime()));
        channel.applied(-1,false);assertFalse(channel.needsSnapshot(SystemClock.elapsedRealtime()));
        channel.close();assertTrue(first.cancelled);
        channel.connect("https://cinema.example","room",TICKET);
        channel.onMessage(first,"{\"revision\":8}");channel.onFailure(first,new IOException(),null);
        assertEquals(-1,channel.pending());assertFalse(channel.shouldConnect(Long.MAX_VALUE));
        channel.close();
    }
    @Test public void rejectedProtocolAndFailedSocketsReturnToHttpWithBackoff()throws Exception{
        List<Socket> sockets=new ArrayList<>();
        RemoteWakeChannel channel=new RemoteWakeChannel((req,listener)->{Socket ws=new Socket(req);sockets.add(ws);return ws;});
        try{channel.connect("https://cinema.example","room","invalid");fail("Invalid ticket");}catch(IOException expected){}
        assertTrue(sockets.isEmpty());
        channel.connect("https://cinema.example","room",TICKET);
        Socket socket=sockets.get(0);channel.onOpen(socket,socket.response("other"));assertTrue(socket.cancelled);
        channel.onFailure(socket,new IOException(),null);
        long now=SystemClock.elapsedRealtime();
        assertTrue(channel.needsSnapshot(now));assertFalse(channel.shouldConnect(now));assertTrue(channel.shouldConnect(now+10000));
        channel.close();
    }
}
