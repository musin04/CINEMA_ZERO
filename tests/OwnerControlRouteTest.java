import es.cinemazero.core.OwnerControlRoute;

/** Native host controls work even after Wi-Fi reconfiguration. */
public final class OwnerControlRouteTest {
    private static void eq(String expected,String actual){
        if(!expected.equals(actual))throw new AssertionError(expected+" != "+actual);
    }
    public static void main(String[] args){
        eq("http://127.0.0.1:8765",OwnerControlRoute.baseUrl("192.168.1.20",8765,true));
        eq("http://127.0.0.1:8765",OwnerControlRoute.baseUrl("10.0.0.55",8765,true));
        // Private owner credentials must never be sent to an unverified
        // network endpoint if Android killed our actual room process.
        for(String ip:new String[]{"192.168.1.20","172.22.5.9"}){
            try{OwnerControlRoute.baseUrl(ip,8765,false);throw new AssertionError();}
            catch(IllegalStateException expected){}
        }
        try{OwnerControlRoute.baseUrl("example.com",8765,true);throw new AssertionError();}
        catch(IllegalArgumentException expected){}
        try{OwnerControlRoute.baseUrl("192.168.1.20",80,true);throw new AssertionError();}
        catch(IllegalArgumentException expected){}
        System.out.println("PASS OwnerControlRouteTest: verified owner loopback and fail-closed LAN fallback");
    }
}
