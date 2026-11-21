package es.cinemazero.core;

import java.io.File;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Iterator;

/** Session state and source, no Android dependencies. */
public final class SharedRoom {
    public final String token;
    public final String title;
    public final File localFile;
    public final String remoteUrl;
    public final String youtubeId;
    private boolean playing = false;
    private boolean ended = false; // terminal state, not inferred from an ever-growing clock
    private double anchorTime = 0.0;
    private long anchorNano = System.nanoTime();
    private long revision = 0;
    // Ephemeral LAN presence only. No accounts, IP addresses or persistence.
    private static final long PRESENCE_TTL_NANOS = 15_000_000_000L;
    private final Map<String, ClientPresence> clients = new LinkedHashMap<>();
    private static final class ClientPresence {
        String state;
        long seenAt;
        ClientPresence(String state, long seenAt) { this.state = state; this.seenAt = seenAt; }
    }
    private void expireClients(long now) {
        Iterator<ClientPresence> iterator = clients.values().iterator();
        while (iterator.hasNext()) {
            if (now - iterator.next().seenAt > PRESENCE_TTL_NANOS) iterator.remove();
        }
    }
    public synchronized Snapshot heartbeat(String client, String state) {
        if (client == null || !client.matches("[A-Za-z0-9_-]{12,64}") ||
            state == null || !(state.equals("loading") || state.equals("ready") ||
                state.equals("playing") || state.equals("blocked") || state.equals("error"))) {
            throw new IllegalArgumentException("Estado del invitado invalido");
        }
        long now = System.nanoTime();
        expireClients(now);
        if (!clients.containsKey(client) && clients.size() >= 32) {
            throw new IllegalArgumentException("Sala con demasiados clientes");
        }
        clients.put(client, new ClientPresence(state, now));
        return snapshot();
    }


    public SharedRoom(String title, File localFile, String remoteUrl) {
        if ((localFile == null) == (remoteUrl == null)) {
            throw new IllegalArgumentException("Define exactamente una fuente de vídeo");
        }
        if (localFile != null && (!localFile.isFile() || !localFile.canRead())) {
            throw new IllegalArgumentException("Archivo de vídeo inaccesible");
        }
        if (remoteUrl != null && !remoteUrl.startsWith("https://")) {
            throw new IllegalArgumentException("Solo se aceptan enlaces HTTPS directos");
        }
        this.title = title == null || title.trim().isEmpty() ? "Nuestra sala" : title.trim();
        this.localFile = localFile;
        this.remoteUrl = remoteUrl;
        this.youtubeId = YouTubeSource.parseVideoId(remoteUrl);
        byte[] secret = new byte[20];
        new SecureRandom().nextBytes(secret);
        StringBuilder key = new StringBuilder(40);
        for (byte b : secret) key.append(String.format(Locale.US, "%02x", b & 0xff));
        this.token = key.toString();
    }

    private double positionNow() {
        if (!playing) return anchorTime;
        return anchorTime + Math.max(0, System.nanoTime() - anchorNano) / 1_000_000_000.0;
    }

    public synchronized Snapshot snapshot() {
        expireClients(System.nanoTime());
        int playingClients = 0, readyClients = 0, blockedClients = 0;
        for (ClientPresence client : clients.values()) {
            if ("playing".equals(client.state)) playingClients++;
            if ("ready".equals(client.state) || "playing".equals(client.state)) readyClients++;
            if ("blocked".equals(client.state)) blockedClients++;
        }
        return new Snapshot(playing, ended, positionNow(), revision,
            clients.size(), readyClients, playingClients, blockedClients);
    }

    /** Client requests are serialized; the server owns the playback clock. */
    public synchronized Snapshot command(String action, double time) {
        return command(action,time,-1);
    }

    /**
     * End reports require the revision seen at the time of the player event.
     * Delayed end events must never stop an intentional replay or seek.
     */
    public synchronized Snapshot command(String action, double time, long expectedRevision) {
        if (action == null || Double.isNaN(time) || Double.isInfinite(time)) {
            throw new IllegalArgumentException("Control inválido");
        }
        switch (action) {
            case "play":
                // An ended room can only restart via an explicit "replay" action.
                if (ended || playing) return snapshot();
                anchorNano = System.nanoTime();
                playing = true;
                break;
            case "pause":
                if (ended || !playing) return snapshot();
                anchorTime = positionNow();
                playing = false;
                break;
            case "seek":
                anchorTime = Math.max(0, Math.min(86400, time));
                anchorNano = System.nanoTime();
                // Seeking away from the terminal frame is an explicit user action.
                ended = false;
                break;
            case "replay":
                anchorTime = 0.0;
                anchorNano = System.nanoTime();
                playing = true;
                ended = false;
                break;
            case "end":
                if (ended || expectedRevision != revision || time <= 0) return snapshot();
                anchorTime = Math.max(0, Math.min(86400, time));
                playing = false;
                ended = true;
                break;
            default:
                throw new IllegalArgumentException("Control desconocido");
        }
        revision++;
        return snapshot();
    }

    public static final class Snapshot {
        public final boolean playing;
        public final boolean ended;
        public final double position;
        public final long revision;
        public final int connected, ready, playingClients, blocked;
        private Snapshot(boolean playing, boolean ended, double position, long revision,
                         int connected, int ready, int playingClients, int blocked) {
            this.playing=playing;
            this.ended=ended;
            this.position=position;
            this.revision=revision;
            this.connected=connected;
            this.ready=ready;
            this.playingClients=playingClients;
            this.blocked=blocked;
        }
        public String toJson() {
            return String.format(Locale.US,
                "{\"playing\":%s,\"ended\":%s,\"position\":%.3f,\"revision\":%d,\"connected\":%d,\"ready\":%d,\"playingClients\":%d,\"blocked\":%d}",
                playing ? "true" : "false", ended ? "true" : "false", position, revision,
                connected, ready, playingClients, blocked);
        }
    }
}
