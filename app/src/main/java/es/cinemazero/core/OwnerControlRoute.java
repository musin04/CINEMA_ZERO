package es.cinemazero.core;

/**
 * A phone managing its OWN running room must not depend on its external LAN IP.
 * RoomHttpServer listens on 0.0.0.0:8765, including the IPv4 loopback.
 * Guest invitations continue to use their real private Wi-Fi / hotspot IP.
 */
public final class OwnerControlRoute {
    private OwnerControlRoute(){}
    public static String baseUrl(String advertisedIp,int port,boolean ownedServerIsRunning){
        // TvRoomLink validates externally advertised addresses. Keep this class
        // deliberately small; it never authorizes access or bypasses the PIN.
        if(port!=8765)throw new IllegalArgumentException("Puerto de sala inválido");
        if(!TvRoomLink.privateIpv4(advertisedIp))
            throw new IllegalArgumentException("Dirección LAN inválida");
        return "http://"+(ownedServerIsRunning?"127.0.0.1":advertisedIp)+":"+port;
    }
}
