package es.cinemazero.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Ephemeral, bounded social timeline for trusted private LAN watch parties.
 * No database, analytics, outbound network traffic, or unbounded chat history.
 * All mutations arrive through authenticated, same-origin HTTP endpoints.
 */
public final class RoomSocial {
    public static final int MAX_CHAT=64;
    public static final int MAX_ACTIVITY=32;
    public static final int MAX_REACTIONS=16;
    public static final int MAX_TEXT_CODEPOINTS=160;
    public static final Set<String> EMOJI=Set.of("❤️","😂","👏","😮","🔥");
    private static final long CHAT_COOLDOWN_MS=2500;
    private static final long REACTION_COOLDOWN_MS=900;
    private static final long REACTION_TTL_MS=12000;
    private static final int MAX_RATE_IDENTITIES=64;
    private final Deque<Event> messages=new ArrayDeque<>();
    private final Deque<Event> reactions=new ArrayDeque<>();
    private final Deque<Event> activity=new ArrayDeque<>();
    public static final int MAX_MOMENTS=24;
    private final Deque<Event> moments=new ArrayDeque<>();
    private final Map<String,Long> lastMoment=new LinkedHashMap<>();
    private final Map<String,Long> lastChat=new LinkedHashMap<>();
    private final Map<String,Long> lastReaction=new LinkedHashMap<>();
    private long revision=0, nextEventId=0;
    private boolean enabled=true;
    private State cachedState;
    private final java.util.function.LongSupplier elapsedMillis,wallMillis;
    public RoomSocial(){this(()->System.nanoTime()/1_000_000L,System::currentTimeMillis);}
    /** Separate display timestamps from elapsed time for deterministic simulations. */
    public RoomSocial(java.util.function.LongSupplier elapsedMillis,
                      java.util.function.LongSupplier wallMillis){
        this.elapsedMillis=java.util.Objects.requireNonNull(elapsedMillis);
        this.wallMillis=java.util.Objects.requireNonNull(wallMillis);
    }

    public static final class ThrottledException extends RuntimeException {
        public ThrottledException(){super("Envía mensajes y reacciones más despacio");}
    }
    public static final class State {
        public final long revision;
        public final String json;
        State(long revision,String json){this.revision=revision;this.json=json;}
    }
    private static final class Event {
        final long id,at,elapsedAt,sourceId,positionSeconds;final String kind,name,text;
        Event(long id,long at,long elapsedAt,String kind,String name,String text){
            this(id,at,elapsedAt,kind,name,text,0,0);
        }
        Event(long id,long at,long elapsedAt,String kind,String name,String text,long sourceId,long positionSeconds){
            this.id=id;this.at=at;this.elapsedAt=elapsedAt;this.kind=kind;this.name=name;this.text=text;
            this.sourceId=sourceId;this.positionSeconds=positionSeconds;
        }
        String toJson(){
            return "{\"id\":"+id+",\"at\":"+at+",\"kind\":"+json(kind)+
                ",\"name\":"+json(name)+",\"text\":"+json(text)+
                ("moment".equals(kind)?",\"sourceId\":"+sourceId+",\"positionSeconds\":"+positionSeconds:"")+"}";
        }
    }
    /** Expensive Unicode controls, bidi overrides and invisible format chars are never broadcast. */
    static String clean(String text) {
        if(text==null)return "";
        StringBuilder out=new StringBuilder(text.length());
        for(int i=0;i<text.length();){
            int cp=text.codePointAt(i);
            i+=Character.charCount(cp);
            if(Character.isISOControl(cp)||Character.getType(cp)==Character.FORMAT)
                continue;
            out.appendCodePoint(cp);
        }
        return out.toString().trim();
    }
    static String json(String value){
        StringBuilder out=new StringBuilder("\"");
        for(int i=0;i<value.length();i++){
            char c=value.charAt(i);
            if(c=='"'||c=='\\')out.append('\\');
            if(c<32)out.append(' ');
            else out.append(c);
        }
        return out.append('"').toString();
    }
    private static void checkRate(Map<String,Long> history,String session,long now,long delay){
        Long last=history.get(session);
        if(last!=null&&now-last<delay)throw new ThrottledException();
        if(history.size()>=MAX_RATE_IDENTITIES&&!history.containsKey(session))
            history.remove(history.keySet().iterator().next());
        history.put(session,now);
    }
    private void expireReactions(long now){
        boolean expired=false;
        while(!reactions.isEmpty()&&now-reactions.peekFirst().elapsedAt>=REACTION_TTL_MS){
            reactions.removeFirst();expired=true;
        }
        if(expired)revision++;
    }
    /**
     * The authenticated session key (not client-selected name/id) is the rate-limit identity.
     * Only the room itself may supply the presence-verified display name.
     */
    public synchronized void publish(String session,String displayName,String kind,String raw){
        if(!enabled)throw new SecurityException("La interacción está pausada por el anfitrión");
        if(session==null||session.isEmpty())throw new SecurityException("Sesión no autorizada");
        if(!"chat".equals(kind)&&!"reaction".equals(kind))
            throw new IllegalArgumentException("Interacción desconocida");
        // Preserve emoji variation selectors; only the fixed allowlist can pass.
        String text="reaction".equals(kind)?(raw==null?"":raw.trim()):clean(raw);
        if("chat".equals(kind)){
            if(text.isEmpty()||text.codePointCount(0,text.length())>MAX_TEXT_CODEPOINTS)
                throw new IllegalArgumentException("Mensaje vacío o excesivo (máximo 160 caracteres)");
        }else if(!EMOJI.contains(text)){
            throw new IllegalArgumentException("Reacción no permitida");
        }
        String name=clean(displayName);
        if(name.isEmpty())name="Invitado";
        if(name.codePointCount(0,name.length())>28)
            name=name.substring(0,name.offsetByCodePoints(0,28));
        long now=elapsedMillis.getAsLong();
        checkRate("chat".equals(kind)?lastChat:lastReaction,session,now,
            "chat".equals(kind)?CHAT_COOLDOWN_MS:REACTION_COOLDOWN_MS);
        Event event=new Event(++nextEventId,wallMillis.getAsLong(),now,kind,name,text);
        Deque<Event> timeline="chat".equals(kind)?messages:reactions;
        timeline.addLast(event);
        while(timeline.size()>("chat".equals(kind)?MAX_CHAT:MAX_REACTIONS))
            timeline.removeFirst();
        expireReactions(now);
        revision++;
    }
    /** Session bookmark stamped from the authoritative room clock/source. */
    public synchronized void mark(String session,String displayName,long sourceId,String sourceTitle,double position){
        if(!enabled)throw new SecurityException("Interacción en pausa");
        if(session==null||session.isEmpty())throw new SecurityException("Sesión no autorizada");
        if(sourceId<1||!Double.isFinite(position)||position<0||position>86400)
            throw new IllegalArgumentException("Momento inválido");
        String name=clean(displayName),title=clean(sourceTitle);
        if(name.isEmpty())name="Invitado";
        if(name.codePointCount(0,name.length())>28)name=name.substring(0,name.offsetByCodePoints(0,28));
        if(title.codePointCount(0,title.length())>72)title=title.substring(0,title.offsetByCodePoints(0,72));
        long now=elapsedMillis.getAsLong();
        checkRate(lastMoment,session,now,3500);
        moments.addLast(new Event(++nextEventId,wallMillis.getAsLong(),now,"moment",name,title,sourceId,(long)Math.floor(position)));
        while(moments.size()>MAX_MOMENTS)moments.removeFirst();
        revision++;
    }
    /** Server-generated, presence-verified notices; never accepts a client-supplied event. */
    public synchronized void presence(String kind,String rawName){
        if(!"join".equals(kind)&&!"leave".equals(kind))
            throw new IllegalArgumentException("Evento de presencia inválido");
        String name=clean(rawName);
        if(name.isEmpty())name="Invitado";
        if(name.codePointCount(0,name.length())>28)
            name=name.substring(0,name.offsetByCodePoints(0,28));
        String text="join".equals(kind)?"ha entrado en la sala":"ha salido de la sala";
        activity.addLast(new Event(++nextEventId,wallMillis.getAsLong(),elapsedMillis.getAsLong(),kind,name,text));
        while(activity.size()>MAX_ACTIVITY)activity.removeFirst();
        revision++;
    }
    public synchronized void setEnabled(boolean value){
        if(enabled!=value){enabled=value;revision++;}
    }
    public synchronized void clear(){
        messages.clear();reactions.clear();activity.clear();moments.clear();revision++;
    }
    public synchronized boolean enabled(){return enabled;}
    public synchronized State snapshot(){
        expireReactions(elapsedMillis.getAsLong());
        if(cachedState!=null&&cachedState.revision==revision)return cachedState;
        List<Event> combined=new ArrayList<>(messages.size()+reactions.size()+activity.size()+moments.size());
        combined.addAll(messages);combined.addAll(reactions);combined.addAll(activity);combined.addAll(moments);
        combined.sort((a,b)->Long.compare(a.id,b.id));
        StringBuilder json=new StringBuilder("{\"enabled\":").append(enabled)
            .append(",\"revision\":").append(revision).append(",\"events\":[");
        for(Event item:combined){
            if(json.charAt(json.length()-1)!='[')json.append(',');
            json.append(item.toJson());
        }
        json.append("]}");
        cachedState=new State(revision,json.toString());
        return cachedState;
    }
}
