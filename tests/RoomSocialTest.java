import es.cinemazero.core.RoomSocial;
import java.util.regex.Pattern;

/** No Android dependencies: bounded state, moderation, Unicode and spam controls. */
public final class RoomSocialTest {
    static int checks;
    static void eq(boolean condition,String message){
        checks++;if(!condition)throw new AssertionError(message);
    }
    static void fails(Runnable action,Class<? extends Throwable> type,String message){
        boolean rejected=false;
        try{action.run();}catch(Throwable error){rejected=type.isInstance(error);}
        eq(rejected,message);
    }
    public static void main(String[] args){
        RoomSocial room=new RoomSocial();
        eq(room.snapshot().json.contains("\"enabled\":true"),"enabled initially");
        eq(room.snapshot().json.contains("\"events\":[]"),"empty history");
        room.publish("session-1","Invitado","chat","¡Hola! <img src=x onerror=alert(1)>");
        RoomSocial.State first=room.snapshot();
        eq(first.revision==1,"revision increments");
        for(int i=0;i<1000;i++)eq(room.snapshot()==first,"unchanged social snapshot reused");
        eq(first.json.contains("<img src=x onerror=alert(1)>"),"chat preserved as data");
        eq(first.json.contains("\"name\":\"Invitado\""),"display name carried from room");
        fails(()->room.publish("session-1","Invitado","chat","spam"),
            RoomSocial.ThrottledException.class,"same cookie throttles chat");
        room.publish("session-1","Invitado","reaction","❤️");
        eq(room.snapshot().json.contains("\"text\":\"❤️\""),"heart reaction keeps variation selector");
        fails(()->room.publish("session-1","Invitado","reaction","😂"),
            RoomSocial.ThrottledException.class,"reactions throttled independently");
        fails(()->room.publish("session-2","Invitado","reaction","💣"),
            IllegalArgumentException.class,"arbitrary reactions rejected");
        fails(()->room.publish("session-2","Invitado","chat","   "),
            IllegalArgumentException.class,"empty messages rejected");
        fails(()->room.publish("session-2","Invitado","chat","x".repeat(161)),
            IllegalArgumentException.class,"oversized chat rejected");
        room.setEnabled(false);
        eq(room.snapshot()!=first&&!room.snapshot().json.contains("\"enabled\":true"),"moderation invalidates cached snapshot");
        eq(!room.enabled(),"host can mute all");
        fails(()->room.publish("session-2","Invitado","chat","hola"),
            SecurityException.class,"muted chat denied");
        room.setEnabled(true);
        room.publish("session-2","\u202EAnfitrión\u202C","chat","x\\\"y\n\u202Efin");
        eq(room.snapshot().json.contains("x\\\\\\\"y"),"JSON special characters escaped");
        eq(!room.snapshot().json.contains("\u202E"),"bidi controls removed");
        for(int i=0;i<80;i++)room.publish("user-"+i,"Usuario "+i,"chat","mensaje "+i);
        RoomSocial.State bounded=room.snapshot();
        eq(bounded.json.contains("mensaje 79"),"latest messages retained");
        eq(!bounded.json.contains("mensaje 0\""),"oldest message evicted");
        eq(bounded.json.split("\"kind\":\"chat\"",-1).length-1==RoomSocial.MAX_CHAT,
            "chat buffer strictly bounded");
        room.clear();
        eq(room.snapshot().json.contains("\"events\":[]"),"clear erases chat and reactions");
        eq(room.snapshot().revision>bounded.revision,"clear pushes another revision");
        room.presence("join","Sara");
        eq(room.snapshot().json.contains("\"kind\":\"join\""),"join event published");
        eq(room.snapshot().json.contains("Sara"),"known name reported");
        room.presence("leave","Sara");
        eq(room.snapshot().json.contains("\"kind\":\"leave\""),"leave event published");
        room.clear();
        eq(room.snapshot().json.contains("\"events\":[]"),"clear removes presence notices");
        java.util.concurrent.atomic.AtomicLong elapsed=new java.util.concurrent.atomic.AtomicLong(0);
        java.util.concurrent.atomic.AtomicLong wall=new java.util.concurrent.atomic.AtomicLong(1_700_000_000_000L);
        RoomSocial expiry=new RoomSocial(elapsed::get,wall::get);
        expiry.publish("expiry-user","Invitado","reaction","🔥");
        RoomSocial.State withReaction=expiry.snapshot();
        wall.addAndGet(86_400_000L);
        eq(expiry.snapshot()==withReaction,"forward wall-clock jump never expires fresh reaction");
        fails(()->expiry.publish("expiry-user","Invitado","reaction","😂"),
            RoomSocial.ThrottledException.class,"forward wall-clock jump never bypasses cooldown");
        wall.addAndGet(-172_800_000L);
        elapsed.set(899);
        fails(()->expiry.publish("expiry-user","Invitado","reaction","😂"),
            RoomSocial.ThrottledException.class,"cooldown remains active one ms before deadline");
        elapsed.set(900);
        expiry.publish("expiry-user","Invitado","reaction","😂");
        eq(expiry.snapshot().json.contains("😂"),"cooldown ends exactly at deadline despite wall-clock rollback");
        elapsed.set(11999);
        eq(expiry.snapshot().json.contains("🔥"),"reaction survives until exact expiry");
        elapsed.set(12000);
        RoomSocial.State expired=expiry.snapshot();
        eq(expired.json.contains("😂"),"later reaction retains independent TTL");
        elapsed.set(12900);
        eq(expiry.snapshot().json.contains("\"events\":[]"),"all reactions expire independently");
        eq(expired.revision>withReaction.revision&&!expired.json.contains("🔥"),"reaction expiry invalidates cached JSON and advances revision");
        RoomSocial memory=new RoomSocial(elapsed::get,wall::get);
        memory.mark("guest","Ana",7,"Escena <b>",92.9);
        eq(memory.snapshot().json.contains("\"positionSeconds\":92"),"authoritative whole seconds");
        eq(memory.snapshot().json.contains("\"sourceId\":7"),"source identity retained");
        fails(()->memory.mark("guest","Ana",7,"Escena",99),RoomSocial.ThrottledException.class,"moment cooldown");
        fails(()->memory.mark("other","Ana",7,"Escena",Double.NaN),IllegalArgumentException.class,"invalid clock");
        for(int i=0;i<30;i++)memory.mark("m"+i,"Ana",7,"Escena "+i,i);
        eq(memory.snapshot().json.split("\"kind\":\"moment\"",-1).length-1==RoomSocial.MAX_MOMENTS,"bounded timeline");
        memory.setEnabled(false);
        fails(()->memory.mark("other","Ana",7,"Escena",9),SecurityException.class,"moderation covers moments");
        memory.clear();
        eq(memory.snapshot().json.contains("\"events\":[]"),"clear includes moments");
        System.out.println("PASS RoomSocialTest: "+checks+" checks");
    }
}
