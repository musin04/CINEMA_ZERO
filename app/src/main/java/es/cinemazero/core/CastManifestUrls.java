package es.cinemazero.core;

import java.net.URI;

/**
 * Converts the existing signed LAN HLS/DASH relay URLs into absolute,
 * capability-scoped links consumable by Google's Default Media Receiver.
 * Signed remote URL parsing and SSRF restrictions stay in HlsRelay/DashRelay.
 */
public final class CastManifestUrls {
    private CastManifestUrls(){}

    public static String itemBase(String origin,String roomToken,String ticket,long sourceId,String format){
        if(!roomToken.matches("[A-Za-z0-9_-]{8,96}")||
           !ticket.matches("[A-Za-z0-9_-]{43}")||sourceId<=0||
           !("hls".equals(format)||"dash".equals(format)))
            throw new IllegalArgumentException("Enlace Cast incompatible");
        URI base=URI.create(origin);
        if(!"http".equalsIgnoreCase(base.getScheme())||base.getHost()==null||
           base.getPort()<=0||base.getRawUserInfo()!=null||base.getRawPath()==null||
           !base.getRawPath().isEmpty()||base.getRawQuery()!=null||
           base.getRawFragment()!=null)
            throw new IllegalArgumentException("Origen Cast no confiable");
        return base.toString()+"/cast/"+roomToken+"/"+ticket+"/"+sourceId+"/"+format+"/item/";
    }
    public static String rewrite(String signedManifest,String origin,String roomToken,
                                 String ticket,long sourceId,String format){
        if(signedManifest==null)throw new IllegalArgumentException("Manifiesto vacío");
        String from="/"+format+"/"+roomToken+"/item/";
        return signedManifest.replace(from,itemBase(origin,roomToken,ticket,sourceId,format));
    }
}
