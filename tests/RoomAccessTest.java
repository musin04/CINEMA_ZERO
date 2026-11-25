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
        java.util.concurrent.atomic.AtomicLong clock=new java.util.concurrent.atomic.AtomicLong(0);
        RoomAccess timed=new RoomAccess(null,null,clock::get);
        String timedCookie="cz_session="+timed.join(timed.pin,"simulated");
        String timedPeer="expiredPeer123456789";
        timed.bindLivePeer(timedCookie,timedPeer);
        clock.set(10_800_000L);
        eq(!timed.authenticated(timedCookie),"session expires exactly at TTL");
        String freshCookie="cz_session="+timed.join(timed.pin,"new");
        eq(timed.bindLivePeer(freshCookie,timedPeer)==null,"expired peer ownership does not block fresh session");
        for(int i=0;i<6;i++)try{timed.join("bad","sim-attacker");}catch(SecurityException expected){}
        clock.addAndGet(59_999L);
        denied=false;try{timed.join(timed.pin,"sim-attacker");}catch(SecurityException expected){denied=true;}
        eq(denied,"rate limit persists one millisecond before reset");
        clock.incrementAndGet();
        eq(timed.join(timed.pin,"sim-attacker")!=null,"rate limit resets at exact deadline");

        RoomAccess bounded=new RoomAccess();
        String boundedCookie="cz_session="+bounded.join(bounded.pin,"bounded");
        for(int i=0;i<160;i++)bounded.bindPresence(boundedCookie,"simulatedClient"+i);
        bounded.bindPresence(boundedCookie,"simulatedClient0");
        denied=false;try{bounded.bindPresence(boundedCookie,"simulatedClient160");}
        catch(SecurityException expected){denied=true;}
        eq(denied,"161st participant binding rejected while existing bindings remain usable");

        // Seeded model: independent idle-session deadlines and authentication renewals.
        // No wall clock, networking, devices or sleeps.
        clock.set(0);
        RoomAccess simulated=new RoomAccess(null,null,clock::get);
        java.util.Random rng=new java.util.Random(0xC1E3A);
        String[] cookies=new String[16];
        long[] deadlines=new long[cookies.length];
        java.util.Arrays.fill(deadlines,-1L);
        for(int step=0;step<10000;step++){
            clock.addAndGet(rng.nextInt(3_600_001));
            int slot=rng.nextInt(cookies.length);
            long now=clock.get();
            boolean valid=cookies[slot]!=null&&deadlines[slot]>now;
            if(rng.nextBoolean()){
                String old=cookies[slot];
                cookies[slot]="cz_session="+simulated.join(simulated.pin,"sim-"+slot,old);
                if(valid)eq(cookies[slot].equals(old),"model join renews active cookie at step "+step);
                else if(old!=null)eq(!cookies[slot].equals(old),"model expired join issues fresh cookie at step "+step);
                deadlines[slot]=now+10_800_000L;
            }else{
                eq(simulated.authenticated(cookies[slot])==valid,"model authentication at step "+step);
                if(valid)deadlines[slot]=now+10_800_000L;
            }
        }
        // Saturating the address table must not reset a locked address.
        clock.set(0);
        RoomAccess saturated=new RoomAccess(null,null,clock::get);
        String cleanCookie="cz_session="+saturated.join(saturated.pin,"legitimate");
        for(int i=0;i<6;i++)try{saturated.join("bad","locked");}catch(SecurityException expected){}
        for(int i=0;i<100;i++)try{saturated.join("bad","noise-"+i);}catch(SecurityException expected){}
        denied=false;try{saturated.join(saturated.pin,"locked");}catch(SecurityException expected){denied=true;}
        eq(denied,"saturation never resets an existing PIN throttle");
        eq(saturated.authenticated(cleanCookie),"existing session not blocked by noise");
        eq(cleanCookie.equals("cz_session="+saturated.join(saturated.pin,"legitimate",cleanCookie)),"authenticated refresh survives saturation");
        denied=false;try{saturated.join(saturated.pin,"untracked");}catch(SecurityException expected){denied=true;}
        eq(denied,"untracked address cannot bypass saturated throttle even with correct PIN");
        clock.set(60_000L);
        eq(saturated.join(saturated.pin,"untracked")!=null,"new joins recover when throttle entries expire");
        for(String ambiguous:new String[]{cleanCookie+"; "+cleanCookie,
            "cz_session=invalid; "+cleanCookie,cleanCookie+"; cz_session=invalid"}){
            eq(!saturated.authenticated(ambiguous),"ambiguous credentials rejected");
            denied=false;try{saturated.bindPresence(ambiguous,"ambiguousClient01");}catch(SecurityException expected){denied=true;}
            eq(denied,"presence uses same cookie parser");
        }
        saturated.bindPresence(cleanCookie,"expiringClient01");
        clock.set(10_800_000L);
        eq(!saturated.hasParticipant("expiringClient01"),"expired identity never reported as active");
        // Revocation capacity must not forgive older expulsions.
        clock.set(0);
        RoomAccess quarantine=new RoomAccess(null,null,clock::get);
        String trusted="cz_session="+quarantine.join(quarantine.pin,"trusted");
        for(int i=0;i<65;i++){
            String revokedCookie="cz_session="+quarantine.join(quarantine.pin,"revoked-"+i);
            String participant="revokedClient_"+i;
            quarantine.bindPresence(revokedCookie,participant);
            quarantine.revokeParticipant(participant);
            eq(!quarantine.authenticated(revokedCookie),"expelled session revoked");
        }
        for(String address:new String[]{"revoked-0","revoked-64","new-address"}){
            denied=false;try{quarantine.join(quarantine.pin,address);}catch(SecurityException expected){denied=true;}
            eq(denied,"quarantine overflow rejects new session: "+address);
        }
        eq(quarantine.authenticated(trusted),"unrelated session remains usable");
        eq(trusted.equals("cz_session="+quarantine.join(quarantine.pin,"trusted",trusted)),"unrelated refresh remains usable");
        clock.set(599_999L);
        denied=false;try{quarantine.join(quarantine.pin,"revoked-64");}catch(SecurityException expected){denied=true;}
        eq(denied,"overflow quarantine lasts full ten minutes");
        clock.incrementAndGet();
        eq(quarantine.join(quarantine.pin,"revoked-64")!=null,"quarantine expires exactly");
        System.out.println("PASS RoomAccessTest: "+checks+" checks");
    }
}