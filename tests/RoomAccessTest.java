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
        System.out.println("PASS RoomAccessTest: "+checks+" checks");
    }
}