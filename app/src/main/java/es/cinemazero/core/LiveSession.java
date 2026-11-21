package es.cinemazero.core;

/**
 * Restricted LAN WebRTC signaling bridge. Android owns MediaProjection and
 * codecs; this pure-Java contract keeps RoomHttpServer testable on a JDK.
 * No offers, ICE or captured video ever pass through a remote backend.
 */
public interface LiveSession {
    /** Public-to-room status. Never disclose private URLs or capture permission tokens. */
    String statusJson();
    /** Browser sends SDP offer in Base64; host answers asynchronously. */
    void offer(String clientId, String offerSdp);
    /** Read host SDP answer + pending host ICE candidates. */
    String poll(String clientId);
    /** Receive one trickle ICE candidate from an authenticated room browser. */
    void candidate(String clientId, String mid, int line, String candidate);
    /** Leave without stopping the host projection for other viewers. */
    void leave(String clientId);
}