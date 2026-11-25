import es.cinemazero.core.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Base64;

/** Real localhost HTTP tests for consent-gated room WebRTC signaling. */
public final class LiveSignalingHttpTest {
    private static int checks;
    private static void check(boolean ok,String label){checks++;if(!ok)throw new AssertionError(label);}
    private static final class Fake implements LiveSession {
        String offer="",ice="";int line=-1,closed=0,polls=0;String peer="";
        boolean rejectOffer=false;
        public String statusJson(){return "{\"active\":true,\"fps\":24,\"audio\":\"off\"}";}
        public void offer(String id,String sdp){peer=id;offer=sdp;if(rejectOffer)throw new IllegalStateException("simulated failure after allocation");}
        public String poll(String id){polls++;return "{\"active\":true,\"answer\":\"\",\"candidates\":[]}";}
        public void candidate(String id,String mid,int line,String value){peer=id;this.line=line;ice=value;}
        public void leave(String id){closed++;}
    }
    private static HttpURLConnection get(String url,String cookie)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(3000);c.setReadTimeout(4000);
        if(cookie!=null)c.setRequestProperty("Cookie",cookie);
        return c;
    }
    private static HttpURLConnection post(String url,String cookie,String body,boolean originValid)throws Exception{
        HttpURLConnection c=get(url,cookie);c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("X-Cinema-Control","1");
        c.setRequestProperty("Origin",originValid?url.substring(0,url.indexOf("/",8)):"http://evil.invalid");
        c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
        c.setFixedLengthStreamingMode(bytes.length);
        try(OutputStream o=c.getOutputStream()){o.write(bytes);}
        return c;
    }
    public static void main(String[] args)throws Exception{
        // Virtual time proves exact retry boundaries without sleeping or Android.
        java.util.concurrent.atomic.AtomicLong clock=new java.util.concurrent.atomic.AtomicLong(0);
        java.util.concurrent.atomic.AtomicInteger calls=new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicBoolean failing=new java.util.concurrent.atomic.AtomicBoolean(true);
        RoomHttpServer.LiveStatusBackoff breaker=new RoomHttpServer.LiveStatusBackoff(clock::get);
        LiveSession unstable=new LiveSession(){
            public String statusJson(){
                calls.incrementAndGet();
                if(failing.get())throw new IllegalStateException("injected fault");
                return "{\"active\":true}";
            }
            public void offer(String id,String sdp){}
            public String poll(String id){return "{}";}
            public void candidate(String id,String mid,int line,String sdp){}
            public void leave(String id){}
        };
        long[] delays={500_000_000L,1_000_000_000L,2_000_000_000L,
            4_000_000_000L,8_000_000_000L,16_000_000_000L,16_000_000_000L};
        for(long delay:delays){
            int before=calls.get();
            try{breaker.read(unstable);throw new AssertionError("fault not propagated");}
            catch(IllegalStateException expected){}
            check(calls.get()==before+1,"exactly one probe after retry deadline");
            for(int burst=0;burst<1000;burst++){
                try{breaker.read(unstable);throw new AssertionError("open circuit accepted");}
                catch(IllegalStateException expected){}
            }
            check(calls.get()==before+1,"1000 status requests cannot amplify failure");
            clock.addAndGet(delay-1);
            try{breaker.read(unstable);throw new AssertionError("premature retry");}
            catch(IllegalStateException expected){}
            check(calls.get()==before+1,"no retry one nanosecond before deadline");
            clock.incrementAndGet();
        }
        failing.set(false);
        check(breaker.read(unstable).contains("true"),"healthy probe closes circuit");
        int before=calls.get();
        breaker.read(unstable);
        check(calls.get()==before+1,"healthy operation no longer delayed");
        failing.set(true);
        try{breaker.read(unstable);throw new AssertionError("fault not propagated");}
        catch(IllegalStateException expected){}
        breaker.reset();failing.set(false);
        check(breaker.read(unstable).contains("true"),"new LIVE generation does not inherit previous cooldown");

        Path movie=Files.createTempFile("cinema-live-", ".mp4");
        Files.write(movie,new byte[]{1,2,3,4});
        try{
            SharedRoom room=new SharedRoom("LIVE",movie.toFile(),null);
            try(RoomHttpServer server=new RoomHttpServer(room,0,"test")){
                server.start();
                String url="http://127.0.0.1:"+server.port()+"/api/live/"+room.token;
                String cookie="cz_session="+room.access.join(room.access.pin,"127.0.0.1");
                // Refreshing the same PC tab must preserve the original session
                // so presence/client IDs cannot become bound to an obsolete cookie.
                String joinUrl="http://127.0.0.1:"+server.port()+"/api/join/"+room.token;
                HttpURLConnection refresh=post(joinUrl,cookie,"code="+room.access.pin,true);
                check(refresh.getResponseCode()==200,"refresh PIN accepted");
                String setCookie=refresh.getHeaderField("Set-Cookie");
                check(setCookie!=null&&setCookie.startsWith(cookie+";"),
                    "PC page refresh reuses the active participant session");
                refresh.disconnect();
                HttpURLConnection unauthorized=get(url,null);
                check(unauthorized.getResponseCode()==401,"PIN required for live status");
                unauthorized.disconnect();
                HttpURLConnection none=get(url,cookie);
                check(none.getResponseCode()==200,"status available to authorized rooms");
                check(new String(none.getInputStream().readAllBytes(),StandardCharsets.UTF_8).contains("\"active\":false"),
                      "screen never activates without Android projection consent");
                none.disconnect();
                Fake fake=new Fake();server.setLiveSession(fake);
                HttpURLConnection active=get(url,cookie);
                check(new String(active.getInputStream().readAllBytes(),StandardCharsets.UTF_8).contains("\"fps\":24"),
                      "authorized status from native live bridge");
                active.disconnect();
                String id="viewer123456789012345";
                String offer=Base64.getEncoder().encodeToString("v=0\r\nm=video 9 UDP/TLS/RTP/SAVPF 96".getBytes(StandardCharsets.UTF_8));
                String send="action=offer&id="+id+"&data="+URLEncoder.encode(offer,"UTF-8");
                // HttpURLConnection may omit Origin: use a real socket to test CSRF.
                try(Socket evil=new Socket("127.0.0.1",server.port())){
                    evil.setSoTimeout(3500);
                    byte[] bytes=send.getBytes(StandardCharsets.UTF_8);
                    String request="POST /api/live/"+room.token+" HTTP/1.1\r\n"+
                        "Host: 127.0.0.1:"+server.port()+"\r\n"+
                        "Origin: http://evil.invalid\r\n"+
                        "Cookie: "+cookie+"\r\n"+
                        "X-Cinema-Control: 1\r\n"+
                        "Content-Length: "+bytes.length+"\r\n"+
                        "Connection: close\r\n\r\n"+send;
                    evil.getOutputStream().write(request.getBytes(StandardCharsets.UTF_8));
                    String first=new BufferedReader(new InputStreamReader(
                        evil.getInputStream(),StandardCharsets.UTF_8)).readLine();
                    check(first!=null&&first.startsWith("HTTP/1.1 403"),
                        "foreign origin cannot send offer");
                }
                HttpURLConnection invalid=post(url,cookie,"action=offer&id=short&data="+offer,true);
                check(invalid.getResponseCode()==400,"short guessed viewer id rejected");invalid.disconnect();
                HttpURLConnection valid=post(url,cookie,send,true);
                check(valid.getResponseCode()==200,"valid offer accepted");
                check(fake.offer.contains("m=video"),"unencoded SDP reaches Android bridge");valid.disconnect();
                HttpURLConnection poll=get(url+"?op=poll&id="+id,cookie);
                check(poll.getResponseCode()==200,"authenticated answer polling");
                check(new String(poll.getInputStream().readAllBytes(),StandardCharsets.UTF_8).contains("\"candidates\""),
                      "poll returns bounded ICE queue");poll.disconnect();
                int pollsBeforeHead=fake.polls;
                HttpURLConnection headPoll=get(url+"?op=poll&id="+id,cookie);
                headPoll.setRequestMethod("HEAD");
                check(headPoll.getResponseCode()==405,"HEAD cannot drain pending ICE candidates");
                headPoll.disconnect();
                check(fake.polls==pollsBeforeHead,"HEAD never invokes destructive poll");
                String otherCookie="cz_session="+room.access.join(room.access.pin,"127.0.0.2");
                HttpURLConnection snoop=get(url+"?op=poll&id="+id,otherCookie);
                check(snoop.getResponseCode()==403,"another PIN session cannot read WebRTC answers");
                snoop.disconnect();
                HttpURLConnection takeover=post(url,otherCookie,send,true);
                check(takeover.getResponseCode()==403,"a foreign guest cannot seize an existing peer ID");
                takeover.disconnect();
                String ice=Base64.getEncoder().encodeToString("candidate:1 1 UDP 123 192.168.1.2 9999 typ host".getBytes(StandardCharsets.UTF_8));
                HttpURLConnection foreignIce=post(url,otherCookie,"action=ice&id="+id+"&line=0&mid=0&data="+
                    URLEncoder.encode(ice,"UTF-8"),true);
                check(foreignIce.getResponseCode()==403,"a foreign guest cannot inject ICE candidates");
                foreignIce.disconnect();
                HttpURLConnection foreignLeave=post(url,otherCookie,"action=leave&id="+id,true);
                check(foreignLeave.getResponseCode()==403&&fake.closed==0,
                    "a foreign guest cannot disconnect another viewer");
                foreignLeave.disconnect();
                HttpURLConnection trickle=post(url,cookie,"action=ice&id="+id+"&line=0&mid=0&data="+
                    URLEncoder.encode(ice,"UTF-8"),true);
                check(trickle.getResponseCode()==200,"ICE candidate accepted");trickle.disconnect();
                check(fake.ice.startsWith("candidate:")&&fake.line==0,"ICE forwarded unchanged");
                HttpURLConnection leave=post(url,cookie,"action=leave&id="+id,true);
                check(leave.getResponseCode()==200&&fake.closed==1,"viewer may leave without host stopping");
                leave.disconnect();
                // Chrome may kill the old tab before its keepalive "leave" reaches
                // the server. The next SDP offer must reclaim only the viewer
                // belonging to that same authenticated PIN session.
                String prior="viewerRefresh1234567890";
                String next="viewerRefresh2234567890";
                HttpURLConnection orphan=post(url,cookie,
                    "action=offer&id="+prior+"&data="+URLEncoder.encode(offer,"UTF-8"),true);
                check(orphan.getResponseCode()==200,"first browser tab joined LIVE");
                orphan.disconnect();
                int beforeReclaim=fake.closed;
                HttpURLConnection recovered=post(url,cookie,
                    "action=offer&id="+next+"&previous="+prior+"&data="+
                    URLEncoder.encode(offer,"UTF-8"),true);
                check(recovered.getResponseCode()==200,
                    "refresh can rejoin with previous tab's viewer ID");
                recovered.disconnect();
                check(fake.closed==beforeReclaim+1,
                    "refresh released stale peer without stopping projection");
                boolean priorAllowed=true;
                try{room.access.requireLivePeer(cookie,prior);}
                catch(SecurityException expected){priorAllowed=false;}
                check(!priorAllowed,"old refreshed receiver cannot keep signaling");
                room.access.requireLivePeer(cookie,next);
                HttpURLConnection departed=post(url,cookie,
                    "action=leave&id="+next,true);
                check(departed.getResponseCode()==200,
                    "reconnected receiver may leave normally");
                departed.disconnect();
                // A correctly delivered old leave is also safe: stale IDs
                // are ignored instead of causing a permanent 403 on reload.
                String nextAfterLeave="viewerRefresh3234567890";
                HttpURLConnection afterPriorGone=post(url,cookie,
                    "action=offer&id="+nextAfterLeave+"&previous="+next+"&data="+
                    URLEncoder.encode(offer,"UTF-8"),true);
                check(afterPriorGone.getResponseCode()==200,
                    "a stale already-released previous ID must not break refresh");
                afterPriorGone.disconnect();
                HttpURLConnection cleanup=post(url,cookie,
                    "action=leave&id="+nextAfterLeave,true);
                check(cleanup.getResponseCode()==200,"cleanup after stale previous accepted");
                cleanup.disconnect();
                // Invalid SDP cannot consume a permanent receiver slot.
                String malformed="viewerMalformed123456";
                HttpURLConnection broken=post(url,cookie,
                    "action=offer&id="+malformed+"&data=Zm9v",true);
                check(broken.getResponseCode()==400,"invalid offer rejected");broken.disconnect();
                boolean malformedRetained=false;
                try{room.access.requireLivePeer(cookie,malformed);malformedRetained=true;}
                catch(SecurityException expected){}
                check(!malformedRetained,"rejected offer frees its authorization binding");
                // A host can disappear while an offer exists. Restart must not
                // retain its old LIVE receiver identity or exhaust peer slots.
                String stale="viewerRestart12345678";
                HttpURLConnection pending=post(url,cookie,
                    "action=offer&id="+stale+"&data="+URLEncoder.encode(offer,"UTF-8"),true);
                check(pending.getResponseCode()==200,"pre-stop viewer admitted");pending.disconnect();
                server.setLiveSession(null);
                boolean stoppedPeerStillBound=false;
                try{room.access.requireLivePeer(cookie,stale);stoppedPeerStillBound=true;}
                catch(SecurityException expected){}
                check(!stoppedPeerStillBound,"host projection stop clears stale LIVE peer bindings");
                Fake restarted=new Fake();server.setLiveSession(restarted);
                HttpURLConnection resumed=post(url,cookie,
                    "action=offer&id="+stale+"&data="+URLEncoder.encode(offer,"UTF-8"),true);
                check(resumed.getResponseCode()==200,"same guest can reenter after host restart");
                resumed.disconnect();
                HttpURLConnection freshLeave=post(url,cookie,"action=leave&id="+stale,true);
                check(freshLeave.getResponseCode()==200&&restarted.closed==1,
                    "rejoined viewer cleans up immediately");
                freshLeave.disconnect();
                // Four stale peers sharing this PIN must not lock out their owner.
                String oldestViewer="viewerCycle1234560000";
                for(int index=0;index<4;index++){
                    String viewer="viewerCycle123456000"+index;
                    HttpURLConnection created=post(url,cookie,
                        "action=offer&id="+viewer+"&data="+URLEncoder.encode(offer,"UTF-8"),true);
                    check(created.getResponseCode()==200,"cycle peer "+index+" admitted");
                    created.disconnect();
                }
                HttpURLConnection invalidAtLimit=post(url,cookie,
                    "action=offer&id=viewerBroken1234567&data=Zm9v",true);
                check(invalidAtLimit.getResponseCode()==400,
                    "bad SDP cannot consume or displace an existing viewer");
                invalidAtLimit.disconnect();
                room.access.requireLivePeer(cookie,oldestViewer);
                HttpURLConnection replacement=post(url,cookie,
                    "action=offer&id=viewerFresh12345678&data="+URLEncoder.encode(offer,"UTF-8"),true);
                check(replacement.getResponseCode()==200,"fifth same-session receiver recycles oldest");
                replacement.disconnect();
                check(restarted.closed==2,"oldest RTC peer freed at capacity");
                boolean oldestStillAuthorized=false;
                try{room.access.requireLivePeer(cookie,oldestViewer);oldestStillAuthorized=true;}
                catch(SecurityException expected){}
                check(!oldestStillAuthorized,"recycled old peer cannot signal again");
                server.setLiveSession(null);
                // Stopping screen capture MUST NOT destroy the original room,
                // public URL or authenticated PC guest session.
                HttpURLConnection roomAfterLiveStop=get(
                    "http://127.0.0.1:"+server.port()+"/room/"+room.token,cookie);
                check(roomAfterLiveStop.getResponseCode()==200,
                    "stop LIVE preserves room URL and leaves PC refresh possible");
                roomAfterLiveStop.disconnect();
                HttpURLConnection guestAfterStop=get(url,cookie);
                check(guestAfterStop.getResponseCode()==200,
                    "same PIN cookie survives without an active MediaProjection");
                guestAfterStop.disconnect();
                HttpURLConnection after=get(url,cookie);
                check(new String(after.getInputStream().readAllBytes(),StandardCharsets.UTF_8).contains("\"active\":false"),
                      "projection revocation hides LIVE");
                after.disconnect();
                // Direct non-null host replacement is a separate generation, even
                // when stop and restart are coalesced by Android lifecycle events.
                Fake generationA=new Fake();server.setLiveSession(generationA);
                HttpURLConnection oldGeneration=post(url,cookie,send,true);
                check(oldGeneration.getResponseCode()==200,"old generation admitted");oldGeneration.disconnect();
                Fake generationB=new Fake();server.setLiveSession(generationB);
                HttpURLConnection stalePoll=get(url+"?op=poll&id="+id,cookie);
                check(stalePoll.getResponseCode()==403&&generationB.polls==0,
                    "old authorization cannot poll replacement generation");stalePoll.disconnect();
                generationB.rejectOffer=true;
                HttpURLConnection failedOffer=post(url,cookie,send,true);
                check(failedOffer.getResponseCode()==409&&generationB.closed==1,
                    "failed native allocation releases peer and reports conflict");failedOffer.disconnect();
                HttpURLConnection failedPoll=get(url+"?op=poll&id="+id,cookie);
                check(failedPoll.getResponseCode()==403,"failed allocation cannot retain binding");failedPoll.disconnect();
                generationB.rejectOffer=false;
                HttpURLConnection retried=post(url,cookie,send,true);
                check(retried.getResponseCode()==200,"receiver can retry after partial allocation failure");retried.disconnect();
                server.setLiveSession(null);
                // Native failure is converted to a bounded HTTP response; room
                // playback remains independently accessible.
                server.setLiveSession(new LiveSession(){
                    public String statusJson(){throw new IllegalStateException("simulated native fault");}
                    public void offer(String id,String sdp){}
                    public String poll(String id){return "{}";}
                    public void candidate(String id,String mid,int line,String sdp){}
                    public void leave(String id){}
                });
                HttpURLConnection failedStatus=get(url,cookie);
                check(failedStatus.getResponseCode()==503,"native status exception becomes temporary failure");
                failedStatus.disconnect();
                HttpURLConnection independent=get("http://127.0.0.1:"+server.port()+"/api/state/"+room.token,cookie);
                check(independent.getResponseCode()==200,"native fault never disables playback state");
                independent.disconnect();
                server.setLiveSession(null);
                // Deterministic bulkhead saturation: hold native status while
                // three signaling requests occupy their lane, leaving room controls free.
                java.util.concurrent.CountDownLatch entered=new java.util.concurrent.CountDownLatch(1);
                java.util.concurrent.CountDownLatch release=new java.util.concurrent.CountDownLatch(1);
                server.setLiveSession(new LiveSession(){
                    public String statusJson(){
                        entered.countDown();
                        try{if(!release.await(8,java.util.concurrent.TimeUnit.SECONDS))
                            throw new IllegalStateException("test timeout");}
                        catch(InterruptedException stop){Thread.currentThread().interrupt();throw new IllegalStateException(stop);}
                        return "{\"active\":true}";
                    }
                    public void offer(String id,String sdp){}
                    public String poll(String id){return "{}";}
                    public void candidate(String id,String mid,int line,String sdp){}
                    public void leave(String id){}
                });
                java.lang.reflect.Field laneField=RoomHttpServer.class.getDeclaredField("liveSlots");
                laneField.setAccessible(true);
                java.util.concurrent.Semaphore lane=(java.util.concurrent.Semaphore)laneField.get(server);
                java.util.concurrent.ExecutorService workers=java.util.concurrent.Executors.newFixedThreadPool(3);
                java.util.List<java.util.concurrent.Future<Integer>> requests=new java.util.ArrayList<>();
                try{
                    for(int n=0;n<3;n++)requests.add(workers.submit(()->{
                        HttpURLConnection c=get(url,cookie);c.setReadTimeout(10000);
                        try{return c.getResponseCode();}finally{c.disconnect();}
                    }));
                    check(entered.await(2,java.util.concurrent.TimeUnit.SECONDS),"native status entered");
                    long deadline=System.nanoTime()+2_000_000_000L;
                    while(lane.availablePermits()!=0&&System.nanoTime()<deadline)Thread.sleep(5);
                    check(lane.availablePermits()==0,"three LIVE slots occupied");
                    HttpURLConnection overloaded=get(url,cookie);
                    check(overloaded.getResponseCode()==503,"overflow fails immediately instead of blocking");
                    check("1".equals(overloaded.getHeaderField("Retry-After")),"bounded retry hint present");
                    overloaded.disconnect();
                    HttpURLConnection stateProbe=get("http://127.0.0.1:"+server.port()+"/api/state/"+room.token,cookie);
                    check(stateProbe.getResponseCode()==200,"room state remains accessible during native stall");
                    stateProbe.disconnect();
                }finally{
                    release.countDown();
                    workers.shutdown();
                    if(!workers.awaitTermination(10,java.util.concurrent.TimeUnit.SECONDS))workers.shutdownNow();
                }
                for(java.util.concurrent.Future<Integer> request:requests)
                    check(request.get()==200,"admitted requests recover after native release");
                long releasedDeadline=System.nanoTime()+2_000_000_000L;
                while(lane.availablePermits()!=3&&System.nanoTime()<releasedDeadline)Thread.sleep(5);
                check(lane.availablePermits()==3,"all LIVE permits returned");
                server.setLiveSession(null);

                // Stopping capture must not wait for a blocked native status call.
                java.util.concurrent.CountDownLatch detachEntered=new java.util.concurrent.CountDownLatch(1);
                java.util.concurrent.CountDownLatch detachRelease=new java.util.concurrent.CountDownLatch(1);
                server.setLiveSession(new LiveSession(){
                    public String statusJson(){
                        detachEntered.countDown();
                        try{
                            if(!detachRelease.await(12,java.util.concurrent.TimeUnit.SECONDS))
                                throw new IllegalStateException("test timeout");
                        }catch(InterruptedException stop){
                            Thread.currentThread().interrupt();throw new IllegalStateException(stop);
                        }
                        return "{\"active\":true}";
                    }
                    public void offer(String id,String sdp){}
                    public String poll(String id){return "{}";}
                    public void candidate(String id,String mid,int line,String sdp){}
                    public void leave(String id){}
                });
                java.util.concurrent.ExecutorService detachWorkers=java.util.concurrent.Executors.newFixedThreadPool(2);
                try{
                    java.util.concurrent.Future<Integer> obsolete=detachWorkers.submit(()->{
                        HttpURLConnection c=get(url,cookie);c.setReadTimeout(12000);
                        try{return c.getResponseCode();}finally{c.disconnect();}
                    });
                    check(detachEntered.await(3,java.util.concurrent.TimeUnit.SECONDS),"native status entered before detach");
                    detachWorkers.submit(()->server.setLiveSession(null)).get(2,java.util.concurrent.TimeUnit.SECONDS);
                    check(detachRelease.getCount()==1,"detach does not wait for native call");
                    HttpURLConnection duringDetach=get("http://127.0.0.1:"+server.port()+"/api/state/"+room.token,cookie);
                    try{check(duringDetach.getResponseCode()==200,"room remains usable during detach");}
                    finally{duringDetach.disconnect();}
                    detachRelease.countDown();
                    check(obsolete.get(5,java.util.concurrent.TimeUnit.SECONDS)==409,"obsolete LIVE response rejected");
                    HttpURLConnection detached=get(url,cookie);
                    try{check(detached.getResponseCode()==200&&new String(detached.getInputStream().readAllBytes(),StandardCharsets.UTF_8)
                        .contains("\"active\":false"),"capture stays detached");}
                    finally{detached.disconnect();}
                }finally{
                    detachRelease.countDown();detachWorkers.shutdownNow();
                }

                // A native call that ignores interruption must not prevent the
                // HTTP listener and all sockets from closing independently.
                java.util.concurrent.CountDownLatch nativeEntered=new java.util.concurrent.CountDownLatch(1);
                java.util.concurrent.CountDownLatch nativeRelease=new java.util.concurrent.CountDownLatch(1);
                server.setLiveSession(new LiveSession(){
                    public String statusJson(){
                        nativeEntered.countDown();
                        boolean interrupted=false;
                        try{
                            long until=System.nanoTime()+8_000_000_000L;
                            while(System.nanoTime()<until){
                                try{if(nativeRelease.await(100,java.util.concurrent.TimeUnit.MILLISECONDS))break;}
                                catch(InterruptedException stop){interrupted=true;}
                            }
                            return "{\"active\":true}";
                        }finally{if(interrupted)Thread.currentThread().interrupt();}
                    }
                    public void offer(String id,String sdp){}
                    public String poll(String id){return "{}";}
                    public void candidate(String id,String mid,int line,String sdp){}
                    public void leave(String id){}
                });
                java.util.concurrent.ExecutorService shutdownWorkers=java.util.concurrent.Executors.newFixedThreadPool(2);
                try{
                    shutdownWorkers.submit(()->{
                        HttpURLConnection c=get(url,cookie);
                        try{c.getResponseCode();}catch(IOException expected){}finally{c.disconnect();}
                        return null;
                    });
                    check(nativeEntered.await(2,java.util.concurrent.TimeUnit.SECONDS),"native stall entered before close");
                    java.util.concurrent.Future<?> close=shutdownWorkers.submit(server::close);
                    close.get(2,java.util.concurrent.TimeUnit.SECONDS);
                    check(!server.isServing(),"server shutdown does not wait for native stall");
                    check(nativeRelease.getCount()==1,"server closed before native operation resumed");
                }finally{
                    nativeRelease.countDown();
                    shutdownWorkers.shutdownNow();
                }
            }
        }finally{Files.deleteIfExists(movie);}
        System.out.println("PASS LiveSignalingHttpTest: "+checks+" checks");
    }
}