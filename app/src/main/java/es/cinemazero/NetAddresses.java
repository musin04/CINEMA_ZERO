package es.cinemazero;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

/** Find an address reachable over local Wi-Fi or an Android hotspot. */
public final class NetAddresses {
    private NetAddresses() {}

    public static String localAddress() {
        class Candidate {
            String ip; int priority;
            Candidate(String ip, int priority) { this.ip=ip; this.priority=priority; }
        }
        List<Candidate> found = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface nic = interfaces.nextElement();
                if (!nic.isUp() || nic.isLoopback()) continue;
                String name = nic.getName().toLowerCase(java.util.Locale.ROOT);
                // Do not advertise cellular or VPN addresses; guests could not reach them.
                if (name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("tun") ||
                    name.startsWith("pdp") || name.startsWith("v4-") || name.startsWith("ipsec")) continue;
                // Connected Wi-Fi wins over a concurrently present hotspot AP.
                int priority = (name.startsWith("wlan") || name.startsWith("wifi") ||
                    name.startsWith("mlan") || name.startsWith("wlp")) ? 0 :
                               name.startsWith("swlan") ? 1 :
                               name.startsWith("ap") ? 2 :
                               name.startsWith("eth") ? 3 : 10;
                if(priority==10)continue; // VPN, P2P and virtual NICs are not guest LANs.
                Enumeration<InetAddress> addrs = nic.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (!(addr instanceof Inet4Address) || addr.isLoopbackAddress() ||
                        !addr.isSiteLocalAddress()) continue;
                    found.add(new Candidate(addr.getHostAddress(), priority));
                }
            }
        } catch (Exception ignored) { CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.NETWORK_MONITOR_FAILURE); return null; }
        Collections.sort(found, (a, b) -> Integer.compare(a.priority, b.priority));
        return found.isEmpty() ? null : found.get(0).ip;
    }
}
