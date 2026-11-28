import es.cinemazero.core.MediaShareLink;

public final class MediaShareLinkTest {
    private static void equal(String expected,String actual){
        if(!java.util.Objects.equals(expected,actual))throw new AssertionError("Unexpected extracted source");
    }
    public static void main(String[] args){
        equal(null,MediaShareLink.findSupportedLink(null));
        equal(null,MediaShareLink.findSupportedLink("x".repeat(6001)));
        equal(null,MediaShareLink.findSupportedLink("http://media.example/movie.mp4"));
        equal(null,MediaShareLink.findSupportedLink("https://127.0.0.1/movie.mp4"));
        equal(null,MediaShareLink.findSupportedLink("https://user:pass@media.example/movie.mp4"));
        equal(null,MediaShareLink.findSupportedLink("https://media.example/page.html"));
        equal(null,MediaShareLink.findSupportedLink("https://www.youtube.com/watch?v=M7lc1UVf-VE"));
        equal("https://media.example/movie.mp4",MediaShareLink.findSupportedLink("Mira https://media.example/movie.mp4!)."));
        equal("https://media.example/master.m3u8?sig=a%2Bb",MediaShareLink.findSupportedLink("https://localhost/bad.mp4 https://media.example/master.m3u8?sig=a%2Bb"));
        equal("https://media.example/movie.mkv",MediaShareLink.findSupportedLink("https://media.example/page.html https://media.example/movie.mkv"));
        System.out.println("PASS shared direct media extraction, format checks and private URL rejection");
    }
}
