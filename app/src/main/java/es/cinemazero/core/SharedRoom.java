package es.cinemazero.core;

import java.io.*;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Iterator;

/** Session state and source, no Android dependencies. */
public final class SharedRoom {
    public final String token;
    public final RoomAccess access;
    public final String title;
    public final File localFile;
    public final String remoteUrl;
    public final String youtubeId;
    public final RoomQueue queue;
    public final RoomSocial social=new RoomSocial();
    final RoomDiagnostics diagnostics=new RoomDiagnostics();
    /** Social interactions share the room's presence but never change playback state. */
    public synchronized Snapshot socialEvent(String session,String client,String kind,String value){
        expireClients(System.nanoTime());
        ClientPresence person=clients.get(client);
        if(person==null)throw new SecurityException("Dispositivo desconectado");
        if("moment".equals(kind)){
            RoomQueue.View current=queue.view();
            if(!Long.toString(current.epoch).equals(value))throw new IllegalArgumentException("El vídeo cambió");
            if(!java.util.Arrays.asList("mp4","webm","mkv","ts","youtube").contains(current.source.format))
                throw new IllegalArgumentException("Momentos solo para vídeos");
            social.mark(session,person.name,current.source.id,current.source.title,positionNow());
        }else social.publish(session,person.name,kind,value);
        return snapshot();
    }
    public synchronized Snapshot socialModerate(boolean enabled,boolean clear){
        if(clear)social.clear();
        else social.setEnabled(enabled);
        return snapshot();
    }
    public synchronized RoomQueue.Item currentSource(){return queue.current();}
    /** Readers share the commit lock; no tentative queue state crosses the HTTP boundary. */
    public synchronized RoomQueue.View queueView(){return queue.view();}
    private final java.util.LinkedHashMap<String,java.util.List<String>> queueReceipts=new java.util.LinkedHashMap<>();
    public synchronized Snapshot queueCommand(String action,String url,String title,long id){
        return queueCommand(action,url,title,id,null);
    }
    /** Retry receipts are independent of playback commands and committed only on success. */
    public synchronized Snapshot queueCommand(String action,String url,String title,long id,String requestId){
        return queueCommand(action,url,title,id,requestId,-1);
    }
    public synchronized Snapshot queueCommand(String action,String url,String title,long id,String requestId,long expectedQueueRevision){
        if(requestId!=null&&!requestId.matches("[a-zA-Z0-9_-]{16,64}"))
            throw new IllegalArgumentException("ID de cola inválido");
        java.util.List<String> fingerprint=requestId==null?null:
            java.util.Arrays.asList(action,url,title,Long.toString(id),Long.toString(expectedQueueRevision));
        if(requestId!=null&&queueReceipts.containsKey(requestId)){
            if(!queueReceipts.get(requestId).equals(fingerprint))
                throw new IllegalArgumentException("ID de cola reutilizado con otros datos");
            return snapshot();
        }
        if(expectedQueueRevision>=0&&expectedQueueRevision!=queue.revision())
            throw new IllegalStateException("La cola cambió; vuelve a intentarlo");
        if(action==null)throw new IllegalArgumentException("Acción de cola inválida");
        MutationState previous=beforeCommit();
        long before=queue.epoch(), beforeRevision=queue.revision();
        switch(action){
            case "add":queue.add(title,url);break;
            case "remove":queue.remove(id);break;
            case "up":queue.move(id,-1);break;
            case "down":queue.move(id,1);break;
            case "next":queue.next();break;
            case "previous":queue.previous();break;
            case "auto-on":queue.setAutoNext(true);break;
            case "auto-off":queue.setAutoNext(false);break;
            default:throw new IllegalArgumentException("Acción de cola inválida");
        }
        if(queue.epoch()!=before){
            anchorTime=0;anchorNano=System.nanoTime();
            playback=Playback.PLAYING;
        }
        if(queue.revision()!=beforeRevision)revision++;
        if(requestId!=null){
            remember(queueReceipts,requestId,fingerprint);
        }
        if(queue.revision()!=beforeRevision||requestId!=null)commit(previous);
        return snapshot();
    }
    // A single closed state space makes playing AND ended unrepresentable.
    private enum Playback { PAUSED, PLAYING, ENDED }
    private Playback playback=Playback.PAUSED;
    private double anchorTime = 0.0;
    private long anchorNano = System.nanoTime();
    private long revision = 0;
    // Logical order independent of wall clock and playback revision.
    private long stateGeneration=1,stateSequence=0;
    private static final int RECEIPT_LIMIT=256;
    private final LinkedHashMap<String,Long> recentCommands=new LinkedHashMap<>();
    private static <V> void remember(LinkedHashMap<String,V> history,String id,V value){
        if(history.size()>=RECEIPT_LIMIT)history.remove(history.keySet().iterator().next());
        history.put(id,value);
    }
    private boolean guestControlsAllowed=false;
    // A TV assignment changes presentation, not access rights or the playback clock.
    private String primaryDisplayId="";
    private long deviceRevision=0;
    public synchronized Snapshot selectPrimaryDisplay(String id){
        expireClients(System.nanoTime());
        if(id==null)throw new IllegalArgumentException("Pantalla inválida");
        if(!id.isEmpty()){
            if(!id.matches("[A-Za-z0-9_-]{12,64}"))
                throw new IllegalArgumentException("Identidad inválida");
            ClientPresence person=clients.get(id);
            if(person==null||person.owner||!hasDeviceCapability(person.capabilities,"tv")||
                !("ready".equals(person.state)||"playing".equals(person.state)))
                throw new IllegalArgumentException("Debe ser una TV conectada");
        }
        if(!primaryDisplayId.equals(id)){primaryDisplayId=id;deviceRevision++;}
        return snapshot();
    }
    private static boolean hasDeviceCapability(String caps,String device){
        return caps!=null&&java.util.Arrays.asList(caps.split(",")).contains("device="+device);
    }

    public synchronized void setGuestControls(boolean allow,boolean owner){
        if(!owner)throw new SecurityException("Solo anfitrión");
        guestControlsAllowed=allow;
    }
    public synchronized boolean canControl(boolean owner){
        return owner||guestControlsAllowed;
    }
    /** Expel only a currently active guest; never expel a host identity. */
    public synchronized Snapshot kickParticipant(String client){
        if(client==null||!client.matches("[A-Za-z0-9_-]{12,64}"))
            throw new IllegalArgumentException("Participante inválido");
        ClientPresence presence=clients.get(client);
        if(presence==null)throw new IllegalArgumentException("Participante no conectado");
        if(presence.owner)throw new SecurityException("No puedes expulsar al anfitrión");
        clients.remove(client);
        presenceDirty=true;
        social.presence("leave",presence.name);
        if(client.equals(primaryDisplayId)){primaryDisplayId="";deviceRevision++;}
        return snapshot();
    }
    public synchronized boolean isGuest(String client){
        ClientPresence who=clients.get(client);
        return who!=null&&!who.owner;
    }
    // Ephemeral LAN presence only. No accounts, IP addresses or persistence.
    private static final long PRESENCE_TTL_NANOS = 15_000_000_000L;
    private final Map<String, ClientPresence> clients = new LinkedHashMap<>();
    private boolean presenceDirty=true;
    private String cachedParticipants="[]";
    private int cachedReady,cachedPlaying,cachedBlocked;
    private static final class ClientPresence {
        String state;
        String name;
        String capabilities;
        boolean owner;
        long seenAt;
        ClientPresence(String state, String name, String capabilities, boolean owner, long seenAt) {
            this.state = state;this.name=name;this.capabilities=capabilities;
            this.owner=owner;this.seenAt=seenAt;
        }
    }
    private void expireClients(long now) {
        Iterator<Map.Entry<String,ClientPresence>> iterator=clients.entrySet().iterator();
        while(iterator.hasNext()){
            Map.Entry<String,ClientPresence> entry=iterator.next();
            if(now-entry.getValue().seenAt>PRESENCE_TTL_NANOS){
                if(entry.getKey().equals(primaryDisplayId)){primaryDisplayId="";deviceRevision++;}
                if(!entry.getValue().owner)social.presence("leave",entry.getValue().name);
                iterator.remove();
                presenceDirty=true;
            }
        }
    }
    public synchronized Snapshot heartbeat(String client, String state) {
        return heartbeat(client,state,"Invitado",false);
    }
    public synchronized Snapshot heartbeat(String client, String state, String name, boolean owner) {
        return heartbeat(client,state,name,owner,"unknown");
    }
    /** Capabilities indicate container/decoder candidates, never guaranteed codec success. */
    public synchronized Snapshot heartbeat(String client,String state,String name,
                                           boolean owner,String capabilities) {
        return heartbeatInternal(client,state,name,owner,capabilities,null,false);
    }
    /** Validate all business fields and capacity before binding an authenticated identity. */
    public synchronized Snapshot authenticatedHeartbeat(String cookie,String client,String state,String name,
                                                        boolean owner,String capabilities){
        return heartbeatInternal(client,state,name,owner,capabilities,cookie,true);
    }
    private Snapshot heartbeatInternal(String client,String state,String name,boolean owner,
                                       String capabilities,String cookie,boolean requireSession){
        if(capabilities==null||capabilities.isEmpty())capabilities="unknown";
        if(capabilities.length()>160||!capabilities.matches("[a-zA-Z0-9_,:;=.\\-]+"))
            throw new IllegalArgumentException("Capacidades inválidas");
        if (client == null || !client.matches("[A-Za-z0-9_-]{12,64}") ||
            state == null || !(state.equals("loading") || state.equals("ready") ||
                state.equals("playing") || state.equals("blocked") || state.equals("error"))) {
            throw new IllegalArgumentException("Estado del invitado invalido");
        }
        if(name==null)name="Invitado";
        name=name.trim().replaceAll("[\\p{Cc}\\p{Cf}]", "");
        if(name.isEmpty())name="Invitado";
        if(name.codePointCount(0,name.length())>28)name=name.substring(0,name.offsetByCodePoints(0,28));
        if(owner)name="Anfitrión";
        long now = System.nanoTime();
        expireClients(now);
        if (!clients.containsKey(client) && clients.size() >= 32) {
            throw new IllegalArgumentException("Sala con demasiados clientes");
        }
        if(requireSession)access.bindPresence(cookie,client);
        ClientPresence previous=clients.get(client);
        if(previous==null){
            if(!owner)social.presence("join",name);
            clients.put(client,new ClientPresence(state,name,capabilities,owner,now));
            presenceDirty=true;
        }else{
            if(!previous.state.equals(state)||!previous.name.equals(name)||
                !previous.capabilities.equals(capabilities)||previous.owner!=owner){
                previous.state=state;previous.name=name;previous.capabilities=capabilities;
                previous.owner=owner;presenceDirty=true;
            }
            previous.seenAt=now;
        }
        if(client.equals(primaryDisplayId)&&(owner||!hasDeviceCapability(capabilities,"tv")||
            !("ready".equals(state)||"playing".equals(state)))){
            primaryDisplayId="";deviceRevision++;
        }
        return snapshot();
    }

    public SharedRoom(String title, File localFile, String remoteUrl) {
        this(title,localFile,remoteUrl,null,null,null);
    }
    /** Reattach the exact invitation and owner identity after a service-only restart. */
    public SharedRoom(String title,File localFile,String remoteUrl,
                      String previousToken,String previousPin,String previousOwnerSecret) {
        this(title,localFile,remoteUrl,previousToken,previousPin,previousOwnerSecret,
            ()->System.nanoTime()/1_000_000L);
    }
    /** Deterministic session expiry seam; production uses the monotonic clock above. */
    public SharedRoom(String title,File localFile,String remoteUrl,
                      String previousToken,String previousPin,String previousOwnerSecret,
                      java.util.function.LongSupplier sessionClock) {
        if(previousToken!=null&&!previousToken.matches("[0-9a-f]{40}"))
            throw new IllegalArgumentException("Token de sala no válido");
        if(previousToken==null&&(previousPin!=null||previousOwnerSecret!=null))
            throw new IllegalArgumentException("Credenciales sin token");
        this.access=new RoomAccess(previousPin,previousOwnerSecret,sessionClock);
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
        this.queue=new RoomQueue(this.title,localFile,remoteUrl);
        byte[] secret = new byte[20];
        new SecureRandom().nextBytes(secret);
        StringBuilder key = new StringBuilder(40);
        for (byte b : secret) key.append(String.format(Locale.US, "%02x", b & 0xff));
        this.token = previousToken==null?key.toString():previousToken;
    }

    private double positionNow() {
        if (playback!=Playback.PLAYING) return anchorTime;
        return anchorTime + Math.max(0, System.nanoTime() - anchorNano) / 1_000_000_000.0;
    }

    public synchronized Snapshot snapshot() {
        expireClients(System.nanoTime());
        if(presenceDirty){
        int playingClients = 0, readyClients = 0, blockedClients = 0;
        for (ClientPresence client : clients.values()) {
            if ("playing".equals(client.state)) playingClients++;
            if ("ready".equals(client.state) || "playing".equals(client.state)) readyClients++;
            if ("blocked".equals(client.state)) blockedClients++;
        }
        StringBuilder people=new StringBuilder("[");
        for(Map.Entry<String,ClientPresence> entry:clients.entrySet()){
            ClientPresence participant=entry.getValue();
            if(people.length()>1)people.append(',');
            people.append("{\"id\":").append(json(entry.getKey()))
                .append(",\"name\":").append(json(participant.name))
                .append(",\"state\":").append(json(participant.state))
                .append(",\"capabilities\":").append(json(participant.capabilities))
                .append(",\"owner\":").append(participant.owner).append('}');
        }
        people.append(']');
        cachedParticipants=people.toString();
        cachedReady=readyClients;cachedPlaying=playingClients;cachedBlocked=blockedClients;
        presenceDirty=false;
        }
        RoomSocial.State conversation=social.snapshot();
        RoomQueue.View queueView=queue.view();
        return new Snapshot(playback==Playback.PLAYING, playback==Playback.ENDED, positionNow(), revision,
            clients.size(), cachedReady, cachedPlaying, cachedBlocked,
            guestControlsAllowed,cachedParticipants,
            queueView.source.sourceJson(),queueView.json,queueView.index,queueView.autoNext,
            queueView.epoch,queueView.revision,conversation.json,conversation.revision,
            primaryDisplayId,deviceRevision,stateGeneration,++stateSequence);
    }

    /** Client requests are serialized; the server owns the playback clock. */
    public synchronized Snapshot command(String action, double time) {
        return command(action,time,-1);
    }

    /**
     * End reports require the revision seen at the time of the player event.
     * Delayed end events must never stop an intentional replay or seek.
     */
    public synchronized Snapshot command(String action, double time, long expectedRevision) {
        return command(action,time,expectedRevision,null);
    }
    /**
     * Physical Cast remote commands are accepted only for the source and
     * authoritative room revision that produced the receiver event.
     * A null result signals a stale or ended room and maps to HTTP 409.
     */
    public synchronized Snapshot castCommand(String action,double time,long expectedRevision,
                                              long sourceId,long sourceEpoch,String commandId){
        if(expectedRevision<0||sourceId<=0||sourceEpoch<=0||
           !("play".equals(action)||"pause".equals(action)||"seek".equals(action)))
            throw new IllegalArgumentException("Evento Cast incorrecto");
        if(revision!=expectedRevision||queue.current().id!=sourceId||
           queue.epoch()!=sourceEpoch||playback==Playback.ENDED)return null;
        return command(action,time,-1,commandId);
    }

    /** Validate credentials and permissions at the same serialization point as playback. */
    public synchronized Snapshot authorizedCommand(boolean owner,String cookie,String action,
                                                    double time,long expectedRevision,String id){
        if(!owner&&(!guestControlsAllowed||!access.authenticated(cookie)))
            throw new SecurityException("Control no autorizado");
        return command(action,time,expectedRevision,id);
    }

    /** Browser controls are scoped to the source instance observed at the tap. */
    public synchronized Snapshot sourceScopedCommand(boolean owner,String cookie,String action,
            double time,long expectedRevision,String id,long sourceId,long sourceEpoch,long generation){
        if(!access.authenticated(cookie)||!canControl(owner))
            throw new SecurityException("Control no autorizado");
        if(sourceId<=0||sourceEpoch<=0||generation<=0)
            throw new IllegalArgumentException("Referencia de fuente incorrecta");
        if(queue.current().id!=sourceId||queue.epoch()!=sourceEpoch||stateGeneration!=generation)
            return null;
        return authorizedCommand(owner,cookie,action,time,expectedRevision,id);
    }

    private Snapshot rememberCommand(String id,MutationState previous,boolean changed){
        if(id!=null){
            remember(recentCommands,id,revision);
        }
        if(changed||id!=null)commit(previous);
        return snapshot();
    }

    /** At-most-once per optional client request ID within the bounded retry history. */
    public synchronized Snapshot command(String action,double time,long expectedRevision,String id) {
        if(id!=null){
            if(!id.matches("[a-zA-Z0-9_-]{16,64}"))throw new IllegalArgumentException("ID inválido");
            if(recentCommands.containsKey(id))return snapshot();
        }
        if (action == null || Double.isNaN(time) || Double.isInfinite(time)) {
            throw new IllegalArgumentException("Control inválido");
        }
        MutationState previous=beforeCommit();
        switch (action) {
            case "play":
                // An ended room can only restart via an explicit "replay" action.
                if (playback!=Playback.PAUSED) return rememberCommand(id,previous,false);
                anchorNano = System.nanoTime();
                playback=Playback.PLAYING;
                break;
            case "pause":
                if (playback!=Playback.PLAYING) return rememberCommand(id,previous,false);
                anchorTime = positionNow();
                playback=Playback.PAUSED;
                break;
            case "seek":
                anchorTime = Math.max(0, Math.min(86400, time));
                anchorNano = System.nanoTime();
                // Seeking away from the terminal frame is an explicit user action.
                if(playback==Playback.ENDED)playback=Playback.PAUSED;
                break;
            case "replay":
                anchorTime = 0.0;
                anchorNano = System.nanoTime();
                playback=Playback.PLAYING;
                break;
            case "end":
                if (playback==Playback.ENDED || expectedRevision != revision || time <= 0) return rememberCommand(id,previous,false);
                // Never loop back to the beginning implicitly. Advance at most
                // once per matching source/revision if another item exists.
                if(queue.autoNext()&&queue.next()){
                    anchorTime=0;
                    anchorNano=System.nanoTime();
                    playback=Playback.PLAYING;
                }else{
                    anchorTime=Math.max(0, Math.min(86400, time));
                    playback=Playback.ENDED;
                }
                break;
            default:
                throw new IllegalArgumentException("Control desconocido");
        }
        revision++;
        return rememberCommand(id,previous,true);
    }

    private RoomCheckpointStore checkpoint;
    /** Attach before publishing the server. Never restore sessions, TV assignments or LIVE consent. */
    public synchronized void attachCheckpoint(RoomCheckpointStore store,boolean recover)throws IOException{
        if(checkpoint!=null)throw new IllegalStateException("Checkpoint ya conectado");
        byte[] saved=recover?store.read():null;
        if(saved!=null)restoreCheckpoint(saved,true);
        store.write(encodeCheckpoint());
        checkpoint=store;
    }
    /** Rollback stays in memory; binary decoding is only a restart boundary. */
    private final class MutationState {
        final RoomQueue.Saved queueState=queue.saveState();
        final Playback mode=playback;
        final double time=anchorTime;
        final long nano=anchorNano,version=revision;
        final LinkedHashMap<String,Long> controls=new LinkedHashMap<>(recentCommands);
        final LinkedHashMap<String,java.util.List<String>> receipts=new LinkedHashMap<>(queueReceipts);
        void restore(){
            queue.restoreCheckpoint(queueState,false);
            playback=mode;anchorTime=time;anchorNano=nano;revision=version;
            recentCommands.clear();recentCommands.putAll(controls);
            queueReceipts.clear();queueReceipts.putAll(receipts);
        }
    }
    private MutationState beforeCommit(){return checkpoint==null?null:new MutationState();}
    private void commit(MutationState previous){
        if(checkpoint==null)return;
        try{checkpoint.write(encodeCheckpoint());}
        catch(IOException|RuntimeException failure){
            diagnostics.record(RoomDiagnostics.Code.STORAGE_FAILURE);
            try{previous.restore();}
            catch(RuntimeException rollback){
                diagnostics.record(RoomDiagnostics.Code.STORAGE_ROLLBACK_FAILED);
                throw new IllegalStateException("No se pudo restaurar el estado",rollback);
            }
            throw new IllegalStateException("No se pudo confirmar la operación",failure);
        }
        // A diagnostic side effect must not roll back an already committed file.
        diagnostics.recovered(RoomDiagnostics.Code.STORAGE_FAILURE,RoomDiagnostics.Code.STORAGE_RECOVERED);
    }
    private byte[] encodeCheckpoint()throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(bytes)){
            out.writeInt(2);out.writeUTF(token);out.writeLong(stateGeneration);
            out.writeUTF(playback.name());out.writeDouble(positionNow());out.writeLong(revision);
            queue.writeCheckpoint(out);
            out.writeInt(recentCommands.size());
            for(Map.Entry<String,Long> entry:recentCommands.entrySet()){
                out.writeUTF(entry.getKey());out.writeLong(entry.getValue());
            }
            out.writeInt(queueReceipts.size());
            for(Map.Entry<String,java.util.List<String>> entry:queueReceipts.entrySet()){
                out.writeUTF(entry.getKey());
                for(String value:entry.getValue()){
                    out.writeBoolean(value!=null);
                    if(value!=null)out.writeUTF(value);
                }
            }
        }
        return bytes.toByteArray();
    }
    private void restoreCheckpoint(byte[] payload,boolean restart)throws IOException{
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(payload))){
            int schema=in.readInt();
            if((schema!=1&&schema!=2)||!token.equals(in.readUTF()))throw new IOException("Checkpoint de otra sala");
            long savedGeneration=schema==2?in.readLong():1;
            if(savedGeneration<1||savedGeneration>=Long.MAX_VALUE-1)throw new IOException("Generación inválida");
            Playback savedMode;
            try{savedMode=Playback.valueOf(in.readUTF());}
            catch(IllegalArgumentException invalid){throw new IOException("Reproducción guardada inválida",invalid);}
            double savedPosition=in.readDouble();long savedRevision=in.readLong();
            if(!Double.isFinite(savedPosition)||savedPosition<0||savedRevision<0||savedRevision==Long.MAX_VALUE)
                throw new IOException("Reloj guardado inválido");
            RoomQueue.Saved savedQueue=RoomQueue.readCheckpoint(in,localFile,remoteUrl);
            LinkedHashMap<String,Long> controls=new LinkedHashMap<>();
            int count=in.readInt();
            if(count<0||count>RECEIPT_LIMIT)throw new IOException("Recibos inválidos");
            for(int i=0;i<count;i++){
                String id=in.readUTF();long version=in.readLong();
                if(!id.matches("[a-zA-Z0-9_-]{16,64}")||version<0||version>savedRevision||controls.put(id,version)!=null)
                    throw new IOException("Recibo inválido");
            }
            LinkedHashMap<String,java.util.List<String>> receipts=new LinkedHashMap<>();
            count=in.readInt();
            if(count<0||count>RECEIPT_LIMIT)throw new IOException("Recibos de cola inválidos");
            for(int i=0;i<count;i++){
                String id=in.readUTF();
                java.util.List<String> values=new java.util.ArrayList<>();
                for(int j=0;j<5;j++)values.add(in.readBoolean()?in.readUTF():null);
                if(!id.matches("[a-zA-Z0-9_-]{16,64}")||receipts.put(id,values)!=null)
                    throw new IOException("Recibo de cola inválido");
            }
            if(in.read()!=-1)throw new IOException("Checkpoint contiene datos adicionales");
            // All decoding and validation completed before publishing anything.
            queue.restoreCheckpoint(savedQueue,restart);
            stateGeneration=savedGeneration+(restart?1:0);
            if(restart)stateSequence=0;
            playback=restart&&savedMode==Playback.PLAYING?Playback.PAUSED:savedMode;
            anchorTime=savedPosition;anchorNano=System.nanoTime();revision=savedRevision+(restart?1:0);
            recentCommands.clear();recentCommands.putAll(controls);
            queueReceipts.clear();queueReceipts.putAll(receipts);
        }
    }

    private static String json(String value){
        StringBuilder out=new StringBuilder("\"");
        for(int i=0;i<value.length();i++){
            char c=value.charAt(i);
            if(c=='\"'||c=='\\')out.append('\\');
            if(c<32){out.append(' ');continue;}
            out.append(c);
        }
        return out.append('\"').toString();
    }

    public static final class Snapshot {
        public final boolean playing;
        public final boolean ended;
        public final double position;
        public final long revision;
        public final int connected, ready, playingClients, blocked;
        public final boolean guestControls;
        public final String participantsJson,sourceJson,queueJson,socialJson;
        public final long socialRevision;
        public final int queueIndex;
        public final boolean autoNext;
        public final long sourceEpoch,queueRevision,serverMillis;
        public final String primaryDisplayId;
        public final long deviceRevision,stateGeneration,stateSequence;
        private Snapshot(boolean playing, boolean ended, double position, long revision,
                         int connected, int ready, int playingClients, int blocked,
                         boolean guestControls,String participantsJson,String sourceJson,
                         String queueJson,int queueIndex,boolean autoNext,long sourceEpoch,
                         long queueRevision,String socialJson,long socialRevision,
                         String primaryDisplayId,long deviceRevision,long stateGeneration,long stateSequence) {
            this.playing=playing;
            this.ended=ended;
            this.position=position;
            this.revision=revision;
            this.connected=connected;
            this.ready=ready;
            this.playingClients=playingClients;
            this.blocked=blocked;
            this.guestControls=guestControls;
            this.participantsJson=participantsJson;
            this.sourceJson=sourceJson;
            this.queueJson=queueJson;
            this.queueIndex=queueIndex;
            this.autoNext=autoNext;
            this.sourceEpoch=sourceEpoch;
            this.queueRevision=queueRevision;
            this.socialJson=socialJson;
            this.socialRevision=socialRevision;
            this.primaryDisplayId=primaryDisplayId;
            this.deviceRevision=deviceRevision;
            this.stateGeneration=stateGeneration;this.stateSequence=stateSequence;
            this.serverMillis=System.currentTimeMillis();
        }
        public String toJson() {
            return String.format(Locale.US,
                "{\"playing\":%s,\"ended\":%s,\"position\":%.3f,\"revision\":%d,\"connected\":%d,\"ready\":%d,\"playingClients\":%d,\"blocked\":%d,\"guestControls\":%s,\"participants\":%s,\"source\":%s,\"queue\":%s,\"queueIndex\":%d,\"autoNext\":%s,\"sourceEpoch\":%d,\"queueRevision\":%d,\"serverMillis\":%d,\"socialRevision\":%d,\"social\":%s,\"primaryDisplayId\":%s,\"deviceRevision\":%d,\"stateGeneration\":%d,\"stateSequence\":%d}",
                playing ? "true" : "false", ended ? "true" : "false", position, revision,
                connected, ready, playingClients, blocked, guestControls ? "true" : "false",
                participantsJson,sourceJson,queueJson,queueIndex,autoNext?"true":"false",
                sourceEpoch,queueRevision,serverMillis,socialRevision,socialJson,
                json(primaryDisplayId),deviceRevision,stateGeneration,stateSequence);
        }
    }
}
