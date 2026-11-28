package es.cinemazero;

import android.content.Intent;
import android.net.Uri;
import android.text.SpannableString;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class IncomingMediaInstrumentedTest {
    @Test public void acceptsExistingTextAndFileFlows(){
        String youtube="https://youtu.be/M7lc1UVf-VE";
        CinemaIncomingMedia.Result link=CinemaIncomingMedia.parse(new Intent(Intent.ACTION_SEND)
            .setType("text/plain").putExtra(Intent.EXTRA_TEXT,new SpannableString("Mira "+youtube)));
        assertNotNull(link);
        assertEquals(youtube,link.link);
        assertNull(link.file);
        Uri file=Uri.parse("content://example/video/1");
        CinemaIncomingMedia.Result local=CinemaIncomingMedia.parse(new Intent(Intent.ACTION_SEND)
            .setType("video/mp4").putExtra(Intent.EXTRA_STREAM,file));
        assertEquals(file,local.file);
        assertNull(local.link);
        String media="https://media.example/movie.mp4";
        assertEquals(media,CinemaIncomingMedia.parse(new Intent(Intent.ACTION_VIEW,Uri.parse(media))).link);
        assertEquals(file,CinemaIncomingMedia.parse(new Intent(Intent.ACTION_VIEW,file)).file);
    }

    @Test public void browserEntryOnlyAcceptsSupportedHttps(){
        String media="https://media.example/movie.mp4";
        CinemaIncomingMedia.Result accepted=CinemaIncomingMedia.parse(new Intent(Intent.ACTION_VIEW,Uri.parse(media))
            .addCategory(Intent.CATEGORY_BROWSABLE));
        assertEquals(media,accepted.link);
        CinemaIncomingMedia.Result wrongAction=CinemaIncomingMedia.parse(new Intent(Intent.ACTION_SEND)
            .setType("text/plain").putExtra(Intent.EXTRA_TEXT,media).addCategory(Intent.CATEGORY_BROWSABLE));
        assertNotNull(wrongAction);assertNull(wrongAction.link);assertNull(wrongAction.file);
        for(String invalid:new String[]{"content://example/video/1","file:///tmp/movie.mp4",
            "http://media.example/movie.mp4","https://user:pass@media.example/movie.mp4",
            "https://127.0.0.1/movie.mp4","https://media.example/index.html"}){
            CinemaIncomingMedia.Result rejected=CinemaIncomingMedia.parse(new Intent(Intent.ACTION_VIEW,Uri.parse(invalid))
                .addCategory(Intent.CATEGORY_BROWSABLE));
            assertNotNull(rejected);
            assertNull(rejected.link);
            assertNull(rejected.file);
        }
    }

    @Test public void rejectsWrongParcelableWithoutCrashingOrImporting(){
        CinemaIncomingMedia.Result wrong=CinemaIncomingMedia.parse(new Intent(Intent.ACTION_SEND)
            .setType("video/mp4").putExtra(Intent.EXTRA_STREAM,new Intent("unexpected")));
        // API 33+ typed retrieval can safely return null; legacy APIs reject the value.
        if(wrong!=null){assertNull(wrong.link);assertNull(wrong.file);}
        CinemaIncomingMedia.Result unsupported=CinemaIncomingMedia.parse(new Intent(Intent.ACTION_VIEW,
            Uri.parse("javascript:alert(1)")));
        assertNotNull(unsupported);
        assertNull(unsupported.link);
        assertNull(unsupported.file);
        assertNull(CinemaIncomingMedia.parse(new Intent(Intent.ACTION_MAIN)));
        assertNull(CinemaIncomingMedia.parse(null));
    }
}
