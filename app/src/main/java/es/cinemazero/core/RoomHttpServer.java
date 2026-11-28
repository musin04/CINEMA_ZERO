package es.cinemazero.core;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Tiny token-protected HTTP server. Intended only for a trusted local Wi-Fi network. */
public final class RoomHttpServer implements AutoCloseable {
    private final SharedRoom room;
    private final int requestedPort;
    private final String htmlTemplate;
    // Grow under load before rejecting. A large FIFO queue would stall fresh
    // control requests behind long-lived streams while idle worker capacity exists.
    private final ExecutorService pool = new ThreadPoolExecutor(12, 24, 30, TimeUnit.SECONDS,
        new SynchronousQueue<>(), new ThreadPoolExecutor.AbortPolicy());
    // Includes queued requests and blocked readers/writers, not only WebSockets.
    private final Set<Socket> acceptedSockets=ConcurrentHashMap.newKeySet();
    // Bulkheads: slow media and native signaling must not consume every HTTP worker.
    private final Semaphore mediaSlots=new Semaphore(8);
    private final Semaphore liveSlots=new Semaphore(3);
    private volatile boolean running;
    private volatile boolean closed;
    private volatile ServerSocket listening;
    private Thread listener;
    private static final long RECOVERY_WINDOW_NANOS=60_000_000_000L;
    private static final int MAX_LISTENER_RECOVERIES=3;
    private volatile int listenerRecoveries;
    private final byte[] hlsPlayer;
    private volatile byte[] dashPlayer=new byte[0];
    public void setDashPlayer(byte[] library){
        if(library==null||library.length>4_000_000)throw new IllegalArgumentException("DASH.js demasiado grande");
        dashPlayer=library.clone();
    }
    private final String relaySigningSecret=generateRelaySecret();
    private static String generateRelaySecret(){
        byte[] bytes=new byte[32];new java.security.SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    private final RoomSocketBridge sockets;
    private final CastTickets castTickets=new CastTickets();
    private volatile LiveSession liveSession;
    // Native calls may stall; the server lifecycle monitor must remain independent.
    private final Object liveLock=new Object();
    private final LiveStatusBackoff liveStatusBackoff=new LiveStatusBackoff(System::nanoTime);
    public void setLiveSession(LiveSession session){
        // Stopping capture can run on Android's main thread. Never wait for a
        // native SDP/status call just to invalidate the published host.
        if(session==null){
            synchronized(this){
                liveSession=null;
                room.access.clearLivePeers();
            }
            return;
        }
        synchronized(liveLock){
            synchronized(this){
                if(closed)return;
                if(this.liveSession!=session){
                    room.access.clearLivePeers();
                    liveStatusBackoff.reset();
                }
                this.liveSession=session;
            }
        }
    }
    /** Status-only circuit breaker: does not retry mutating SDP/ICE operations. */
    public static final class LiveStatusBackoff {
        private final java.util.function.LongSupplier clock;
        private int failures;
        private long failedAt,delay;
        public LiveStatusBackoff(java.util.function.LongSupplier clock){this.clock=Objects.requireNonNull(clock);}
        public synchronized void reset(){failures=0;failedAt=0;delay=0;}
        public synchronized String read(LiveSession bridge){
            if(failures>0&&clock.getAsLong()-failedAt<delay)
                throw new IllegalStateException("LIVE en recuperación");
            try{
                String status=Objects.requireNonNull(bridge.statusJson());
                reset();return status;
            }catch(RuntimeException failure){
                failures=Math.min(6,failures+1);
                failedAt=clock.getAsLong();
                delay=500_000_000L<<(failures-1); // 0.5 to 16 seconds
                throw failure;
            }
        }
    }
    private boolean isHls(){return "hls".equals(room.currentSource().format);}
    private boolean isDash(){return "dash".equals(room.currentSource().format);}
    private boolean isYoutube(){return "youtube".equals(room.currentSource().format);}

    public RoomHttpServer(SharedRoom room, int port, String htmlTemplate) {
        this.room = Objects.requireNonNull(room);
        this.requestedPort = port;
        this.htmlTemplate = Objects.requireNonNull(htmlTemplate);
        this.hlsPlayer = new byte[0];
        this.sockets = new RoomSocketBridge(room);
    }
    public RoomHttpServer(SharedRoom room, int port, String htmlTemplate, byte[] hlsPlayer) {
        this.room = Objects.requireNonNull(room);
        this.requestedPort = port;
        this.htmlTemplate = Objects.requireNonNull(htmlTemplate);
        this.hlsPlayer = Objects.requireNonNull(hlsPlayer);
        this.sockets = new RoomSocketBridge(room);
    }

    public synchronized void start() throws IOException {
        if (closed) throw new IOException("Room server already closed");
        if (running) return;
        listening = bindListener(requestedPort);
        final int boundPort=listening.getLocalPort();
        running = true;
        listener = new Thread(() -> {
            long recoveryWindow=System.nanoTime();
            int attempts=0;
            while (running) {
                try {
                    Socket socket = listening.accept();
                    acceptedSockets.add(socket);
                    // close() may have run between accept and registration.
                    if(!running){acceptedSockets.remove(socket);closeQuietly(socket);break;}
                    try {
                        pool.execute(() -> {
                            try {handle(socket);}
                            finally {acceptedSockets.remove(socket);closeQuietly(socket);}
                        });
                    } catch (RejectedExecutionException busy) {
                        room.diagnostics.record(RoomDiagnostics.Code.HTTP_SATURATED);
                        acceptedSockets.remove(socket);closeQuietly(socket);
                    }
                } catch (IOException e) {
                    if(!running)break;
                    room.diagnostics.record(RoomDiagnostics.Code.LISTENER_FAILED);
                    // A failed/closed listening socket cannot recover by
                    // spinning on accept() indefinitely at 100% CPU.
                    long now=System.nanoTime();
                    if(now-recoveryWindow>=RECOVERY_WINDOW_NANOS){recoveryWindow=now;attempts=0;}
                    boolean recovered=false;
                    while(running&&attempts<MAX_LISTENER_RECOVERIES){
                        int attempt=++attempts;
                        try{
                            Thread.sleep(250L<<(attempt-1));
                            if(rebindListener(boundPort)){listenerRecoveries++;room.diagnostics.record(RoomDiagnostics.Code.LISTENER_RECOVERED);recovered=true;break;}
                        }catch(InterruptedException stopped){Thread.currentThread().interrupt();break;}
                        catch(IOException unavailable){/* bounded retry, same port only */}
                    }
                    if(recovered)continue;
                    if(!running)break;
                    synchronized(this){
                        running=false;
                        try{listening.close();}catch(IOException ignored){room.diagnostics.record(RoomDiagnostics.Code.CLEANUP_FAILURE);}
                    }
                    room.diagnostics.record(RoomDiagnostics.Code.LISTENER_EXHAUSTED);
                    System.err.println("CinemaZero HTTP listener recovery exhausted");
                    break;
                }
            }
        }, "cinema-zero-http-accept");
        listener.setDaemon(true);
        listener.start();
    }
    private static ServerSocket bindListener(int port)throws IOException{
        ServerSocket bound=new ServerSocket();
        try{
            bound.setReuseAddress(true);
            bound.bind(new InetSocketAddress(InetAddress.getByName("0.0.0.0"),port),50);
            return bound;
        }catch(IOException|RuntimeException failure){try{bound.close();}catch(IOException ignored){}throw failure;}
    }
    private synchronized boolean rebindListener(int port)throws IOException{
        if(closed||!running||Thread.currentThread()!=listener)return false;
        if(listening!=null)listening.close();
        listening=bindListener(port);
        return true;
    }
    /** Local diagnostic only; no network telemetry. */
    public int listenerRecoveryCount(){return listenerRecoveries;}
    /** Bounded readiness signal, never infer an open socket from stored preferences. */
    public boolean isServing() {
        ServerSocket bound=listening;
        return running && bound!=null && bound.isBound() && !bound.isClosed();
    }
    public int port() { return listening == null ? requestedPort : listening.getLocalPort(); }
    public String path() { return "/room/" + room.token; }

    private void handle(Socket socket) {
        Semaphore admitted=null;
        try (Socket s = socket) {
            s.setSoTimeout(15000);
            RequestInput deadlineInput=new RequestInput(s);
            InputStream input = new BufferedInputStream(deadlineInput);
            ResponseOutput output = new ResponseOutput(s.getOutputStream());
            try{
            String request = readLine(input, 8192);
            if (request == null || request.isEmpty()) return;
            String[] parts = request.split(" ");
            if (parts.length != 3 || !("HTTP/1.0".equals(parts[2])||"HTTP/1.1".equals(parts[2]))) {
                respondText(output, 400, "Bad Request", "Solicitud incorrecta"); return;
            }
            String method = parts[0];
            String rawPath = parts[1];
            if (!rawPath.startsWith("/") || (!method.equals("GET") && !method.equals("HEAD") &&
                !method.equals("POST") && !method.equals("OPTIONS"))) {
                respondText(output, 405, "Method Not Allowed", "Método no permitido"); return;
            }
            Map<String, String> headers = new HashMap<>();
            int count = 0,totalHeaderChars=0;
            String h;
            while ((h = readLine(input, 8192)) != null && !h.isEmpty()) {
                totalHeaderChars+=h.length();
                if (++count > 48||totalHeaderChars>32768) { respondText(output, 431, "Request Header Fields Too Large", "Cabeceras excesivas"); return; }
                int colon = h.indexOf(':');
                if(colon<=0||!h.substring(0,colon).matches("[!#$%&\'*+.^_`|~0-9A-Za-z-]+")){
                    respondText(output,400,"Bad Request","Cabecera inválida");return;
                }
                String key=h.substring(0,colon).toLowerCase(Locale.ROOT);
                String value=h.substring(colon+1).trim();
                if(headers.putIfAbsent(key,value)!=null){
                    respondText(output,400,"Bad Request","Cabecera duplicada");return;
                }
            }
            if(h==null||headers.containsKey("transfer-encoding")||
                ("HTTP/1.1".equals(parts[2])&&headers.getOrDefault("host","").isEmpty())){
                respondText(output,400,"Bad Request","Petición incompleta o no compatible");return;
            }
            String path = rawPath.split("\\?", 2)[0];
            boolean head = "HEAD".equals(method);
            Semaphore lane=null;
            if(path.equals("/media/"+room.token)||path.equals("/cast/"+room.token)||
                path.startsWith("/cast/"+room.token+"/")||path.startsWith("/hls/"+room.token+"/")||
                path.startsWith("/dash/"+room.token+"/"))lane=mediaSlots;
            else if(path.equals("/api/live/"+room.token)||path.equals("/api/kick/"+room.token))lane=liveSlots;
            if(lane!=null){
                if(!lane.tryAcquire()){
                    room.diagnostics.record(lane==liveSlots?RoomDiagnostics.Code.LIVE_SATURATED:RoomDiagnostics.Code.MEDIA_SATURATED);
                    head(output,503,"Service Unavailable","text/plain",0L,Collections.singletonMap("Retry-After","1"));return;
                }
                admitted=lane;
            }
            // An unrecognized path must be 404 regardless of session cookies:
            // otherwise the auth gate would reveal whether arbitrary endpoints exist.
            boolean known=path.equals("/room/"+room.token)||
                path.equals("/api/join/"+room.token)||
                path.equals("/api/state/"+room.token)||
                path.equals("/api/diagnostics/"+room.token)||
                path.equals("/api/presence/"+room.token)||
                path.equals("/api/control/"+room.token)||
                path.equals("/api/permissions/"+room.token)||
                path.equals("/api/kick/"+room.token)||
                path.equals("/api/queue/"+room.token)||
                path.equals("/api/display/"+room.token)||
                path.equals("/api/cast/"+room.token)||
                path.equals("/cast/"+room.token)||
                path.startsWith("/cast/"+room.token+"/")||
                path.equals("/api/social/"+room.token)||
                path.equals("/api/live/"+room.token)||
                path.equals("/ws/"+room.token)||
                path.equals("/media/"+room.token)||
                path.equals("/vendor/hls.min.js")||path.equals("/vendor/dash.min.js")||
                path.equals("/favicon.ico")||
                (isDash()&&path.equals("/dash/"+room.token+"/master.mpd"))||
                (isDash()&&path.startsWith("/dash/"+room.token+"/item/"))||
                (isHls()&&path.equals("/hls/"+room.token+"/master.m3u8"))||
                (isHls()&&path.startsWith("/hls/"+room.token+"/item/"));
            if(!known){respondText(output,404,"Not Found","Sala no encontrada");return;}
            if (path.equals("/room/" + room.token) && !method.equals("POST")) {
                // Render one atomic active source snapshot, including its unique
                // item ID, so late-join requests never fetch a different movie.
                RoomQueue.View view=room.queueView();
                RoomQueue.Item active=view.source;
                String body = htmlTemplate.replace("__ROOM_TOKEN__", room.token)
                    .replace("__ROOM_TITLE__", escapeHtml(room.title))
                    .replace("__ROOM_FORMAT__", active.format)
                    .replace("__YOUTUBE_ID__",active.youtubeId==null?"":active.youtubeId)
                    .replace("__SOURCE_ID__",Long.toString(active.id))
                    .replace("__SOURCE_EPOCH__",Long.toString(view.epoch));
                respondBytes(output, 200, "OK", "text/html; charset=utf-8", body.getBytes(StandardCharsets.UTF_8), head);
            } else if (path.equals("/api/join/" + room.token) && method.equals("POST")) {
                if (!sameOriginControl(headers)) {
                    respondText(output,403,"Forbidden","Origen no autorizado");return;
                }
                Map<String,String> joinForm=readFormBody(input,headers,96);
                if(joinForm==null){
                    respondText(output,400,"Bad Request","Código de entrada incorrecto");return;
                }
                try{
                    String session=room.access.join(joinForm.get("code"),s.getInetAddress().getHostAddress(),headers.get("cookie"));
                    byte[] json=("{\"joined\":true,\"owner\":"+
                        (room.access.isOwner(headers.get("x-cinema-owner"))?"true":"false")+
                        "}").getBytes(StandardCharsets.UTF_8);
                    Map<String,String> extra=new LinkedHashMap<>();
                    // HTTP is restricted to the trusted LAN. HttpOnly prevents JS reading
                    // the cookie; Secure is incompatible with an offline http:// hotspot.
                    extra.put("Set-Cookie","cz_session="+session+
                        "; Path=/; HttpOnly; SameSite=Lax; Max-Age=10800");
                    head(output,200,"OK","application/json; charset=utf-8",json.length,extra);
                    output.write(json);
                }catch(SecurityException denied){
                    respondText(output,403,"Forbidden","Código incorrecto o demasiados intentos");
                }
            } else if ((path.equals("/cast/"+room.token)||
                        path.startsWith("/cast/"+room.token+"/")) &&
                        (method.equals("GET")||head||method.equals("OPTIONS"))) {
                // The Google receiver cannot provide a PIN cookie. Both master
                // and EACH signed adaptive child request require the live bearer.
                String root="/cast/"+room.token;
                boolean child=!path.equals(root);
                String bearer,requestedSource,childFormat="",signedChild="";
                if(child){
                    String suffix=path.substring((root+"/").length());
                    String[] sections=suffix.split("/",4);
                    if(sections.length!=4||!sections[3].startsWith("item/")){
                        respondText(output,403,"Forbidden","Cast: ruta de segmento inválida");return;
                    }
                    bearer=sections[0];requestedSource=sections[1];childFormat=sections[2];
                    String childPrefix=root+"/"+bearer+"/"+requestedSource+"/"+childFormat+"/item/";
                    signedChild=rawPath.substring(childPrefix.length());
                }else{
                    Map<String,String> args=parseForm(rawPath.contains("?")?
                        rawPath.substring(rawPath.indexOf('?')+1):"");
                    if(args==null){respondText(output,400,"Bad Request","Consulta Cast inválida");return;}
                    bearer=args.get("ticket");requestedSource=args.get("source");
                }
                RoomQueue.Item source;
                long sourceEpoch;
                synchronized(room){source=room.currentSource();sourceEpoch=room.queueView().epoch;}
                if(!castTickets.valid(bearer,source.id,sourceEpoch,System.currentTimeMillis())
                    ||!Long.toString(source.id).equals(requestedSource)
                    ||!( "mp4".equals(source.format)||"webm".equals(source.format)||
                          "hls".equals(source.format)||"dash".equals(source.format))
                    ||(child&&!childFormat.equals(source.format))){
                    respondText(output,403,"Forbidden","Enlace Cast inválido o caducado");
                    return;
                }
                if(method.equals("OPTIONS")){
                    Map<String,String> extra=new LinkedHashMap<>();
                    extra.put("Access-Control-Allow-Origin","*");
                    extra.put("Access-Control-Allow-Private-Network","true");
                    extra.put("Access-Control-Allow-Methods","GET, HEAD, OPTIONS");
                    extra.put("Access-Control-Allow-Headers","Range, Content-Type, Accept-Encoding");
                    extra.put("Access-Control-Max-Age","600");
                    head(output,204,"No Content","text/plain",0L,extra);
                }else if(!child&&("mp4".equals(source.format)||"webm".equals(source.format))){
                    if(source.file!=null)streamLocal(output,source.file,headers.get("range"),head,true);
                    else streamRemote(output,source.url,headers.get("range"),head,true);
                }else if(!child&&("hls".equals(source.format)||"dash".equals(source.format))){
                    String localHost=s.getLocalAddress().getHostAddress();
                    if(localHost.contains(":"))localHost="["+localHost+"]";
                    String origin="http://"+localHost+":"+port();
                    String castBase=CastManifestUrls.itemBase(origin,room.token,bearer,
                        source.id,source.format);
                    if("hls".equals(source.format))
                        relayHls(output,HlsRelay.validateUri(source.url),null,head,true,castBase,sourceEpoch);
                    else relayDashManifest(output,HlsRelay.validateUri(source.url),head,
                        sourceEpoch,castBase);
                }else if(child&&"hls".equals(source.format)){
                    String localHost=s.getLocalAddress().getHostAddress();
                    if(localHost.contains(":"))localHost="["+localHost+"]";
                    String castBase=CastManifestUrls.itemBase(
                        "http://"+localHost+":"+port(),room.token,bearer,source.id,"hls");
                    try{
                        URI signed=new HlsRelay(room.token,relaySigningSecret+":"+sourceEpoch)
                            .parseItem(signedChild);
                        relayHls(output,signed,headers.get("range"),head,
                            HlsRelay.isPlaylist(signed.toString()),castBase,sourceEpoch);
                    }catch(IOException invalid){
                        respondText(output,403,"Forbidden","Segmento Cast HLS no autorizado");
                    }
                }else if(child&&"dash".equals(source.format)){
                    try{
                        URI signed=new DashRelay(room.token,relaySigningSecret,sourceEpoch)
                            .parseItem(signedChild);
                        streamRemote(output,signed.toString(),headers.get("range"),head,true);
                    }catch(IOException invalid){
                        respondText(output,403,"Forbidden","Segmento Cast DASH no autorizado");
                    }
                }else respondText(output,415,"Unsupported Media Type",
                    "Cast no admite esta fuente o ruta");            } else if (!path.equals("/favicon.ico") &&
                       !room.access.authenticated(headers.get("cookie"))) {
                respondText(output,401,"Unauthorized","Entra en la sala con tu código privado");
                return;
            } else if (path.equals("/ws/"+room.token) && method.equals("GET")) {
                // Browser WS credentials: room cookie + strict same-origin Origin.
                // Mutations are exclusively handled by authenticated HTTP routes.
                if(headers.get("origin")==null||
                   !originMatches(headers.get("origin"),headers.get("host"))){
                    respondText(output,403,"Forbidden","Origen WebSocket no autorizado");return;
                }
                deadlineInput.finishHttp();
                sockets.handle(s,input,output,headers);
                return;
            } else if (path.equals("/api/live/"+room.token) && (method.equals("GET")||head||method.equals("POST"))) {
                LiveSession bridge=liveSession;
                if(method.equals("GET")||head){
                    Map<String,String> query=parseForm(rawPath.contains("?")?
                        rawPath.substring(rawPath.indexOf('?')+1):"");
                    if(query==null){respondText(output,400,"Bad Request","Consulta LIVE inválida");return;}
                    if(head&&"poll".equals(query.get("op"))){
                        respondBytes(output,405,"Method Not Allowed","text/plain; charset=utf-8",
                            "La consulta de candidatos requiere GET".getBytes(StandardCharsets.UTF_8),true);return;
                    }
                    String json;
                    synchronized(liveLock){
                    if(closed)throw new IllegalStateException("Servidor cerrado");
                    if(!room.access.authenticated(headers.get("cookie"))){
                        respondText(output,401,"Unauthorized","Sesión expirada");return;
                    }
                    bridge=liveSession;
                    if("poll".equals(query.get("op"))){
                        if(!validLiveId(query.get("id"))){
                            respondText(output,400,"Bad Request","Participante inválido");return;
                        }
                        try{
                            room.access.requireLivePeer(headers.get("cookie"),query.get("id"));
                        }catch(SecurityException denied){
                            respondText(output,403,"Forbidden","Este directo pertenece a otra sesión");return;
                        }
                        json=bridge==null?"{\"active\":false}":bridge.poll(query.get("id"));
                    }else if(bridge==null)json="{\"active\":false,\"audio\":\"off\"}";
                    else{
                        json=liveStatusBackoff.read(bridge);
                        room.diagnostics.recovered(RoomDiagnostics.Code.LIVE_FAILURE,RoomDiagnostics.Code.LIVE_RECOVERED);
                    }
                    }
                    if(closed||bridge!=liveSession){
                        respondText(output,409,"Conflict","Generación LIVE anterior");return;
                    }
                    // A native call can outlive the credential used to enter it.
                    // Do not return its result to an expired or revoked session.
                    if(!room.access.authenticated(headers.get("cookie"))){
                        respondText(output,401,"Unauthorized","Sesión expirada");return;
                    }
                    respondBytes(output,200,"OK","application/json; charset=utf-8",
                        json.getBytes(StandardCharsets.UTF_8),head);
                }else{
                    if(!sameOriginControl(headers)){
                        respondText(output,403,"Forbidden","Origen de señalización no autorizado");return;
                    }
                    Map<String,String> form=readFormBody(input,headers,18000);
                    if(form==null||!validLiveId(form.get("id"))){
                        respondText(output,400,"Bad Request","Señalización inválida");return;
                    }
                    try{
                        synchronized(liveLock){
                        if(closed)throw new IllegalStateException("Servidor cerrado");
                        // Body reads may block while the host stops/replaces capture.
                        // Never allocate a receiver in the new generation using an old request.
                        if(bridge!=liveSession)throw new IllegalStateException("Generación LIVE anterior");
                        if(bridge==null&&!"leave".equals(form.get("action")))
                            throw new IllegalStateException("LIVE detenido");
                        String action=form.get("action"),id=form.get("id");
                        try{
                        if("offer".equals(action)){
                            // Reject malformed SDP BEFORE allocating/recycling a host slot.
                            String data=form.get("data");
                            if(data==null||data.length()>14000)
                                throw new IllegalArgumentException("SDP grande");
                            String sdp=decodeLive(data,10000);
                            if(!sdp.contains("v=0")||!sdp.contains("m=video"))
                                throw new IllegalArgumentException("SDP inválido");
                            // Browser refresh can lose its final keepalive
                            // "leave" request and strand one of four RTC viewer slots.
                            // A new page presents its prior tab-specific receiver ID.
                            // Reclaim it ONLY if it belongs to this authenticated PIN
                            // cookie; a guessed ID from another guest must stay intact.
                            String previous=form.get("previous");
                            if(previous!=null&&!previous.isEmpty()&&!previous.equals(id)){
                                if(!validLiveId(previous))
                                    throw new IllegalArgumentException("Receptor anterior inválido");
                                try{
                                    room.access.requireLivePeer(headers.get("cookie"),previous);
                                    room.access.removeLivePeer(headers.get("cookie"),previous);
                                    bridge.leave(previous);
                                }catch(SecurityException staleOrForeign){
                                    // The previous page may have cleaned up already.
                                    // Never expose peer ownership or remove another user.
                                }
                            }
                            String recycled=room.access.bindLivePeer(headers.get("cookie"),id);
                            try{
                                if(recycled!=null)bridge.leave(recycled);
                                bridge.offer(id,sdp);
                            }catch(RuntimeException failure){
                                room.access.removeLivePeer(headers.get("cookie"),id);
                                try{bridge.leave(id);}catch(RuntimeException ignored){room.diagnostics.record(RoomDiagnostics.Code.CLEANUP_FAILURE);}
                                throw failure;
                            }
                        }else if("ice".equals(action)){
                            room.access.requireLivePeer(headers.get("cookie"),id);
                            String mid=form.getOrDefault("mid","");
                            if(!mid.matches("[a-zA-Z0-9_-]{0,16}"))
                                throw new IllegalArgumentException("MID inválido");
                            int line=Integer.parseInt(form.getOrDefault("line","-1"));
                            if(line<0||line>32)throw new IllegalArgumentException("MLine inválido");
                            bridge.candidate(id,mid,line,decodeLive(form.get("data"),2048));
                        }else if("leave".equals(action)){
                            room.access.requireLivePeer(headers.get("cookie"),id);
                            if(bridge!=null)bridge.leave(id);
                            room.access.removeLivePeer(headers.get("cookie"),id);
                        }
                        else throw new IllegalArgumentException("Acción inválida");
                        }finally{
                            // A detached operation may have rebound a peer after invalidation.
                            // Replacement hosts cannot acquire liveLock until this cleanup finishes.
                            if(closed||bridge!=liveSession)room.access.clearLivePeers();
                        }
                        }
                        if(closed||bridge!=liveSession)throw new IllegalStateException("Generación LIVE anterior");
                        respondBytes(output,200,"OK","application/json",
                            "{\"ok\":true}".getBytes(StandardCharsets.UTF_8),false);
                    }catch(SecurityException denied){
                        respondText(output,403,"Forbidden","Receptor LIVE no autorizado");return;
                    }catch(IllegalArgumentException invalid){
                        respondText(output,400,"Bad Request","Señalización rechazada");return;
                    }catch(IllegalStateException busy){
                        respondText(output,409,"Conflict","Live Share no disponible");return;
                    }
                }
            } else if (path.equals("/api/kick/"+room.token) && method.equals("POST")) {
                if(!sameOriginControl(headers)||
                    !room.access.isOwner(headers.get("x-cinema-owner"))){
                    respondText(output,403,"Forbidden","Solo anfitrión expulsa invitados");return;
                }
                Map<String,String> form=readFormBody(input,headers,160);
                String client=form==null?null:form.get("id");
                SharedRoom.Snapshot result=null;
                synchronized(liveLock){
                    if(closed)throw new IllegalStateException("Servidor cerrado");
                    java.util.Set<String> peers=Collections.emptySet();
                    synchronized(room){
                        if(client!=null&&room.isGuest(client)&&room.access.hasParticipant(client)){
                            // Presence and credential revocation must be atomic with heartbeats.
                            peers=room.access.revokeParticipant(client);
                            result=room.kickParticipant(client);
                        }
                    }
                    LiveSession live=liveSession;
                    if(live!=null)for(String peer:peers){try{live.leave(peer);}catch(RuntimeException ignored){room.diagnostics.record(RoomDiagnostics.Code.CLEANUP_FAILURE);}}
                }
                if(result==null){
                    respondText(output,404,"Not Found","Invitado no conectado o no expulsable");return;
                }
                respondBytes(output,200,"OK","application/json; charset=utf-8",
                    result.toJson().getBytes(StandardCharsets.UTF_8),false);
            } else if (path.equals("/api/queue/"+room.token) && method.equals("POST")) {
                if(!sameOriginControl(headers)||
                   !room.access.isOwner(headers.get("x-cinema-owner"))){
                    respondText(output,403,"Forbidden","Solo el anfitrión gestiona la cola");return;
                }
                Map<String,String> q=readFormBody(input,headers,2200);
                if(q==null){respondText(output,400,"Bad Request","Cola incorrecta");return;}
                try{
                    long id=q.containsKey("id")?Long.parseLong(q.get("id")):0;
                    SharedRoom.Snapshot result;
                    synchronized(room){
                        if(!room.access.authenticated(headers.get("cookie")))
                            throw new SecurityException("Sesión expirada");
                        long expected=q.containsKey("queueRevision")?Long.parseLong(q.get("queueRevision")):-1;
                        if(q.containsKey("queueRevision")&&expected<0)throw new IllegalArgumentException("Revisión inválida");
                        result=room.queueCommand(q.get("action"),q.get("url"),q.get("title"),id,q.get("commandId"),expected);
                    }
                    respondBytes(output,200,"OK","application/json; charset=utf-8",
                        result.toJson().getBytes(StandardCharsets.UTF_8),false);
                }catch(SecurityException denied){
                    respondText(output,401,"Unauthorized","Sesión expirada");
                }catch(IllegalStateException conflict){
                    respondText(output,409,"Conflict","La cola cambió; vuelve a intentarlo");
                }catch(IllegalArgumentException invalid){
                    respondText(output,400,"Bad Request","Elemento de la cola inválido: "+invalid.getMessage());
                }
            } else if (path.equals("/api/cast/"+room.token) && method.equals("POST")) {
                if(!sameOriginControl(headers)||
                    !room.access.isOwner(headers.get("x-cinema-owner"))){
                    respondText(output,403,"Forbidden","Solo el anfitrión permite Cast");
                    return;
                }
                Map<String,String> form=readFormBody(input,headers,128);
                if(form==null){respondText(output,400,"Bad Request","Petición Cast inválida");return;}
                String action=form.get("action");
                if("revoke".equals(action)){
                    castTickets.revoke();
                    respondBytes(output,200,"OK","application/json; charset=utf-8",
                        "{\"revoked\":true}".getBytes(StandardCharsets.UTF_8),false);
                }else if("issue".equals(action)){
                    RoomQueue.Item selected;
                    long epoch;
                    synchronized(room){selected=room.currentSource();epoch=room.queueView().epoch;}
                    // Adaptive streams use a bearer on every rewritten child link.
                    // HLS encryption/DRM and unsupported DASH MPDs fail closed.
                    if(!("mp4".equals(selected.format)||"webm".equals(selected.format)||
                         "hls".equals(selected.format)||"dash".equals(selected.format))){
                        respondText(output,415,"Unsupported Media Type",
                            "Cast admite MP4, WebM, HLS o DASH sin DRM");return;
                    }
                    CastTickets.Ticket ticket=castTickets.issue(selected.id,epoch,System.currentTimeMillis());
                    String json="{\"path\":"+RoomQueue.quote(ticket.path(room.token))+
                        ",\"sourceId\":"+selected.id+",\"sourceEpoch\":"+epoch+
                        ",\"format\":"+RoomQueue.quote(selected.format)+
                        ",\"expiresAt\":"+ticket.expiresAt+"}";
                    respondBytes(output,200,"OK","application/json; charset=utf-8",
                        json.getBytes(StandardCharsets.UTF_8),false);
                }else respondText(output,400,"Bad Request","Acción Cast no reconocida");
            } else if (path.equals("/api/display/"+room.token) && method.equals("POST")) {
                // Only the owner can mark a live Android TV as primary.
                if(!sameOriginControl(headers)||
                    !room.access.isOwner(headers.get("x-cinema-owner"))){
                    respondText(output,403,"Forbidden","Solo anfitrión asigna la pantalla");return;
                }
                Map<String,String> form=readFormBody(input,headers,256);
                if(form==null||!"select".equals(form.get("action"))){
                    respondText(output,400,"Bad Request","Selección de pantalla inválida");return;
                }
                try{
                    SharedRoom.Snapshot updated=room.selectPrimaryDisplay(form.get("id"));
                    respondBytes(output,200,"OK","application/json; charset=utf-8",
                        updated.toJson().getBytes(StandardCharsets.UTF_8),false);
                }catch(IllegalArgumentException bad){
                    respondText(output,400,"Bad Request","La TV no está conectada o no es compatible");
                }
            } else if (path.equals("/api/social/"+room.token) && method.equals("POST")) {
                if(!sameOriginControl(headers)){
                    respondText(output,403,"Forbidden","Origen de interacción no autorizado");return;
                }
                Map<String,String> data=readFormBody(input,headers,2800);
                if(data==null){
                    respondText(output,400,"Bad Request","Mensaje demasiado grande o inválido");return;
                }
                String action=data.get("action");
                try {
                    SharedRoom.Snapshot state;
                    if("send".equals(action)){
                        String participant=data.get("id");
                        // Exact PIN cookie identity. An arbitrary user-supplied ID is not enough.
                        synchronized(room){
                            String session=room.access.requireParticipant(headers.get("cookie"),participant);
                            state=room.socialEvent(session,participant,data.get("kind"),data.get("text"));
                        }
                    }else if("clear".equals(action)||"enable".equals(action)||"disable".equals(action)){
                        if(!room.access.isOwner(headers.get("x-cinema-owner")))
                            throw new SecurityException("Solo el anfitrión puede moderar la sala");
                        state=room.socialModerate("enable".equals(action),"clear".equals(action));
                    }else throw new IllegalArgumentException("Acción social desconocida");
                    respondBytes(output,200,"OK","application/json; charset=utf-8",
                        state.toJson().getBytes(StandardCharsets.UTF_8),false);
                }catch(RoomSocial.ThrottledException throttled){
                    respondText(output,429,"Too Many Requests","Espera antes de enviar otra interacción");
                }catch(SecurityException denied){
                    respondText(output,403,"Forbidden","Interacción no permitida");
                }catch(IllegalArgumentException invalid){
                    respondText(output,400,"Bad Request","Mensaje o reacción inválida");
                }
            } else if (path.equals("/api/permissions/" + room.token) && method.equals("POST")) {
                if(!sameOriginControl(headers)||!room.access.isOwner(headers.get("x-cinema-owner"))){
                    respondText(output,403,"Forbidden","Solo el anfitrión puede modificar permisos");return;
                }
                Map<String,String> q=readFormBody(input,headers,96);
                if(q==null||!("true".equals(q.get("allow"))||"false".equals(q.get("allow")))){
                    respondText(output,400,"Bad Request","Permiso inválido");return;
                }
                room.setGuestControls("true".equals(q.get("allow")),true);
                respondBytes(output,200,"OK","application/json; charset=utf-8",
                    room.snapshot().toJson().getBytes(StandardCharsets.UTF_8),false);
            } else if(path.equals("/api/diagnostics/"+room.token)&&(method.equals("GET")||head)){
                if(!room.access.isOwner(headers.get("x-cinema-owner"))){
                    respondBytes(output,403,"Forbidden","text/plain",new byte[0],head);return;
                }
                respondBytes(output,200,"OK","application/json; charset=utf-8",
                    room.diagnostics.toJson().getBytes(StandardCharsets.UTF_8),head);
            } else if (path.equals("/api/state/" + room.token) && !method.equals("POST")) {
                respondBytes(output, 200, "OK", "application/json; charset=utf-8",
                    room.snapshot().toJson().getBytes(StandardCharsets.UTF_8), head);
            } else if (path.equals("/api/presence/" + room.token) && method.equals("POST")) {
                // Anonymous client heartbeat is accepted only from the room origin.
                if (!"1".equals(headers.get("x-cinema-control")) ||
                    (headers.get("origin") != null &&
                     !originMatches(headers.get("origin"), headers.get("host")))) {
                    respondText(output, 403, "Forbidden", "Origen no autorizado"); return;
                }
                int length;
                try { length = Integer.parseInt(headers.getOrDefault("content-length", "-1")); }
                catch (NumberFormatException e) { length = -1; }
                if (length < 1 || length > 512) {
                    respondText(output, 400, "Bad Request", "Estado demasiado largo"); return;
                }
                byte[] body = new byte[length];
                int received=0;
                while (received < length) {
                    int n=input.read(body,received,length-received);
                    if (n<0) throw new EOFException("Heartbeat incompleto");
                    received+=n;
                }
                Map<String,String> query=parseForm(new String(body,StandardCharsets.UTF_8));
                if(query==null){respondText(output,400,"Bad Request","Formulario inválido");return;}
                try {
                    SharedRoom.Snapshot info;
                    info=room.authenticatedHeartbeat(headers.get("cookie"),query.get("id"),query.get("status"),
                        query.get("name"),room.access.isOwner(headers.get("x-cinema-owner")),query.get("caps"));
                    respondBytes(output,200,"OK","application/json; charset=utf-8",
                        info.toJson().getBytes(StandardCharsets.UTF_8),false);
                } catch (IllegalArgumentException invalid) {
                    respondText(output,400,"Bad Request","Estado de invitado incorrecto");
                } catch (SecurityException denied){
                    respondText(output,403,"Forbidden","Identidad de invitado en uso");
                }
            } else if (path.equals("/api/control/" + room.token) && method.equals("POST")) {
                boolean owner=room.access.isOwner(headers.get("x-cinema-owner"));
                if(!room.canControl(owner)){
                    respondText(output,403,"Forbidden","Solo el anfitrión controla la sala");return;
                }
                // A custom header prevents cross-site HTML forms from changing the shared state.
                // Cross-origin fetch with this header requires an OPTIONS preflight, which we do not allow.
                if (!"1".equals(headers.get("x-cinema-control"))) {
                    respondText(output, 403, "Forbidden", "Control solo desde la sala"); return;
                }
                String origin = headers.get("origin");
                // Same-origin access only; requests from arbitrary websites are rejected.
                if (origin != null && !originMatches(origin, headers.get("host"))) {
                    respondText(output, 403, "Forbidden", "Origen no autorizado"); return;
                }
                int length;
                try { length = Integer.parseInt(headers.getOrDefault("content-length", "-1")); }
                catch (NumberFormatException e) { length = -1; }
                if (length < 1 || length > 512) { respondText(output, 400, "Bad Request", "Cuerpo incorrecto"); return; }
                byte[] body = new byte[length];
                int read = 0;
                while (read < length) {
                    int n = input.read(body, read, length - read);
                    if (n < 0) throw new EOFException("Body incompleto");
                    read += n;
                }
                Map<String, String> q = parseForm(new String(body, StandardCharsets.UTF_8));
                if(q==null){respondText(output,400,"Bad Request","Formulario inválido");return;}
                try {
                    double t = Double.parseDouble(q.getOrDefault("time", "0"));
                    long expected = -1L;
                    if ("end".equals(q.get("action"))) {
                        try { expected = Long.parseLong(q.getOrDefault("revision", "-1")); }
                        catch (NumberFormatException invalid) { expected = -1L; }
                    }
                    // Receiver hardware events are conditional: never overwrite a
                    // newer room instruction or a changed queue source.
                    boolean cast=q.containsKey("castRevision")||q.containsKey("castSource")||
                                 q.containsKey("castEpoch");
                    SharedRoom.Snapshot result;
                    synchronized(room){
                    if(!room.access.authenticated(headers.get("cookie"))){
                        respondText(output,401,"Unauthorized","Sesión expirada");return;
                    }
                    if(cast){
                        if(!owner){respondText(output,403,"Forbidden","Solo anfitrión controla Cast");return;}
                        if(!q.containsKey("castRevision")||!q.containsKey("castSource")||
                           !q.containsKey("castEpoch")){
                            respondText(output,400,"Bad Request","Referencia Cast incompleta");return;
                        }
                        result=room.castCommand(q.get("action"),t,
                            Long.parseLong(q.get("castRevision")),
                            Long.parseLong(q.get("castSource")),
                            Long.parseLong(q.get("castEpoch")),q.get("commandId"));
                        if(result==null){
                            respondText(output,409,"Conflict","Evento Cast desactualizado");return;
                        }
                    }else if(q.containsKey("controlSource")||q.containsKey("controlEpoch")||q.containsKey("controlGeneration")){
                        if(!q.containsKey("controlSource")||!q.containsKey("controlEpoch")||!q.containsKey("controlGeneration")){
                            respondText(output,400,"Bad Request","Referencia de control incompleta");return;
                        }
                        result=room.sourceScopedCommand(owner,headers.get("cookie"),q.get("action"),t,expected,q.get("commandId"),
                            Long.parseLong(q.get("controlSource")),Long.parseLong(q.get("controlEpoch")),Long.parseLong(q.get("controlGeneration")));
                        if(result==null){
                            respondText(output,409,"Conflict","El vídeo de la sala ha cambiado");return;
                        }
                    }else result=room.authorizedCommand(owner,headers.get("cookie"),
                        q.get("action"),t,expected,q.get("commandId"));
                    }
                    respondBytes(output, 200, "OK", "application/json; charset=utf-8", result.toJson().getBytes(StandardCharsets.UTF_8), false);
                } catch (SecurityException denied) {
                    respondText(output, 403, "Forbidden", "Control no autorizado");
                } catch (IllegalArgumentException e) {
                    respondText(output, 400, "Bad Request", "Control incorrecto");
                }
            } else if (path.equals("/media/" + room.token) && (method.equals("GET") || head)) {
                // Pin each request to the source seen by the browser. A delayed
                // Range request for video A must never receive bytes from video B.
                RoomQueue.Item active;
                long epoch;
                synchronized(room){
                    active=room.currentSource();
                    epoch=room.queueView().epoch;
                }
                if(!matchesRequestedSource(rawPath,active.id,epoch)){
                    respondText(output,410,"Gone","Este vídeo ya no es el activo");return;
                }
                if (active.youtubeId!=null) { respondText(output, 404, "Not Found", "YouTube funciona mediante su reproductor oficial"); return; }
                if (active.file != null) streamLocal(output,active.file,headers.get("range"),head);
                else streamRemote(output,active.url,headers.get("range"),head);
            } else if (path.equals("/vendor/dash.min.js") && (method.equals("GET")||head)) {
                byte[] library=dashPlayer;
                if(library.length==0)respondText(output,404,"Not Found","DASH.js no incluido");
                else respondBytes(output,200,"OK","text/javascript; charset=utf-8",library,head);
            } else if (isDash()&&path.equals("/dash/"+room.token+"/master.mpd")&&
                       (method.equals("GET")||head)) {
                RoomQueue.Item active;
                long epoch;
                synchronized(room){active=room.currentSource();epoch=room.queueView().epoch;}
                if(!matchesRequestedSource(rawPath,active.id,epoch)){
                    respondText(output,410,"Gone","La fuente DASH ha cambiado");return;
                }
                if(active.url==null||active.youtubeId!=null){
                    respondText(output,415,"Unsupported Media Type","DASH requiere origen HTTPS");return;
                }
                relayDashManifest(output,HlsRelay.validateUri(active.url),head,epoch);
            } else if (isDash()&&path.startsWith("/dash/"+room.token+"/item/")&&
                       (method.equals("GET")||head)) {
                try{
                    String signed=rawPath.substring(("/dash/"+room.token+"/item/").length());
                    RoomQueue.View view=room.queueView();
                    if(!"dash".equals(view.source.format)){
                        respondText(output,410,"Gone","La fuente DASH ha cambiado");return;
                    }
                    URI segment=new DashRelay(room.token,relaySigningSecret,view.epoch).parseItem(signed);
                    streamRemote(output,segment.toString(),headers.get("range"),head);
                }catch(IOException invalid){
                    respondText(output,403,"Forbidden","Segmento DASH no autorizado o incompatible");
                }
            } else if (path.equals("/vendor/hls.min.js") && (method.equals("GET") || head)) {
                if (hlsPlayer.length == 0) respondText(output, 404, "Not Found", "HLS no incluido");
                else respondBytes(output, 200, "OK", "text/javascript; charset=utf-8", hlsPlayer, head);
            } else if (isHls() && (method.equals("GET") || head) &&
                       path.equals("/hls/" + room.token + "/master.m3u8")) {
                RoomQueue.Item active;
                long epoch;
                synchronized(room){
                    active=room.currentSource();
                    epoch=room.queueView().epoch;
                }
                if(!"hls".equals(active.format)){
                    respondText(output,410,"Gone","La fuente HLS ha cambiado");return;
                }
                if(!matchesRequestedSource(rawPath,active.id,epoch)){
                    respondText(output,410,"Gone","Este HLS ya no es el activo");return;
                }
                relayHls(output, HlsRelay.validateUri(active.url), headers.get("range"), head, true, null, epoch);
            } else if (isHls() && (method.equals("GET") || head) &&
                       path.startsWith("/hls/" + room.token + "/item/")) {
                String signed = path.substring(("/hls/" + room.token + "/item/").length());
                try {
                    long epoch;
                    synchronized(room){
                        if(!"hls".equals(room.currentSource().format)){
                            respondText(output,410,"Gone","La fuente HLS ha cambiado");return;
                        }
                        epoch=room.queueView().epoch;
                    }
                    URI target = webHlsSigner(epoch).parseItem(signed);
                    relayHls(output, target, headers.get("range"), head,
                        HlsRelay.isPlaylist(target.toString()),null,epoch);
                } catch (IOException invalid) {
                    respondText(output, 403, "Forbidden", "Segmento HLS no autorizado");
                }
            } else if (path.equals("/favicon.ico")) {
                respondBytes(output, 204, "No Content", "text/plain", new byte[0], head);
            } else {
                respondText(output, 404, "Not Found", "Sala no encontrada");
            }
            output.flush();
            }catch(IOException failure){
                // Never append an HTTP error to bytes of an already started response.
                if(!output.committed)respondText(output,admitted==mediaSlots?502:400,
                    admitted==mediaSlots?"Bad Gateway":"Bad Request","Petición interrumpida");
            }catch(RuntimeException failure){
                room.diagnostics.record(admitted==liveSlots?RoomDiagnostics.Code.LIVE_FAILURE:RoomDiagnostics.Code.REQUEST_FAILURE);
                if(!output.committed)respondText(output,503,"Service Unavailable","Operación temporalmente no disponible");
            }
        } catch(IOException disconnected){
            // Socket closure is local to this request.
        } finally{
            if(admitted!=null)admitted.release();
        }
    }

    /** Commit exactly one HTTP response; a failure afterwards only closes its socket. */
    private static final class ResponseOutput extends FilterOutputStream {
        boolean committed;
        ResponseOutput(OutputStream out){super(out);}
        @Override public void write(int value)throws IOException{committed=true;out.write(value);}
        @Override public void write(byte[] data,int offset,int length)throws IOException{
            if(length>0)committed=true;
            out.write(data,offset,length);
        }
    }

    private static boolean validLiveId(String id){
        return id!=null&&id.matches("[a-zA-Z0-9_-]{16,64}");
    }
    private static String decodeLive(String base64,int maxBytes){
        if(base64==null)throw new IllegalArgumentException("Datos ausentes");
        byte[] bytes;
        try{bytes=Base64.getDecoder().decode(base64);}
        catch(IllegalArgumentException bad){throw new IllegalArgumentException("Base64 inválido");}
        if(bytes.length==0||bytes.length>maxBytes)throw new IllegalArgumentException("Datos excesivos");
        return new String(bytes,StandardCharsets.UTF_8);
    }
    private static boolean sameOriginControl(Map<String,String> headers){
        if(!"1".equals(headers.get("x-cinema-control")))return false;
        String origin=headers.get("origin");
        return origin==null||originMatches(origin,headers.get("host"));
    }
    private static Map<String,String> readFormBody(InputStream in,Map<String,String> headers,int max)
            throws IOException {
        int length;
        try{length=Integer.parseInt(headers.getOrDefault("content-length","-1"));}
        catch(NumberFormatException invalid){return null;}
        if(length<=0||length>max)return null;
        byte[] data=new byte[length];
        int got=0;
        while(got<length){
            int count=in.read(data,got,length-got);
            if(count<0)throw new EOFException("Formulario incompleto");
            got+=count;
        }
        return parseForm(new String(data,StandardCharsets.UTF_8));
    }

    private static Map<String,String> castCors(){
        Map<String,String> extra=new LinkedHashMap<>();
        extra.put("Access-Control-Allow-Origin","*");
        extra.put("Access-Control-Allow-Private-Network","true");
        extra.put("Access-Control-Expose-Headers","Content-Range, Accept-Ranges");
        return extra;
    }
    private void relayDashManifest(OutputStream out,URI source,boolean headOnly,long epoch)throws IOException{
        relayDashManifest(out,source,headOnly,epoch,null);
    }
    private void relayDashManifest(OutputStream out,URI source,boolean headOnly,long epoch,
                                   String castItemBase)throws IOException{
        HttpURLConnection remote=null;
        try{
            remote=HlsRelay.open(source,"GET",null);
            if(remote.getResponseCode()!=200){
                respondText(out,502,"Bad Gateway","Manifiesto DASH no disponible");return;
            }
            byte[] original;
            try(InputStream body=remote.getInputStream()){
                original=HlsRelay.readPlaylist(body); // 2 MiB strict limit
            }
            URI effective=HlsRelay.validateUri(remote.getURL().toString());
            String rewritten;
            try{
                rewritten=new DashRelay(room.token,relaySigningSecret,epoch).rewrite(
                    new String(original,StandardCharsets.UTF_8),effective);
            }catch(IOException unsupported){
                respondText(out,415,"Unsupported Media Type",unsupported.getMessage());return;
            }
            if(castItemBase!=null)rewritten=rewritten.replace(
                "/dash/"+room.token+"/item/",castItemBase);
            byte[] payload=rewritten.getBytes(StandardCharsets.UTF_8);
            head(out,200,"OK","application/dash+xml; charset=utf-8",payload.length,
                castItemBase==null?Collections.emptyMap():castCors());
            if(!headOnly)out.write(payload);
        }finally{if(remote!=null)remote.disconnect();}
    }

    // Bind browser URLs to the current source epoch, separately from Cast tickets.
    private HlsRelay webHlsSigner(long epoch){
        return new HlsRelay(room.token,relaySigningSecret+":web:"+epoch);
    }
    private void relayHls(OutputStream out,URI uri,String range,boolean headOnly,
                          boolean playlist,String castItemBase,long sourceEpoch)throws IOException{
        HttpURLConnection remote = null;
        try {
            remote = HlsRelay.open(uri, headOnly ? "HEAD" : "GET", playlist ? null : range);
            int code = remote.getResponseCode();
            if (code != 200 && code != 206) {
                respondText(out, 502, "Bad Gateway", "Fuente HLS no disponible (HTTP " + code + ")");
                return;
            }
            // Some CDNs use generic MIME types. The extension is more reliable for HLS manifests.
            String mime = remote.getContentType();
            boolean manifest = playlist || (mime != null && (
                mime.toLowerCase(Locale.ROOT).contains("mpegurl") ||
                mime.toLowerCase(Locale.ROOT).contains("vnd.apple.mpegurl")));
            if (manifest) {
                if (headOnly) {
                    head(out, 200, "OK", "application/vnd.apple.mpegurl; charset=utf-8", -1L,
                         castItemBase==null?Collections.emptyMap():castCors());
                    return;
                }
                byte[] input;
                try (InputStream stream = remote.getInputStream()) {
                    input = HlsRelay.readPlaylist(stream);
                }
                String rewritten;
                try {
                    URI effective = HlsRelay.validateUri(remote.getURL().toString());
                    // Preserve the source epoch captured before remote I/O, even
                    // if the queue changes while the manifest is downloading.
                    HlsRelay signer=castItemBase==null?webHlsSigner(sourceEpoch):
                        new HlsRelay(room.token,relaySigningSecret+":"+sourceEpoch);
                    rewritten=signer.rewritePlaylist(
                        new String(input,StandardCharsets.UTF_8),effective);
                } catch (IOException error) {
                    respondText(out, 415, "Unsupported Media Type", error.getMessage());
                    return;
                }
                if(castItemBase!=null)rewritten=rewritten.replace(
                    "/hls/"+room.token+"/item/",castItemBase);
                byte[] payload=rewritten.getBytes(StandardCharsets.UTF_8);
                head(out,200,"OK","application/vnd.apple.mpegurl; charset=utf-8",
                    payload.length,castItemBase==null?Collections.emptyMap():castCors());
                out.write(payload);
                return;
            }
            String path = uri.getPath().toLowerCase(Locale.ROOT);
            String type = path.endsWith(".ts") ? "video/mp2t" :
                (path.endsWith(".m4s") || path.endsWith(".mp4") || path.endsWith(".cmfv")) ?
                "video/mp4" : "application/octet-stream";
            Map<String, String> extra = castItemBase==null?new LinkedHashMap<>():castCors();
            extra.put("Accept-Ranges", remote.getHeaderField("Accept-Ranges") == null ? "bytes" :
                            remote.getHeaderField("Accept-Ranges"));
            String contentRange = remote.getHeaderField("Content-Range");
            if (contentRange != null && code == 206) extra.put("Content-Range", contentRange);
            long size = remote.getContentLengthLong();
            head(out, code, code == 206 ? "Partial Content" : "OK", type, size, extra);
            if (headOnly) return;
            try (InputStream stream = remote.getInputStream()) {
                transferRemote(out, stream, size);
            }
        } catch (IOException error) {
            // This response is only possible before headers were written.
            // IOException after response start will simply close the socket.
            if (remote == null) respondText(out, 502, "Bad Gateway", "No se pudo conectar con fuente HTTPS");
            else throw error;
        } finally {
            if (remote != null) remote.disconnect();
        }
    }

    private static void transferRemote(OutputStream out, InputStream source, long size) throws IOException {
        byte[] data = new byte[64 * 1024];
        int got;
        if (size < 0) {
            while ((got = source.read(data)) != -1) {
                out.write(Integer.toHexString(got).getBytes(StandardCharsets.US_ASCII));
                out.write("\r\n".getBytes(StandardCharsets.US_ASCII));
                out.write(data, 0, got);
                out.write("\r\n".getBytes(StandardCharsets.US_ASCII));
            }
            out.write("0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
        } else {
            long left = size;
            while (left > 0 && (got = source.read(data, 0, (int)Math.min(data.length, left))) != -1) {
                out.write(data, 0, got);
                left -= got;
            }
        }
    }

    private void streamLocal(OutputStream out,File file,String range,boolean head) throws IOException {
        streamLocal(out,file,range,head,false);
    }
    private void streamLocal(OutputStream out,File file,String range,boolean head,boolean forCast) throws IOException {
        long length = file.length();
        if (length <= 0) { respondText(out, 404, "Not Found", "Vídeo vacío"); return; }
        long first = 0, last = length - 1;
        boolean partial = range != null && range.startsWith("bytes=");
        if (partial) {
            try {
                String spec = range.substring(6).trim();
                if (spec.contains(",")) throw new IllegalArgumentException();
                String[] fields = spec.split("-", -1);
                if (fields.length != 2) throw new IllegalArgumentException();
                if (fields[0].isEmpty()) {
                    long suffix = Long.parseLong(fields[1]);
                    if (suffix <= 0) throw new IllegalArgumentException();
                    first = Math.max(0L, length - suffix);
                } else {
                    first = Long.parseLong(fields[0]);
                    if (!fields[1].isEmpty()) last = Math.min(last, Long.parseLong(fields[1]));
                }
                if (first < 0 || first >= length || first > last) throw new IllegalArgumentException();
            } catch (RuntimeException e) {
                Map<String, String> extra = new LinkedHashMap<>();
                extra.put("Content-Range", "bytes */" + length);
                head(out, 416, "Range Not Satisfiable", "text/plain", 0L, extra);
                return;
            }
        }
        Map<String, String> extra = new LinkedHashMap<>();
        extra.put("Accept-Ranges", "bytes");
        if(forCast){
            extra.put("Access-Control-Allow-Origin","*");
            extra.put("Access-Control-Allow-Private-Network","true");
            extra.put("Access-Control-Expose-Headers","Content-Range, Accept-Ranges");
        }
        if (partial) extra.put("Content-Range", "bytes " + first + "-" + last + "/" + length);
        // Keep the correct container MIME: Chrome can decode WebM only if the
        // video codecs and the Content-Type agree. MKV/TS remain host-preview only.
        String mediaType=FormatSupport.mime(FormatSupport.detect(file.getName()));
        head(out, partial ? 206 : 200, partial ? "Partial Content" : "OK", mediaType, last - first + 1, extra);
        if (head) return;
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            raf.seek(first);
            long left = last - first + 1;
            byte[] block = new byte[64 * 1024];
            while (left > 0) {
                int count = raf.read(block, 0, (int)Math.min(block.length, left));
                if (count < 0) break;
                out.write(block, 0, count);
                left -= count;
            }
        }
    }

    private void streamRemote(OutputStream out,String sourceUrl,String range,boolean headOnly) throws IOException {
        streamRemote(out,sourceUrl,range,headOnly,false);
    }
    private void streamRemote(OutputStream out,String sourceUrl,String range,boolean headOnly,boolean forCast) throws IOException {
        HttpURLConnection remote = null;
        try {
            URL url = new URL(sourceUrl);
            if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getUserInfo() != null) {
                respondText(out, 400, "Bad Request", "El origen debe ser HTTPS"); return;
            }
            remote = HlsRelay.open(HlsRelay.validateUri(url.toString()), headOnly ? "HEAD" : "GET", range);
            int status = remote.getResponseCode();
            if (status != 200 && status != 206) {
                respondText(out, 502, "Bad Gateway", "El origen no ofrece un MP4 directo reproducible (HTTP " + status + ")");
                return;
            }
            String type = remote.getContentType();
            if (type == null || type.trim().isEmpty()) type = "video/mp4";
            Map<String, String> extra = new LinkedHashMap<>();
            extra.put("Accept-Ranges", "bytes");
            if(forCast){
            extra.put("Access-Control-Allow-Origin","*");
            extra.put("Access-Control-Allow-Private-Network","true");
            extra.put("Access-Control-Expose-Headers","Content-Range, Accept-Ranges");
        }
            String contentRange = remote.getHeaderField("Content-Range");
            if (contentRange != null && status == 206) extra.put("Content-Range", contentRange);
            long size = remote.getContentLengthLong();
            head(out, status, status == 206 ? "Partial Content" : "OK", type, size, extra);
            if (!headOnly) {
                try (InputStream source = remote.getInputStream()) {
                    byte[] data = new byte[64 * 1024];
                    int got;
                    if (size < 0) {
                        while ((got = source.read(data)) != -1) {
                            out.write(Integer.toHexString(got).getBytes(StandardCharsets.US_ASCII));
                            out.write("\r\n".getBytes(StandardCharsets.US_ASCII));
                            out.write(data, 0, got);
                            out.write("\r\n".getBytes(StandardCharsets.US_ASCII));
                        }
                        out.write("0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                    } else {
                        long left = size;
                        while (left > 0 && (got = source.read(data, 0, (int)Math.min(data.length, left))) != -1) {
                            out.write(data, 0, got);
                            left -= got;
                        }
                    }
                }
            }
        } finally {
            if (remote != null) remote.disconnect();
        }
    }

    private void respondText(OutputStream out, int code, String status, String message) throws IOException {
        respondBytes(out, code, status, "text/plain; charset=utf-8", message.getBytes(StandardCharsets.UTF_8), false);
    }
    private void respondBytes(OutputStream out, int code, String status, String contentType, byte[] data, boolean headOnly) throws IOException {
        head(out, code, status, contentType, (long)data.length, Collections.emptyMap());
        if (!headOnly) out.write(data);
    }
    private void head(OutputStream out, int status, String reason, String type, long size, Map<String,String> extra) throws IOException {
        if(out instanceof ResponseOutput&&((ResponseOutput)out).committed)
            throw new IOException("Respuesta HTTP ya iniciada");
        StringBuilder b = new StringBuilder();
        b.append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n")
         .append("Content-Type: ").append(type.replace("\r", "").replace("\n", "")).append("\r\n")
         .append("Connection: close\r\nCache-Control: no-store\r\n")
         .append("Referrer-Policy: strict-origin-when-cross-origin\r\n")
         .append("X-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\n")
         .append("Content-Security-Policy: default-src 'none'; connect-src 'self' ws:; media-src 'self' blob:; img-src 'self' data:; style-src 'unsafe-inline'; script-src 'self' 'unsafe-inline' https://www.youtube.com; frame-src https://www.youtube.com https://www.youtube-nocookie.com; base-uri 'none'; frame-ancestors 'none'\r\n")
         .append("Permissions-Policy: camera=(), microphone=(), geolocation=()\r\n");
        for (Map.Entry<String, String> item : extra.entrySet())
            b.append(item.getKey()).append(": ").append(item.getValue().replace("\r", "").replace("\n", "")).append("\r\n");
        if (size >= 0) b.append("Content-Length: ").append(size).append("\r\n");
        else b.append("Transfer-Encoding: chunked\r\n");
        b.append("\r\n");
        out.write(b.toString().getBytes(StandardCharsets.US_ASCII));
    }
    private static boolean matchesRequestedSource(String rawPath,long id,long epoch){
        int index=rawPath.indexOf('?');
        if(index<0)return true; // Backward-compatible with previous room clients.
        Map<String,String> args=parseForm(rawPath.substring(index+1));
        if(args==null)return false;
        String expected=args.get("source"),generation=args.get("epoch");
        return (expected==null||expected.equals(Long.toString(id))||("initial".equals(expected)&&epoch==1))&&
            (generation==null||generation.equals(Long.toString(epoch)));
    }
    private static boolean originMatches(String origin, String host) {
        try {
            URI uri = URI.create(origin);
            return host != null && ("http".equalsIgnoreCase(uri.getScheme()))
                && host.equalsIgnoreCase(uri.getRawAuthority());
        } catch (RuntimeException e) { return false; }
    }
    /** Absolute request read deadline: trickled bytes cannot reset the budget. */
    private static final class RequestInput extends FilterInputStream {
        private final Socket socket;
        private final long started=System.nanoTime();
        private boolean http=true;
        RequestInput(Socket socket)throws IOException{super(socket.getInputStream());this.socket=socket;}
        void finishHttp(){http=false;}
        private void beforeRead()throws IOException{
            if(!http)return;
            long remaining=15_000_000_000L-(System.nanoTime()-started);
            if(remaining<=0)throw new SocketTimeoutException("Tiempo de petición agotado");
            socket.setSoTimeout((int)Math.max(1,(remaining+999_999L)/1_000_000L));
        }
        @Override public int read()throws IOException{beforeRead();return in.read();}
        @Override public int read(byte[] b,int off,int len)throws IOException{beforeRead();return in.read(b,off,len);}
    }
    private static String readLine(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(128);
        for (int i = 0; i < limit; i++) {
            int c = in.read();
            if (c == -1) return null; // Never interpret an unterminated line as a complete request.
            if (c == '\n') {
                byte[] data = b.toByteArray();
                int size = data.length;
                if (size > 0 && data[size - 1] == '\r') size--;
                return new String(data, 0, size, StandardCharsets.UTF_8);
            }
            b.write(c);
        }
        throw new IOException("Cabecera demasiado larga");
    }
    private static Map<String, String> parseForm(String body) {
        Map<String, String> result = new HashMap<>();
        if(body.isEmpty())return result;
        for (String part : body.split("&",-1)) {
            String[] kv = part.split("=", 2);
            try {
                String key=URLDecoder.decode(kv[0],"UTF-8");
                String value=kv.length==2?URLDecoder.decode(kv[1],"UTF-8"):"";
                if(key.isEmpty()||result.size()>=32||result.putIfAbsent(key,value)!=null)return null;
            } catch (IllegalArgumentException malformed) { return null; }
            catch (UnsupportedEncodingException e) { throw new IllegalStateException(e); }
        }
        return result;
    }
    private static String escapeHtml(String x) {
        return x.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&#39;");
    }
    private static void closeQuietly(Socket s) { try { s.close(); } catch (IOException ignored) {} }
    @Override public synchronized void close() {
        if(closed)return;
        closed=true;
        running = false;
        liveSession=null;
        room.access.clearLivePeers();
        try { if (listening != null) listening.close(); } catch (IOException ignored) {room.diagnostics.record(RoomDiagnostics.Code.CLEANUP_FAILURE);}
        if(listener!=null)listener.interrupt();
        // Interrupt alone cannot unblock socket reads or streaming writes.
        for(Socket socket:acceptedSockets)closeQuietly(socket);
        acceptedSockets.clear();
        sockets.close();
        castTickets.close();
        pool.shutdownNow();
    }
}
