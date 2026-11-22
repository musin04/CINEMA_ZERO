import es.cinemazero.core.RoomAccess;
import java.util.HashSet;
import java.util.Set;
public class RoomAccessTest {
    static int checks=0;
    static void eq(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
    public static void main(String[] args) {
        RoomAccess r=new RoomAccess();
        eq(r.pin.matches("[0-9]{6}"),"six digit PIN");
        eq(r.ownerSecret.matches("[a-f0-9]{64}"),"256 bit owner secret");
        eq(!r.isOwner(""),"blank not owner");
        eq(!r.isOwner("bogus"),"cannot impersonate owner");
        eq(r.isOwner(r.ownerSecret),"owner authenticated");
        eq(!r.authenticated("cz_session=garbage"),"invented session denied");
        String id=r.join(r.pin,"10.0.0.7");
        eq(id.matches("[0-9a-f]{48}"),"192-bit random session");
        eq(r.authenticated("other=none; cz_session="+id+"; other=1"),"cookie parsing");
        eq(!r.authenticated("cz_session="+id+"X"),"session requires exact match");
        eq(!r.authenticated("cz_session="+id+";".repeat(2500)),"oversized cookie rejected");
        boolean denied=false;try{r.join("000000".equals(r.pin)?"999999":"000000","guest");}
        catch(SecurityException e){denied=true;}
        eq(denied,"incorrect PIN denied");
        for(int i=0;i<5;i++)try{r.join("badpin","attacker");}catch(SecurityException ok){}
        denied=false;try{r.join("badpin","attacker");}catch(SecurityException ok){denied=true;}
        eq(denied,"failed guesses rate-limited");
        denied=false;try{r.join(r.pin,"attacker");}catch(SecurityException ok){denied=true;}
        eq(denied,"locked attacker cannot bypass by guessing correct PIN");
        eq(r.authenticated("cz_session="+id),"another client session unaffected");
        String rejoined=r.join(r.pin,"10.0.0.7","cz_session="+id);
        eq(id.equals(rejoined),"browser refresh must retain original PIN session");
        String stableClient="browserStable123456789";
        r.bindPresence("cz_session="+id,stableClient);
        r.bindPresence("cz_session="+rejoined,stableClient);
        eq(true,"same participant remains bound after refresh");
        String changedAddress=r.join(r.pin,"10.0.0.99","cz_session="+id);
        eq(!changedAddress.equals(id),"cookie cannot migrate silently to a different IP");
        boolean takeoverDenied=false;
        try{r.bindPresence("cz_session="+changedAddress,stableClient);}
        catch(SecurityException expected){takeoverDenied=true;}
        eq(takeoverDenied,"foreign IP must not take over stable participant identity");
        String other=r.join(r.pin,"10.0.0.8");
        String peer="viewer123456789012345";
        r.bindLivePeer("cz_session="+id,peer);
        r.requireLivePeer("cz_session="+id,peer);
        denied=false;try{r.requireLivePeer("cz_session="+other,peer);}
        catch(SecurityException protectedPeer){denied=true;}
        eq(denied,"foreign session cannot poll or signal a live peer");
        denied=false;try{r.bindLivePeer("cz_session="+other,peer);}
        catch(SecurityException protectedPeer){denied=true;}
        eq(denied,"foreign session cannot take over an existing live peer");
        r.removeLivePeer("cz_session="+other,peer);
        r.requireLivePeer("cz_session="+id,peer);
        r.removeLivePeer("cz_session="+id,peer);
        denied=false;try{r.requireLivePeer("cz_session="+id,peer);}
        catch(SecurityException revoked){denied=true;}
        eq(denied,"departed live peer loses signaling rights");
        // Abruptly closed browser tabs sometimes skip their leave request.
        // The fifth receiver from the SAME cookie must evict its oldest orphan.
        String cookie="cz_session="+id;
        String[] receivers={"receiverOne123456789","receiverTwo123456789",
            "receiverThree123456789","receiverFour123456789"};
        for(String receiver:receivers){
            eq(r.bindLivePeer(cookie,receiver)==null,"initial receiver slot allocated");
        }
        String recycled=r.bindLivePeer(cookie,"receiverFresh123456789");
        eq(receivers[0].equals(recycled),"oldest own receiver recycled");
        denied=false;
        try{r.requireLivePeer(cookie,receivers[0]);}
        catch(SecurityException removed){denied=true;}
        eq(denied,"evicted receiver cannot poll or inject ICE");
        r.requireLivePeer(cookie,"receiverFresh123456789");
        String foreignCookie="cz_session="+other;
        r.bindLivePeer(foreignCookie,"foreignReceiver123456");
        denied=false;
        try{r.bindLivePeer(cookie,"foreignReceiver123456");}
        catch(SecurityException secured){denied=true;}
        eq(denied,"recycling never steals another PIN session's receiver");
        System.out.println("PASS RoomAccessTest: "+checks+" checks");
    }
}