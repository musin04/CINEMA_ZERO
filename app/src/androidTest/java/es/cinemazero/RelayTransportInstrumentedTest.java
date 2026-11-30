package es.cinemazero;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import es.cinemazero.core.HlsRelay;
import java.io.IOException;
import java.net.URI;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.fail;

/** No external network required: canonical IP literals must be refused by
 * the actual Android relay transport, before it creates a socket. */
@RunWith(AndroidJUnit4.class)
public final class RelayTransportInstrumentedTest {
    @Test public void privateIpv4AndIpv6Rejected()throws Exception{
        for(String target:new String[]{"https://127.0.0.1/","https://[::1]/","https://[fd00::1]/","https://[64:ff9b::a00:1]/"}){
            try(HlsRelay.RelayResponse ignored=CinemaRelayTransport.open(URI.create(target),"GET",null)){
                fail("Non-public literal reached the transport");
            }catch(IOException expected){
                // Denied by URI validation or the DNS-bound literal policy.
            }
        }
    }
}
