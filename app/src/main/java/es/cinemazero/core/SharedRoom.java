package es.cinemazero.core;

import java.io.File;
import java.security.SecureRandom;
import java.util.Locale;

/** Session state and source, no Android dependencies. */
public final class SharedRoom {
    public final String token;
    public final String title;
    public final File localFile;
    public final String remoteUrl;
    public final String youtubeId;
    private boolean playing = false;
    private double anchorTime = 0.0;
    private long anchorNano = System.nanoTime();
    private long revision = 0;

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
        return new Snapshot(playing, positionNow(), revision);
    }

    /** Client requests are serialized; state is shared with every participant. */
    public synchronized Snapshot command(String action, double time) {
        if (action == null || Double.isNaN(time) || Double.isInfinite(time)) {
            throw new IllegalArgumentException("Control inválido");
        }
        switch (action) {
            case "play":
                // Play must preserve the authoritative shared position, never a stale
                // position from a participant that hasn't synchronized yet.
                if (!playing) {
                    anchorNano = System.nanoTime();
                    playing = true;
                }
                break;
            case "pause":
                // A participant with buffering, delayed YouTube or autoplay blocked
                // can have a wildly different local clock. Pause at server time.
                if (playing) {
                    anchorTime = positionNow();
                    playing = false;
                }
                break;
            case "seek":
                anchorTime = Math.max(0, Math.min(86400, time));
                anchorNano = System.nanoTime();
                break;
            default:
                throw new IllegalArgumentException("Control desconocido");
        }
        revision++;
        return snapshot();
    }

    public static final class Snapshot {
        public final boolean playing;
        public final double position;
        public final long revision;
        private Snapshot(boolean playing, double position, long revision) {
            this.playing = playing;
            this.position = position;
            this.revision = revision;
        }
        public String toJson() {
            return String.format(Locale.US,
                "{\"playing\":%s,\"position\":%.3f,\"revision\":%d}",
                playing ? "true" : "false", position, revision);
        }
    }
}
