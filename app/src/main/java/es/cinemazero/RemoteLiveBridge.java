package es.cinemazero;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import org.webrtc.PeerConnection;
import es.cinemazero.core.RemoteIceDeliveryPolicy;
import es.cinemazero.core.ConnectionRecovery;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/**
 * Outbound HTTPS signaling and optional hibernating WebSocket notifications.
 * Media and MediaProjection remain under the live host's lifecycle.
 */
public final class RemoteLiveBridge implements AutoCloseable {
    private final Context context;
    private final LiveRtcHost live;
    private final String origin, enrollmentKey;
    private final ScheduledExecutorService executor=Executors.newSingleThreadScheduledExecutor(r->{
        Thread thread=new Thread(r,"CinemaRemoteSignal");thread.setDaemon(true);return thread;
    });
    // tick() and Android's explicit stop can run on different threads.
    // Snapshots and removal must never throw ConcurrentModificationException.
    private final Set<String> remoteIds=ConcurrentHashMap.newKeySet();
    private final Map<String,String> answers=new ConcurrentHashMap<>();
    private final Map<String,JSONArray> pendingIce=new ConcurrentHashMap<>();
    private volatile boolean closed;
    private boolean pinAccessLimited;
    private volatile String roomId="",ownerToken="";
    private long lastSequence=0;
    private long chatSequence=0;
    private static final long LEGACY_LIFETIME_MS=3*60*60*1000L;
    private final RemoteWakeChannel wake=new RemoteWakeChannel();
    private boolean realtime,renewable;
    private String creationRequest=UUID.randomUUID().toString();
    private long nextIceRefresh;
    private String chatDraft="",chatRequest="";
    private long roomDeadline,retryAt;
    private int pollFailures,creationFailures;
    private boolean recovering;
    private volatile String chatSnapshot="[]",chatStatus="";
    private final java.util.concurrent.atomic.AtomicBoolean chatBusy=new java.util.concurrent.atomic.AtomicBoolean();
    private List<PeerConnection.IceServer> iceServers=Collections.emptyList();

    public RemoteLiveBridge(Context context,LiveRtcHost live,String origin,String enrollmentKey)
            throws IOException {
        this.context=context.getApplicationContext();
        this.live=Objects.requireNonNull(live);
        if(enrollmentKey==null||enrollmentKey.length()<32||enrollmentKey.length()>256||
            !enrollmentKey.matches("[a-zA-Z0-9_-]+"))
            throw new IOException("La clave remota debe tener 32-256 caracteres alfanuméricos");
        try{
            URI parsed=new URI(origin);
            String host=parsed.getHost();
            if(!"https".equals(parsed.getScheme())||host==null||
               parsed.getRawUserInfo()!=null||parsed.getRawQuery()!=null||
               parsed.getRawFragment()!=null||parsed.getRawPath()!=null&&!parsed.getRawPath().isEmpty()&&
                   !"/".equals(parsed.getRawPath())||
               parsed.getPort()!=-1&&parsed.getPort()!=443||
               host.equalsIgnoreCase("localhost")||host.endsWith(".local")||
               host.matches("(?:(?:10|127|192|172)\\.)[0-9.]+"))
                throw new IOException("Se necesita un servidor público con HTTPS y puerto 443");
            this.origin=parsed.getScheme()+"://"+host+
                (parsed.getPort()==443?":443":"");
        }catch(URISyntaxException|NullPointerException error){
            throw new IOException("Dirección remota HTTPS inválida",error);
        }
        this.enrollmentKey=enrollmentKey;
    }

    private SharedPreferences session(){
        return SessionVault.preferences(context);
    }
    private synchronized void state(String message){
        if(!closed)session().edit().putString("remoteState",message).apply();
    }
    private static final class HttpFailure extends IOException {
        final int status;
        HttpFailure(int status){super("Señalización remota HTTP "+status);this.status=status;}
    }
    private JSONObject request(String method,String path,String token,JSONObject body)
            throws IOException {
        HttpURLConnection conn=(HttpURLConnection)es.cinemazero.core.TransportPolicy.requireHttps(origin+path).openConnection();
        if(!(conn instanceof javax.net.ssl.HttpsURLConnection))
            throw new IOException("HTTPS obligatorio");
        conn.setConnectTimeout(4000);conn.setReadTimeout(5500);
        conn.setUseCaches(false);conn.setInstanceFollowRedirects(false);
        conn.setRequestMethod(method);
        if("POST".equals(method)&&"/api/rooms".equals(path))conn.setRequestProperty("Idempotency-Key",creationRequest);
        conn.setRequestProperty("Accept","application/json");
        if(token!=null&&!token.isEmpty())
            conn.setRequestProperty("Authorization","Bearer "+token);
        try{
            if(body!=null){
                byte[] payload=body.toString().getBytes(StandardCharsets.UTF_8);
                if(payload.length>80_000)throw new IOException("Señalización excesiva");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type","application/json");
                conn.setFixedLengthStreamingMode(payload.length);
                try(OutputStream out=conn.getOutputStream()){out.write(payload);}
            }
            int status=conn.getResponseCode();
            if(status<200||status>=300)throw new HttpFailure(status);
            try(InputStream stream=conn.getInputStream();
                ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
                byte[] buf=new byte[4096];int n;
                while((n=stream.read(buf))!=-1){
                    if(bytes.size()+n>256_000)throw new IOException("Respuesta remota excesiva");
                    bytes.write(buf,0,n);
                }
                return new JSONObject(bytes.toString("UTF-8"));
            }catch(org.json.JSONException malformed){
                throw new IOException("JSON de señalización inválido",malformed);
            }
        }finally{conn.disconnect();}
    }
    private static List<PeerConnection.IceServer> parseIce(JSONArray list)
            throws IOException {
        if(list==null||list.length()>6)throw new IOException("Lista ICE inválida");
        List<PeerConnection.IceServer> result=new ArrayList<>();
        for(int i=0;i<list.length();i++){
            JSONObject entry=list.optJSONObject(i);
            if(entry==null)throw new IOException("ICE no válido");
            JSONArray urls=entry.optJSONArray("urls");
            if(urls==null||urls.length()==0||urls.length()>6)throw new IOException("ICE urls inválidas");
            List<String> safe=new ArrayList<>();
            for(int j=0;j<urls.length();j++){
                String url=urls.optString(j,"");
                if(url.length()>200||!url.matches("(?i)^(stun|turn|turns):[a-z0-9.-]+(?::[0-9]{2,5})?(?:\\?transport=(udp|tcp))?$"))
                    throw new IOException("ICE URL rechazada");
                safe.add(url);
            }
            PeerConnection.IceServer.Builder builder=PeerConnection.IceServer.builder(safe);
            String username=entry.optString("username","");
            String password=entry.optString("credential","");
            if(username.length()>150||password.length()>256)throw new IOException("Credenciales ICE excesivas");
            if(!username.isEmpty())builder.setUsername(username);
            if(!password.isEmpty())builder.setPassword(password);
            result.add(builder.createIceServer());
        }
        return result;
    }
    public void start(){
        state("Conectando con servidor HTTPS…");
        executor.execute(()->{
            if(!restoreRoom())createRoom();
            if(!closed)executor.scheduleWithFixedDelay(this::tick,0,800,TimeUnit.MILLISECONDS);
        });
    }
    private boolean restoreRoom(){
        String encoded=session().getString("remoteResume","");
        if(encoded.isEmpty())return false;
        try{
            JSONObject saved=new JSONObject(encoded);
            if(!origin.equals(saved.optString("origin")))return false;
            if(saved.has("creationRequest")){
                creationRequest=UUID.fromString(saved.getString("creationRequest")).toString();return false;
            }
            String id=saved.getString("room"),owner=saved.getString("ownerToken");
            if(!id.matches("[0-9a-f]{40}")||!owner.matches("[0-9a-f]{64}"))return false;
            JSONObject res=request("POST","/api/rooms/"+id+"/host/resync",owner,new JSONObject());
            synchronized(this){
                if(closed)return true;
                roomId=id;ownerToken=owner;lastSequence=res.getLong("seq");roomDeadline=Long.MAX_VALUE;
                realtime=saved.optBoolean("realtime");renewable=true;recovering=false;retryAt=0;nextIceRefresh=0;
                session().edit().putString("remoteWatchUrl",saved.getString("watchUrl")).putString("remotePin",saved.getString("pin")).apply();
                state("Sala remota recuperada · renegociando con los espectadores");
            }
            return true;
        }catch(HttpFailure failure){
            if(failure.status==403||ConnectionRecovery.remoteRoomMissing(failure.status)){
                session().edit().remove("remoteResume").apply();return false;
            }
        }catch(org.json.JSONException|IllegalArgumentException invalid){session().edit().remove("remoteResume").apply();return false;}
        catch(IOException unavailable){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.REQUEST_FAILURE);}
        roomDeadline=Long.MAX_VALUE;recovering=true;
        retryAt=android.os.SystemClock.elapsedRealtime()+ConnectionRecovery.remoteDelayMs(0,++creationFailures);
        state("Esperando al servidor para recuperar la invitación");return true;
    }
    private void refreshIce() throws IOException{
        JSONObject grant=request("GET","/api/rooms/"+roomId+"/host/turn",ownerToken,null);
        iceServers=parseIce(grant.optJSONArray("iceServers"));
        for(String peer:remoteIds)live.refreshIceServers(peer,iceServers);
        nextIceRefresh=grant.optBoolean("turnConfigured",true)?
            android.os.SystemClock.elapsedRealtime()+Math.max(30,Math.min(14400,grant.optInt("ttl",14400))-40)*1000L:Long.MAX_VALUE;
    }
    // Called on the signaling worker. Return the invitation only after the recovery record reaches disk.
    private void saveRecovery(JSONObject checkpoint)throws IOException{
        if(!session().edit().putString("remoteResume",checkpoint.toString()).commit())
            throw new IOException("No se pudo guardar la recuperación de la sala");
    }
    private void createRoom(){
        if(closed)return;
        long startedAt=android.os.SystemClock.elapsedRealtime();
            try{
                synchronized(this){
                    if(closed)return;
                    saveRecovery(new JSONObject().put("origin",origin).put("creationRequest",creationRequest));
                }
                JSONObject response=request("POST","/api/rooms",enrollmentKey,new JSONObject());
                String room=response.optString("room","");
                String owner=response.optString("ownerToken","");
                String pin=response.optString("pin","");
                String url=response.optString("watchUrl","");
                if(!room.matches("[0-9a-f]{40}")||!owner.matches("[0-9a-f]{64}")||
                   !pin.matches("\\d{6}")||!url.equals(origin+"/watch/"+room+"#pin="+pin))
                    throw new IOException("Respuesta de sala remota inválida");
                synchronized(this){if(!closed){roomId=room;ownerToken=owner;}}
                if(closed){try{request("DELETE","/api/rooms/"+room+"/host",owner,null);}catch(IOException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.REQUEST_FAILURE);}return;}
                synchronized(this){
                if(closed)return;
                realtime=response.optBoolean("realtime");renewable="activity".equals(response.optString("lifetime"));
                roomDeadline=renewable?Long.MAX_VALUE:startedAt+LEGACY_LIFETIME_MS;
                nextIceRefresh=0;
                creationRequest=UUID.randomUUID().toString();
                if(renewable){
                    JSONObject saved=new JSONObject().put("origin",origin).put("room",room).put("ownerToken",owner)
                        .put("watchUrl",url).put("pin",pin).put("realtime",realtime);
                    saveRecovery(saved);
                }else session().edit().remove("remoteResume").apply();
                pollFailures=0;creationFailures=0;retryAt=0;
                boolean replaced=recovering;recovering=false;
                String transport=response.optBoolean("turnConfigured",false)?
                    "TURN habilitado":"solo STUN (NAT restringido puede fallar)";
                session().edit().putString("remoteWatchUrl",url)
                    .putString("remotePin",pin)
                    .putString("remoteState",(replaced?
                        "Sala remota recuperada · comparte la nueva invitación · ":"Sala remota lista · ")+transport)
                    .apply();
                }
            }catch(Exception error){
                String id=roomId,token=ownerToken;
                if(!closed&&!id.isEmpty()&&!token.isEmpty())try{request("DELETE","/api/rooms/"+id+"/host",token,null);}catch(IOException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.REQUEST_FAILURE);}
                synchronized(this){
                    if(!closed){
                        roomId="";ownerToken="";
                        int status=error instanceof HttpFailure?((HttpFailure)error).status:0;
                        if(ConnectionRecovery.retryRemoteCreation(status,++creationFailures)){
                            recovering=true;if(roomDeadline==0)roomDeadline=Long.MAX_VALUE;
                            retryAt=android.os.SystemClock.elapsedRealtime()+ConnectionRecovery.remoteDelayMs(status,creationFailures);
                            state("Recuperando acceso remoto; esperando al servidor…");
                        }else{
                            session().edit().remove("remoteResume").apply();
                            recovering=false;
                            state("Acceso remoto no disponible. Actívalo de nuevo: "+String.valueOf(error.getMessage()));
                        }
                    }
                }
            }
    }
    // Called only on the signaling worker, never on the main thread.
    private void retireRoom(boolean replace,String message){
        synchronized(this){
            if(closed)return;
            roomId="";ownerToken="";lastSequence=0;pinAccessLimited=false;
            wake.close();realtime=false;renewable=false;
            chatSequence=0;chatSnapshot="[]";chatStatus="";pollFailures=0;creationFailures=0;
            recovering=replace;
            retryAt=android.os.SystemClock.elapsedRealtime()+1000;
            session().edit().remove("remoteWatchUrl").remove("remotePin").remove("remoteResume")
                .putString("remoteState",message).apply();
        }
        for(String id:new ArrayList<>(remoteIds)){
            try{endViewer(id);}
            catch(RuntimeException|LinkageError failure){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.CLEANUP_FAILURE);}
        }
        pendingIce.clear();answers.clear();
    }
    private void tick(){
        if(closed||android.os.SystemClock.elapsedRealtime()<retryAt)return;
        if(roomId.isEmpty()){
            if(recovering){
                if(android.os.SystemClock.elapsedRealtime()<roomDeadline){if(!restoreRoom())createRoom();}
                else{recovering=false;state("La sala remota terminó. Activa de nuevo el acceso remoto.");}
            }
            return;
        }
        try{
            long now=android.os.SystemClock.elapsedRealtime();
            if(now>=nextIceRefresh){
                try{refreshIce();}catch(IOException unavailable){
                    nextIceRefresh=now+30000;
                    if(iceServers.isEmpty())iceServers=Collections.singletonList(PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer());
                }
            }
            if(realtime&&wake.shouldConnect(now)){
                try{
                    String ticket=request("POST","/api/rooms/"+roomId+"/host/socket-ticket",ownerToken,null).optString("ticket");
                    synchronized(this){if(!closed)wake.connect(origin,roomId,ticket);}
                }catch(IOException failure){wake.retry();}
            }
            if(realtime&&!wake.needsSnapshot(now)){
                for(String id:new ArrayList<>(remoteIds))sendStatus(id);
                return;
            }
            long notice=wake.pending();
            JSONObject events=request("GET","/api/rooms/"+roomId+
                "/host/events?since="+lastSequence+"&chatSince="+chatSequence,ownerToken,null);
            if(closed)return;
            boolean recoveredPoll=pollFailures>0;
            pollFailures=0;retryAt=0;
            updateChat(events);
            long pinLimitedUntil=events.optLong("pinAccessLimitedUntil",0L);
            boolean limited=pinLimitedUntil>0;
            if(limited!=pinAccessLimited||recoveredPoll){
                pinAccessLimited=limited;
                state(limited?"Demasiados PIN incorrectos · nuevas invitaciones temporalmente bloqueadas; espectadores actuales siguen conectados":
                    "Sala remota lista · acceso por PIN restablecido");
            }
            if(events.optBoolean("reset",false)){
                if(events.optBoolean("resync",false)){
                    JSONObject sync=request("POST","/api/rooms/"+roomId+"/host/resync",ownerToken,new JSONObject());
                    lastSequence=sync.getLong("seq");
                    for(String id:new ArrayList<>(remoteIds))endViewer(id);
                    return;
                }
                // A disconnected host cannot safely recover missing offers
                // without renegotiation; make room explicitly unavailable.
                String oldRoom=roomId,oldOwner=ownerToken;
                // Do not create a replacement while the old room may still be active.
                try{request("DELETE","/api/rooms/"+oldRoom+"/host",oldOwner,null);}
                catch(HttpFailure missing){if(!ConnectionRecovery.remoteRoomMissing(missing.status))throw missing;}
                boolean replace=android.os.SystemClock.elapsedRealtime()<roomDeadline;
                retireRoom(replace,replace?"Recuperando sala remota; se generará una nueva invitación.":
                    "La sala remota terminó. Activa de nuevo el acceso remoto.");
                return;
            }
            JSONArray newEvents=events.optJSONArray("events");
            if(newEvents!=null){
                for(int i=0;i<newEvents.length();i++){
                    if(closed)return;
                    JSONObject event=newEvents.optJSONObject(i);
                    if(event==null)continue;
                    long seq=event.optLong("seq",0);
                    if(seq<=lastSequence)continue;
                    handle(event);
                    lastSequence=seq;
                }
            }
            JSONArray peers=events.optJSONArray("peers");
            Set<String> existing=new HashSet<>();
            if(peers!=null)for(int i=0;i<peers.length();i++)existing.add(peers.optString(i));
            for(String peer:new ArrayList<>(remoteIds)){
                if(!existing.contains(peer))endViewer(peer);
                else sendStatus(peer);
            }
            if(lastSequence>=events.optLong("seq",lastSequence))wake.applied(notice,newEvents!=null&&newEvents.length()>0);
        }catch(Exception problem){
            if(closed)return;
            int status=problem instanceof HttpFailure?((HttpFailure)problem).status:0;
            if(ConnectionRecovery.remoteRoomMissing(status)){
                boolean replace=android.os.SystemClock.elapsedRealtime()<roomDeadline;
                retireRoom(replace,replace?"Sala remota perdida; recuperando con una nueva invitación…":
                    "La sala remota terminó. Activa de nuevo el acceso remoto.");
            }else if(status==401||status==403){
                retireRoom(false,"Acceso remoto rechazado. Comprueba la configuración y vuelve a activarlo.");
            }else{
                pollFailures=Math.min(32,pollFailures+1);
                retryAt=android.os.SystemClock.elapsedRealtime()+ConnectionRecovery.remoteDelayMs(status,pollFailures);
                state("Reconectando señalización HTTPS: "+String.valueOf(problem.getMessage()));
            }
        }
    }
    private void handle(JSONObject event){
        if(closed)return;
        String action=event.optString("type",""),id=event.optString("id","");
        if(!id.matches("r[0-9a-f]{24}"))return;
        try{
            if("offer".equals(action)){
                String sdp=event.optString("sdp","");
                live.offerWithIce(id,sdp,iceServers);
                // A stop while native offer negotiation was underway must
                // not resurrect this peer in the now-closed signaling bridge.
                if(closed){live.leave(id);return;}
                remoteIds.add(id);
            }else if("ice".equals(action)&&remoteIds.contains(id)){
                live.candidate(id,event.optString("mid",""),event.optInt("line",-1),
                    event.optString("candidate",""));
            }else if("leave".equals(action))endViewer(id);
        }catch(RuntimeException failure){
            state("Error negociando espectador remoto: "+String.valueOf(failure.getMessage()));
            if("offer".equals(action)){
                try{
                    JSONObject payload=new JSONObject();
                    payload.put("id",id);
                    payload.put("error","El anfitrión no admite más espectadores o la sesión LIVE terminó");
                    request("POST","/api/rooms/"+roomId+"/host/peer",ownerToken,payload);
                }catch(Exception ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.REQUEST_FAILURE);}
            }
        }
    }
    private void reportPeerFailure(String peer,String reason)throws Exception{
        if(closed)return;
        JSONObject payload=new JSONObject().put("id",peer).put("error",reason);
        try{
            JSONObject response=request("POST","/api/rooms/"+roomId+"/host/peer",ownerToken,payload);
            if(!Boolean.TRUE.equals(response.opt("ok")))throw new IOException("Confirmación remota ausente");
        }catch(HttpFailure failure){
            if(failure.status!=404&&failure.status!=410)throw failure;
        }
        endViewer(peer);
    }
    private void sendStatus(String peer){
        if(closed)return;
        JSONArray backlog=pendingIce.get(peer);
        if(backlog==null)backlog=new JSONArray();
        String answer="";
        try{
            // poll() consumes up to 32 native candidates. Never drain it when
            // there is not enough space for the entire batch in the retry queue.
            if(RemoteIceDeliveryPolicy.canDrainNative(backlog.length())){
                JSONObject data=new JSONObject(live.poll(peer));
                if(!data.optBoolean("active",false)||data.optBoolean("missing",false)){
                    reportPeerFailure(peer,"El receptor necesita renegociar la sesión LIVE");return;
                }
                answer=data.optString("answer","");
                JSONArray candidates=data.optJSONArray("candidates");
                if(candidates!=null){
                    if(!RemoteIceDeliveryPolicy.canAppend(backlog.length(),candidates.length())){
                        reportPeerFailure(peer,"Límite ICE de la sesión alcanzado; vuelve a conectar");return;
                    }
                    for(int i=0;i<candidates.length();i++){
                        JSONObject entry=candidates.optJSONObject(i);
                        if(entry==null){
                            reportPeerFailure(peer,"Candidato ICE nativo inválido; vuelve a conectar");return;
                        }
                        backlog.put(entry);
                    }
                }
            }
            if(closed)return;
            pendingIce.put(peer,backlog);
            if((answer.isEmpty()||answer.equals(answers.get(peer)))&&backlog.length()==0)return;
            final int batchSize=RemoteIceDeliveryPolicy.httpBatch(backlog.length());
            JSONArray batch=new JSONArray();
            for(int i=0;i<batchSize;i++)batch.put(backlog.get(i));
            JSONObject payload=new JSONObject();
            payload.put("id",peer);
            if(!answer.isEmpty()&&!answer.equals(answers.get(peer))){
                byte[] decoded=java.util.Base64.getDecoder().decode(answer);
                payload.put("answer",new String(decoded,StandardCharsets.UTF_8));
            }
            payload.put("candidates",batch);
            JSONObject response=request("POST","/api/rooms/"+roomId+"/host/peer",ownerToken,payload);
            // A successful HTTP status without an explicit JSON ACK is not delivery.
            if(!Boolean.TRUE.equals(response.opt("ok")))throw new IOException("Confirmación remota ausente");
            if(closed)return;
            JSONArray remaining=new JSONArray();
            for(int i=batchSize;i<backlog.length();i++)remaining.put(backlog.get(i));
            if(remaining.length()==0)pendingIce.remove(peer);
            else pendingIce.put(peer,remaining);
            if(!answer.isEmpty())answers.put(peer,answer);
        }catch(HttpFailure failure){
            if(failure.status==404||failure.status==410){endViewer(peer);return;}
            if(RemoteIceDeliveryPolicy.permanentRejection(failure.status)){
                try{reportPeerFailure(peer,"La señalización fue rechazada; vuelve a conectar");return;}
                catch(Exception retry){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.REQUEST_FAILURE);}
            }
            state("Reintentando ICE/SDP remoto…");
        }catch(Exception issue){
            state("Reintentando ICE/SDP remoto…");
        }
    }
    private void updateChat(JSONObject response){
        JSONArray chat=response.optJSONArray("chat");
        if(chat==null)return;
        JSONObject last=chat.optJSONObject(chat.length()-1);
        long next=chat.length()==0?0:last==null?-1:last.optLong("seq",-1);
        // Older brokers always send a full snapshot.
        if(next<0||next!=chatSequence)chatSnapshot=chat.toString();
        chatSequence=next;
    }
    public String chatSnapshot(){return closed?"[]":chatSnapshot;}
    public String chatStatus(){return closed?"Sala remota cerrada":chatStatus;}
    public boolean chatBusy(){return !closed&&chatBusy.get();}
    public boolean sendChat(String message){
        if(closed||roomId.isEmpty()||message==null||message.trim().isEmpty()||message.codePointCount(0,message.length())>160||
            !chatBusy.compareAndSet(false,true))return false;
        final String targetRoom=roomId;
        chatStatus="Enviando…";
        try{
            executor.execute(()->{
                try{
                    if(closed||!targetRoom.equals(roomId))return;
                    if(!chatDraft.equals(message)){chatDraft=message;chatRequest=UUID.randomUUID().toString();}
                    JSONObject response=request("POST","/api/rooms/"+targetRoom+"/host/chat",ownerToken,new JSONObject().put("text",message.trim()).put("requestId",chatRequest));
                    if(closed)return;
                    updateChat(response);
                    chatDraft="";
                    chatStatus="Mensaje enviado";
                }catch(Exception e){if(!closed)chatStatus="Mensaje no enviado. Inténtalo de nuevo.";}
                finally{chatBusy.set(false);}
            });
            return true;
        }catch(RejectedExecutionException e){chatBusy.set(false);chatStatus="Sala remota no disponible";return false;}
    }
    private void endViewer(String id){
        if(remoteIds.remove(id)){
            try{live.leave(id);}finally{pendingIce.remove(id);answers.remove(id);}
        }
    }
    @Override public synchronized void close(){
        if(closed)return;
        closed=true;
        wake.close();
        executor.shutdownNow();
        final List<String> peers=new ArrayList<>(remoteIds);
        remoteIds.clear();pendingIce.clear();answers.clear();
        // Closing native peers can block on WebRTC signaling/EGL threads.
        // The stop button must not freeze the Android UI or lose its state.
        if(!peers.isEmpty()){
            Thread cleanup=new Thread(()->{
                for(String id:peers){
                    try{live.leave(id);}
                    catch(RuntimeException|LinkageError failed){
                        android.util.Log.w("CinemaRemote","Could not release remote peer",failed);
                    }
                }
            },"CinemaRemotePeerCleanup");
            cleanup.setDaemon(true);
            cleanup.start();
        }
        session().edit().remove("remoteWatchUrl").remove("remotePin").remove("remoteResume")
            .putString("remoteState","Acceso remoto detenido").apply();
        String id=roomId,owner=ownerToken;
        if(!id.isEmpty()&&!owner.isEmpty()){
            Thread cleanup=new Thread(()->{
                try{request("DELETE","/api/rooms/"+id+"/host",owner,null);}
                catch(IOException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.REQUEST_FAILURE);}
            },"CinemaRemoteDelete");
            cleanup.setDaemon(true);
            cleanup.start();
        }
    }
}
