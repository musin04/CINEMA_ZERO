package es.cinemazero.core;

import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.xml.XMLConstants;
import javax.xml.parsers.*;
import javax.xml.transform.*;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.*;
import org.xml.sax.InputSource;

/**
 * Narrow, DRM-free MPEG-DASH LAN relay. Signed bases preserve DASH template
 * variables ($Number$, $RepresentationID$, $Time$) WITHOUT allowing arbitrary
 * URL fetches. Dynamic and unusual MPDs fail closed with a clear 415.
 */
public final class DashRelay {
    private static final int MAX_MPD=2*1024*1024;
    private final String token,signingKey;
    public DashRelay(String token,String secret,long sourceEpoch){
        this.token=Objects.requireNonNull(token);
        if(secret==null||secret.length()<32)throw new IllegalArgumentException("Clave DASH inválida");
        this.signingKey=secret+":"+sourceEpoch;
    }
    private String signature(String raw)throws IOException{
        try{
            Mac mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingKey.getBytes(StandardCharsets.US_ASCII),"HmacSHA256"));
            byte[] hash=mac.doFinal(raw.getBytes(StandardCharsets.US_ASCII));
            StringBuilder out=new StringBuilder();
            for(int i=0;i<16;i++)out.append(String.format(Locale.ROOT,"%02x",hash[i]&255));
            return out.toString();
        }catch(GeneralSecurityException error){throw new IOException("Firma DASH no disponible",error);}
    }
    private static URI directory(URI uri)throws IOException{
        URI valid=HlsRelay.validateUri(uri.toString());
        String s=valid.toString();
        if(!s.endsWith("/")||valid.getRawQuery()!=null||valid.getRawFragment()!=null)
            throw new IOException("El BaseURL de DASH debe ser un directorio HTTPS");
        return valid;
    }
    private String localBase(URI uri)throws IOException{
        URI safe=directory(uri);
        String value=Base64.getUrlEncoder().withoutPadding()
            .encodeToString(safe.toString().getBytes(StandardCharsets.UTF_8));
        if(value.length()>4500)throw new IOException("BaseURL excesiva");
        return "/dash/"+token+"/item/"+value+"."+signature(value)+"/";
    }
    private static void validateRelative(String value)throws IOException{
        if(value==null||value.isEmpty()||value.length()>1200||
            value.startsWith("/")||value.startsWith("//")||
            value.indexOf('\\')>=0||value.indexOf('#')>=0||
            value.toLowerCase(Locale.ROOT).contains("%2e")||
            value.toLowerCase(Locale.ROOT).contains("%2f")||
            value.toLowerCase(Locale.ROOT).contains("%5c"))
            throw new IOException("DASH referencia externa o excesiva");
        URI u;
        try{u=URI.create(value.replace("$RepresentationID$","r").replace("$Number$","1")
            .replace("$Time$","1").replace("$Bandwidth$","1"));}
        catch(RuntimeException error){throw new IOException("DASH referencia inválida");}
        if(u.isAbsolute()||u.getRawAuthority()!=null||u.getRawUserInfo()!=null)
            throw new IOException("DASH referencia absoluta no autorizada");
        for(String segment:u.getPath().split("/"))
            if("..".equals(segment)||".".equals(segment))
                throw new IOException("DASH referencia de ruta fuera del origen");
    }
    private static String localName(Node node){
        return node.getLocalName()==null?node.getNodeName():node.getLocalName();
    }
    private void walk(Element element,URI inherited,boolean root)throws IOException{
        String kind=localName(element);
        if(kind.equals("ContentProtection")||kind.equals("UTCTiming")||
            kind.equals("Location")||kind.equals("PatchLocation")||
            kind.equals("EventStream")||kind.equals("ExternalSegmentList"))
            throw new IOException("MPD con protección o servicios externos no admitidos");
        if(kind.equals("SegmentTemplate")){
            for(String attr:new String[]{"media","initialization","index","bitstreamSwitching"}){
                if(element.hasAttribute(attr))validateRelative(element.getAttribute(attr));
            }
        }
        if(kind.equals("SegmentURL")||kind.equals("Initialization")||kind.equals("RepresentationIndex")){
            for(String attr:new String[]{"media","index","sourceURL"}){
                if(element.hasAttribute(attr))validateRelative(element.getAttribute(attr));
            }
        }
        ArrayList<Element> directBase=new ArrayList<>(),other=new ArrayList<>();
        NodeList children=element.getChildNodes();
        for(int i=0;i<children.getLength();i++){
            Node node=children.item(i);
            if(!(node instanceof Element))continue;
            Element child=(Element)node;
            if(localName(child).equals("BaseURL"))directBase.add(child);
            else other.add(child);
        }
        if(directBase.size()>1)throw new IOException("DASH múltiples BaseURL no admitidos");
        URI here=inherited;
        if(!directBase.isEmpty()){
            String value=directBase.get(0).getTextContent().trim();
            if(value.isEmpty()||value.contains("$"))throw new IOException("BaseURL DASH inválida");
            validateRelative(value);
            here=directory(HlsRelay.validateUri(inherited.resolve(value).toString()));
            directBase.get(0).setTextContent(localBase(here));
        }else if(root){
            Element local=element.getOwnerDocument().createElementNS(element.getNamespaceURI(),"BaseURL");
            local.setTextContent(localBase(inherited));
            element.insertBefore(local,element.getFirstChild());
        }
        for(Element child:other)walk(child,here,false);
    }
    public String rewrite(String xml,URI source)throws IOException{
        if(xml==null||xml.length()>MAX_MPD||xml.indexOf("<!DOCTYPE")>=0||
            xml.indexOf("<!ENTITY")>=0)throw new IOException("XML DASH excesivo o inseguro");
        try{
            DocumentBuilderFactory factory=DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities",false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
            Document document=factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
            Element root=document.getDocumentElement();
            if(root==null||!localName(root).equals("MPD"))
                throw new IOException("El documento no es MPEG-DASH MPD");
            if(!"static".equalsIgnoreCase(root.getAttribute("type")))
                throw new IOException("Solo MPD estáticos VOD sin DRM");
            walk(root,source.resolve("."),true);
            TransformerFactory transformers=TransformerFactory.newInstance();
            transformers.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true);
            // Android's XMLConstants does not expose ACCESS_EXTERNAL_*.
            // Transformation consumes only our already-hardened in-memory DOM;
            // no stylesheets, DTDs or external sources are resolved.
            Transformer transformer=transformers.newTransformer();
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION,"no");
            transformer.setOutputProperty(OutputKeys.ENCODING,"UTF-8");
            StringWriter writer=new StringWriter();
            transformer.transform(new DOMSource(document),new StreamResult(writer));
            if(writer.getBuffer().length()>MAX_MPD)throw new IOException("MPD reescrito excesivo");
            return writer.toString();
        }catch(IOException error){throw error;}
        catch(Exception error){throw new IOException("MPD DASH inválido o no soportado",error);}
    }
    /** Checks HMAC plus subtree restrictions after DASH client expands templates. */
    public URI parseItem(String relative)throws IOException{
        int slash=relative.indexOf('/');
        if(slash<=0)throw new IOException("DASH segment path inválido");
        String signed=relative.substring(0,slash);
        String suffix=relative.substring(slash+1);
        int dot=signed.lastIndexOf('.');
        if(dot<=0)throw new IOException("DASH firma ausente");
        String base64=signed.substring(0,dot),sig=signed.substring(dot+1);
        if(!MessageDigest.isEqual(signature(base64).getBytes(StandardCharsets.US_ASCII),
            sig.getBytes(StandardCharsets.US_ASCII)))throw new IOException("Firma DASH incorrecta");
        URI base;
        try{
            String decoded=new String(Base64.getUrlDecoder().decode(base64),StandardCharsets.UTF_8);
            base=directory(URI.create(decoded));
        }catch(RuntimeException invalid){throw new IOException("BaseURL inválida");}
        validateRelative(suffix);
        URI target=HlsRelay.validateUri(base.resolve(suffix).toString());
        if(!Objects.equals(target.getHost(),base.getHost())||
            !target.getRawPath().startsWith(base.getRawPath())||
            target.getPort()!=base.getPort())
            throw new IOException("Segmento DASH fuera de la base firmada");
        return target;
    }
}
