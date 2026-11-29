package es.cinemazero.core;

import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import static es.cinemazero.core.RoomHttpProtocol.*;

/** Authenticated room commands. The server owns route matching and the initial session gate;
 * each mutating handler retains its original origin, owner and in-lock authorization checks. */
final class RoomHttpControls {
    private final SharedRoom room;
    private final CastTickets castTickets;
    RoomHttpControls(SharedRoom room,CastTickets castTickets){
        this.room=Objects.requireNonNull(room);this.castTickets=Objects.requireNonNull(castTickets);
    }

    void queue(InputStream input,Map<String,String> headers,OutputStream output)throws IOException {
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
    }

    void cast(InputStream input,Map<String,String> headers,OutputStream output)throws IOException {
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
    }

    void display(InputStream input,Map<String,String> headers,OutputStream output)throws IOException {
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
    }

    void social(InputStream input,Map<String,String> headers,OutputStream output)throws IOException {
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
    }

    void permissions(InputStream input,Map<String,String> headers,OutputStream output)throws IOException {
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
    }

    void diagnostics(OutputStream output,Map<String,String> headers,boolean head)throws IOException {
        if(!room.access.isOwner(headers.get("x-cinema-owner"))){
            respondBytes(output,403,"Forbidden","text/plain",new byte[0],head);return;
        }
        respondBytes(output,200,"OK","application/json; charset=utf-8",
            room.diagnostics.toJson().getBytes(StandardCharsets.UTF_8),head);
    }

    void state(OutputStream output,Map<String,String> headers,boolean head)throws IOException {
        respondBytes(output, 200, "OK", "application/json; charset=utf-8",
            room.snapshot().toJson().getBytes(StandardCharsets.UTF_8), head);
    }

    void presence(InputStream input,Map<String,String> headers,OutputStream output)throws IOException {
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
    }

    void control(InputStream input,Map<String,String> headers,OutputStream output)throws IOException {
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
    }

}
