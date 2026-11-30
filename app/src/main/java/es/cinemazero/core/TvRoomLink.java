package es.cinemazero.core;

import java.net.URI;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/** Parse a private LAN room invitation without allowing arbitrary remote URLs. */
public final class TvRoomLink {
    private static final Pattern TOKEN=Pattern.compile("[0-9a-f]{40}");
    private static final Pattern PIN=Pattern.compile("[0-9]{6}");
    private TvRoomLink(){}
    public static final class Endpoint {
        public final String host,token,pin;
        public final int port;
        private Endpoint(String host,int port,String token,String pin) {
            this.host=host;this.port=port;this.token=token;this.pin=pin;
        }
        public String baseUrl(){return "http://"+host+":"+port;}
        public String roomUrl(){return baseUrl()+"/room/"+token;}
        public String stateUrl(){return baseUrl()+"/api/state/"+token;}
        public String joinUrl(){return baseUrl()+"/api/join/"+token;}
        public String mediaUrl(long sourceId){
            return baseUrl()+"/media/"+token+"?source="+sourceId;
        }
        public String dashUrl(long sourceId){
            return baseUrl()+"/dash/"+token+"/master.mpd?source="+sourceId;
        }
        public String hlsUrl(long sourceId){
            return baseUrl()+"/hls/"+token+"/master.m3u8?source="+sourceId;
        }
    }

    /** Neither hostname resolution nor off-LAN requests are permitted. */
    public static boolean privateIpv4(String host){
        if(host==null||!host.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}"))return false;
        String[] pieces=host.split("\\.");
        int[] b=new int[4];
        for(int i=0;i<4;i++){
            b[i]=Integer.parseInt(pieces[i]);
            if(b[i]>255||pieces[i].length()>1&&pieces[i].startsWith("0"))return false;
        }
        return b[0]==10 || b[0]==172&&b[1]>=16&&b[1]<=31 ||
            b[0]==192&&b[1]==168 || b[0]==169&&b[1]==254;
    }

    public static Endpoint fromDiscovery(String host,int port,String token){
        return create(host,port,token,"");
    }
    public static Endpoint parse(String invitation){
        if(invitation==null||invitation.length()>400)throw new IllegalArgumentException("Enlace demasiado largo");
        try{
            URI link=new URI(invitation.trim());
            if(!"http".equalsIgnoreCase(link.getScheme())||link.getUserInfo()!=null||
                link.getRawQuery()!=null)throw new IllegalArgumentException("Solo direcciones LAN http://");
            if(link.getRawPath()==null)throw new IllegalArgumentException("Dirección de sala inválida");
            String[] path=link.getRawPath().split("/",-1);
            if(path.length!=3||!"".equals(path[0])||!"room".equals(path[1]))
                throw new IllegalArgumentException("El enlace debe contener /room/TOKEN");
            String pin="";boolean pinSeen=false;
            String fragment=link.getRawFragment();
            if(fragment!=null){
                for(String part:fragment.split("&")){
                    if(part.startsWith("pin=")){
                        if(pinSeen)throw new IllegalArgumentException("Código PIN ambiguo");
                        pinSeen=true;pin=part.substring(4);
                    }
                }
            }
            return create(link.getHost(),link.getPort(),path[2],pin);
        }catch(java.net.URISyntaxException invalid){
            throw new IllegalArgumentException("Dirección de sala inválida");
        }
    }
    public static Endpoint create(String host,int port,String token,String pin){
        if(!privateIpv4(host)||port!=8765)
            throw new IllegalArgumentException("La sala debe usar una IP privada y el puerto 8765");
        if(token==null||!TOKEN.matcher(token).matches())
            throw new IllegalArgumentException("Identificador de sala inválido");
        if(pin==null||!pin.isEmpty()&&!PIN.matcher(pin).matches())
            throw new IllegalArgumentException("Código PIN incorrecto");
        return new Endpoint(host,port,token,pin);
    }
    public static boolean validPin(String pin){return pin!=null&&PIN.matcher(pin).matches();}
}