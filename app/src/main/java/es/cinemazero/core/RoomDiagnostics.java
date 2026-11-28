package es.cinemazero.core;

import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.function.LongSupplier;

/** Bounded local evidence, no URLs, IPs, credentials, exception messages or user content. */
public final class RoomDiagnostics {
    public enum Code {
        LISTENER_FAILED("listener","accept_failed","rebind_same_port",3),
        LISTENER_RECOVERED("listener","rebound","none",0),
        LISTENER_EXHAUSTED("listener","retry_exhausted","restart_room",4),
        HTTP_SATURATED("http","worker_limit","retry_with_backoff",2),
        LIVE_SATURATED("live","signaling_limit","retry_with_backoff",2),
        MEDIA_SATURATED("media","stream_limit","retry_with_backoff",2),
        LIVE_FAILURE("live","operation_failed","retry_status",2),
        LIVE_RECOVERED("live","status_available","none",0),
        STORAGE_FAILURE("storage","commit_failed","check_storage",3),
        STORAGE_RECOVERED("storage","commit_confirmed","none",0),
        STORAGE_ROLLBACK_FAILED("storage","rollback_failed","restart_room",4),
        REQUEST_FAILURE("http","operation_failed","retry_with_backoff",1),
        UI_FAILURE("ui","operation_failed","retry_action",1),
        CLEANUP_FAILURE("lifecycle","cleanup_failed","retry_action",2),
        NETWORK_MONITOR_FAILURE("network","monitor_failed","check_network",1),
        CAST_FAILURE("cast","operation_failed","retry_cast",2);
        final String component,reason,action; final int severity;
        Code(String component,String reason,String action,int severity){
            this.component=component;this.reason=reason;this.action=action;this.severity=severity;
        }
    }
    private static final long WINDOW=60_000_000_000L;
    private static final int CAPACITY=64;
    private static final class Event {
        final Code code;final long at,id;
        Event(Code code,long at,long id){this.code=code;this.at=at;this.id=id;}
    }
    private final LongSupplier clock;
    private final long started;
    private final ArrayDeque<Event> history=new ArrayDeque<>();
    private final EnumMap<Code,Long> counts=new EnumMap<>(Code.class);
    private final EnumMap<Code,Event> latest=new EnumMap<>(Code.class);
    private long sequence;
    public RoomDiagnostics(){this(System::nanoTime);}
    public RoomDiagnostics(LongSupplier clock){this.clock=java.util.Objects.requireNonNull(clock);started=clock.getAsLong();}
    public synchronized void record(Code code){
        long now=clock.getAsLong();
        long count=counts.getOrDefault(code,0L);
        counts.put(code,count==Long.MAX_VALUE?count:count+1);
        Event event=new Event(code,now,++sequence);
        latest.put(code,event);
        if(history.size()>=CAPACITY)history.removeFirst();
        history.addLast(event);
        switch(code){
            case LISTENER_RECOVERED:latest.remove(Code.LISTENER_FAILED);latest.remove(Code.LISTENER_EXHAUSTED);break;
            case LIVE_RECOVERED:latest.remove(Code.LIVE_FAILURE);break;
            case STORAGE_RECOVERED:latest.remove(Code.STORAGE_FAILURE);break;
            default:break;
        }
    }
    public synchronized void recovered(Code failure,Code recovery){
        if(latest.containsKey(failure))record(recovery);
    }
    public synchronized Code probableCause(){
        long now=clock.getAsLong();Event best=null;
        for(Event event:latest.values()){
            if(event.code.severity==0)continue;
            // Unresolved critical faults remain visible until explicit recovery.
            if(event.code.severity<4&&now-event.at>=WINDOW)continue;
            if(best==null||event.code.severity>best.code.severity||
                event.code.severity==best.code.severity&&event.id>best.id)best=event;
        }
        return best==null?null:best.code;
    }
    public synchronized String toJson(){
        Code cause=probableCause();
        StringBuilder b=new StringBuilder("{\"sequence\":").append(sequence)
            .append(",\"cause\":");
        if(cause==null)b.append("null");
        else b.append("{\"component\":\"").append(cause.component).append("\",\"reason\":\"")
            .append(cause.reason).append("\",\"action\":\"").append(cause.action)
            .append("\",\"severity\":").append(cause.severity).append('}');
        b.append(",\"counts\":{");boolean first=true;
        for(Code code:Code.values()){
            if(!first)b.append(',');first=false;
            b.append('"').append(code.name()).append("\":").append(counts.getOrDefault(code,0L));
        }
        b.append("},\"events\":[");first=true;
        for(Event event:history){
            if(!first)b.append(',');first=false;
            b.append("{\"id\":").append(event.id).append(",\"code\":\"").append(event.code.name())
                .append("\",\"elapsedMs\":").append(Math.max(0,(event.at-started)/1_000_000L)).append('}');
        }
        return b.append("]}").toString();
    }
}
