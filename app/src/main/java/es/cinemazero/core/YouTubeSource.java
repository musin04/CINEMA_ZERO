package es.cinemazero.core;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/**
 * Parses only officially supported YouTube page URLs, never requests or extracts
 * audiovisual streams. The IFrame player loads YouTube directly in each browser.
 */
public final class YouTubeSource {
    private YouTubeSource() {}

    /** Allows Android ACTION_SEND messages such as "Mira este video: https://youtu.be/..." */
    public static String findSharedUrl(String message) {
        if (message == null) return null;
        java.util.regex.Matcher links = java.util.regex.Pattern.compile("https://[^\\s<>]+").matcher(message);
        while (links.find()) {
            String candidate = links.group();
            while (candidate.endsWith(".") || candidate.endsWith(",") ||
                    candidate.endsWith(")") || candidate.endsWith(";") ||
                    candidate.endsWith("!")) candidate=candidate.substring(0,candidate.length()-1);
            try {
                if (parseVideoId(candidate) != null) return candidate;
            } catch (IllegalArgumentException invalid) {
                // Ignore malformed links in an arbitrary share message.
            }
        }
        return null;
    }

    /** Returns null for non-YouTube links; rejects malformed YouTube links. */
    public static String parseVideoId(String input) {
        if (input == null) return null;
        URI uri;
        try { uri = new URI(input.trim()); }
        catch (URISyntaxException e) { return null; }
        String host = uri.getHost();
        if (host == null) return null;
        host = host.toLowerCase(Locale.ROOT);
        boolean shortHost = host.equals("youtu.be");
        boolean longHost = host.equals("youtube.com") || host.equals("www.youtube.com")
                || host.equals("m.youtube.com") || host.equals("music.youtube.com")
                || host.equals("youtube-nocookie.com") || host.equals("www.youtube-nocookie.com");
        if (!shortHost && !longHost) return null;
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo() != null
                || (uri.getPort() != -1 && uri.getPort() != 443)) {
            throw new IllegalArgumentException("YouTube requiere una URL HTTPS valida");
        }
        String path = uri.getPath();
        if (path == null) throw new IllegalArgumentException("Enlace de YouTube incompleto");
        String id = null;
        if (shortHost) {
            String[] parts = path.split("/");
            if (parts.length == 2) id = parts[1];
        } else if (path.equals("/watch") || path.equals("/watch/")) {
            String query = uri.getRawQuery();
            if (query != null) for (String pair : query.split("&")) {
                String[] kv = pair.split("=", 2);
                if (kv.length == 2 && kv[0].equals("v")) {
                    id = kv[1]; // IDs are ASCII; reject encoded input instead of depending on newer Android URLDecoder overloads.
                    break;
                }
            }
        } else {
            String[] parts=path.split("/");
            if (parts.length == 3 &&
                (parts[1].equals("shorts") || parts[1].equals("embed") ||
                 parts[1].equals("live") || parts[1].equals("v"))) id=parts[2];
        }
        if (id == null || !id.matches("[A-Za-z0-9_-]{11}")) {
            throw new IllegalArgumentException("Enlace YouTube no compatible: usa un video normal, Shorts o enlace de directo");
        }
        return id;
    }
}
