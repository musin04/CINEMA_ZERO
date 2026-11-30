package es.cinemazero.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.io.IOException;

/** Extract supported direct HTTPS media from Android shares without UI or network access. */
public final class MediaShareLink {
    private static final Pattern LINKS=Pattern.compile("https://[^\\s<>]+");
    private MediaShareLink(){}
    public static String findSupportedLink(String message){
        if(message==null||message.length()>6000)return null;
        Matcher links=LINKS.matcher(message);
        while(links.find()){
            String candidate=links.group();
            while(candidate.endsWith(".")||candidate.endsWith(",")||candidate.endsWith(")")||
                candidate.endsWith(";")||candidate.endsWith("!"))
                candidate=candidate.substring(0,candidate.length()-1);
            try{
                if(FormatSupport.nativePreviewCandidate(FormatSupport.detect(candidate))){
                    HlsRelay.validateUri(candidate);
                    return candidate;
                }
            }catch(IOException|IllegalArgumentException rejected){
                // An invalid shared URL is ordinary user input, not a crash.
            }
        }
        return null;
    }
}
