import es.cinemazero.core.RoomQueue;
import es.cinemazero.core.SharedRoom;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/** Pure-JDK queue concurrency, ordering and terminal-state regression suite. */
public final class RoomQueueTest {
    private static int checks=0;
    private static void eq(boolean ok,String what){checks++;if(!ok)throw new AssertionError(what);}
    private static void rejected(Runnable operation,String description){
        boolean failed=false;
        try{operation.run();}catch(IllegalArgumentException expected){failed=true;}
        eq(failed,description);
    }
    public static void main(String[] args)throws Exception{
        Path path=Files.createTempFile("cinema-queue-", ".mp4");
        try{
            Files.write(path,new byte[]{0,1,2,3,4});
            SharedRoom room=new SharedRoom("Cine de prueba",path.toFile(),null);
            eq(room.queue.size()==1,"one initial video");
            eq(room.queue.current().file.equals(path.toFile()),"initial local video remains current");
            long first=room.queue.current().id;
            String initialJson=room.queue.toJson();
            for(int i=0;i<1000;i++)eq(room.queue.toJson()==initialJson,"unchanged queue JSON reused");
            long youtube=room.queue.add("Short test",
                "https://www.youtube.com/shorts/M7lc1UVf-VE");
            long mp4=room.queue.add("Siguiente",
                "https://cdn.example.com/sample.mp4?token=123");
            long hls=room.queue.add("HLS de prueba",
                "https://cdn.example.com/master.m3u8");
            eq(room.queue.size()==4,"four tracks");
            eq(room.queue.toJson()!=initialJson,"adding items invalidates queue JSON");
            String beforeMove=room.queue.toJson();
            eq(room.queue.current().id==first,"adding a video never changes the current item");
            eq(room.queue.move(hls,-1),"host moves HLS up");
            eq(room.queue.toJson()!=beforeMove,"reorder invalidates queue JSON");
            eq(room.queue.move(hls,-1),"host moves HLS to 2nd place");
            eq(room.queue.current().id==first,"reorder does not restart playing source");
            eq(room.queue.index()==0,"reorder tracks the current item");
            eq(room.queue.toJson().contains("\"format\":\"hls\""),"queue JSON knows HLS");
            eq(room.queue.current().sourceJson().contains("\"format\":\"mp4\""),"source JSON has active format");
            rejected(()->room.queue.add("Bad","https://example.com/page.html"),
                "unknown web page isn't treated as a direct movie");
            rejected(()->room.queue.add("Bad","http://example.com/video.mp4"),
                "only https video sources");
            rejected(()->room.queue.add("Bad","https://127.0.0.1/movie.mkv"),
                "early SSRF guard rejects loopback destinations");
            es.cinemazero.core.RoomQueue expanded=
                new es.cinemazero.core.RoomQueue("Test NEXUS",path.toFile(),null);
            expanded.add("Matroska","https://cdn.example.com/movie.mkv");
            expanded.add("MPEG-TS","https://cdn.example.com/stream.ts");
            expanded.add("DASH VOD","https://cdn.example.com/master.mpd");
            eq(expanded.toJson().contains("\"format\":\"mkv\""),"queue represents MKV");
            eq(expanded.toJson().contains("\"format\":\"ts\""),"queue represents MPEG-TS");
            eq(expanded.toJson().contains("\"format\":\"dash\""),"queue represents DASH VOD");
            SharedRoom.Snapshot before=room.command("play",0);
            SharedRoom.Snapshot next=room.command("end",10,before.revision);
            eq(next.playing&&!next.ended,"next video automatically starts shared clock");
            eq(next.queueIndex==1,"advanced to second queue entry");
            eq(next.sourceEpoch==2,"source epoch changes once");
            eq(next.position>=0&&next.position<1,"second video starts at 00:00");
            eq(next.sourceJson.contains("\"format\":\"hls\""),"second video is HLS");
            eq(room.command("end",10,before.revision).sourceEpoch==2,
                "late END after auto-next cannot skip a second video");
            long oldId=room.currentSource().id;
            SharedRoom.Snapshot moved=room.queueCommand("next",null,null,0);
            eq(moved.sourceEpoch==3,"manual next increments source epoch");
            eq(moved.sourceJson.contains("\"id\":"+youtube),"manual next selects YouTube");
            eq(moved.playing&&!moved.ended,"manual next starts playback");
            eq(room.queue.current().id==youtube,"current playlist track is YouTube");
            room.queueCommand("auto-off",null,null,0);
            eq(!room.queue.autoNext(),"host can disable auto-next");
            SharedRoom.Snapshot beforeTerminal=room.snapshot();
            SharedRoom.Snapshot terminal=room.command("end",20,beforeTerminal.revision);
            eq(terminal.ended&&!terminal.playing,"auto-off prevents next on ENDED");
            eq(terminal.sourceEpoch==3,"ending does not switch source");
            eq(room.command("end",20,beforeTerminal.revision).revision==terminal.revision,
                "repeated end is idempotent");
            eq(room.command("play",0).ended,"old play cannot restart ended media");
            SharedRoom.Snapshot replay=room.command("replay",0);
            eq(replay.playing&&!replay.ended,"manual replay restores playback");
            eq(replay.position<1,"manual replay starts at zero");
            room.queueCommand("auto-on",null,null,0);
            eq(room.queue.autoNext(),"host can restore auto-next");
            SharedRoom.Snapshot last=room.command("end",20,room.snapshot().revision);
            eq(last.queueIndex==3,"autoplay moves to final entry");
            SharedRoom.Snapshot endedLast=room.command("end",20,last.revision);
            eq(endedLast.ended&&!endedLast.playing,"last video stops instead of looping first");
            eq(endedLast.queueIndex==3,"last video never wraps to index 0");
            eq(room.queue.remove(youtube)==false,"removing non-playing item does not switch source");
            eq(room.queue.current().id==mp4,"the final reordered entry is MP4");
            eq(room.queue.size()==3,"one item removed");
            eq(room.queue.remove(mp4),"removing active item selects remaining track");
            eq(room.queue.size()==2,"active removal maintains valid queue");
            eq(room.queue.index()<room.queue.size(),"active index remains valid");
            rejected(()->room.queue.move(first,0),"cannot reorder by zero steps");
            rejected(()->room.queue.remove(90000),"unknown ID cannot remove");
            eq(room.queue.toJson().contains("\"current\":true"),"serialized queue marks current");
            // Twelve simultaneous END reports for one finished source must
            // advance exactly once, not skip the next title or wrap the queue.
            SharedRoom simultaneous=new SharedRoom("Concurrent",path.toFile(),null);
            simultaneous.queueCommand("add","https://www.youtube.com/watch?v=M7lc1UVf-VE","Second",0);
            simultaneous.queueCommand("add","https://cdn.example.com/third.mp4","Third",0);
            long expected=simultaneous.command("play",0).revision;
            java.util.concurrent.CountDownLatch go=new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.atomic.AtomicReference<Throwable> error=
                new java.util.concurrent.atomic.AtomicReference<>();
            Thread[] workers=new Thread[12];
            for(int i=0;i<workers.length;i++){
                workers[i]=new Thread(()->{
                    try{
                        if(!go.await(5,java.util.concurrent.TimeUnit.SECONDS))
                            throw new AssertionError("start barrier timeout");
                        simultaneous.command("end",10,expected);
                    }catch(Throwable failure){error.compareAndSet(null,failure);}
                });
                workers[i].start();
            }
            go.countDown();
            for(Thread worker:workers){
                worker.join(5000);
                eq(!worker.isAlive(),"concurrent END worker terminated");
            }
            if(error.get()!=null)throw new AssertionError("concurrent END failed",error.get());
            eq(simultaneous.snapshot().sourceEpoch==2,"concurrent END advances source exactly once");
            eq(simultaneous.queue.index()==1,"concurrent END does not skip second video");
            eq(simultaneous.snapshot().playing,"second video continues after simultaneous END");
            SharedRoom retry=new SharedRoom("Retry",path.toFile(),null);
            long initialRevision=retry.snapshot().revision;
            eq(retry.queueCommand("previous",null,null,0).revision==initialRevision,
                "boundary previous must not invalidate playback revision");
            eq(retry.queueCommand("auto-on",null,null,0).revision==initialRevision,
                "unchanged queue preference must not invalidate playback revision");
            rejected(()->retry.queueCommand(null,null,null,0),"missing queue action rejected");
            retry.command("play",0);
            String playId="retry_play_0000001";
            retry.command("play",0,-1,playId);
            retry.command("pause",0);
            eq(!retry.command("play",0,-1,playId).playing,
                "retry of a previously redundant play cannot restart playback");
            String pauseId="retry_pause_000001";
            retry.command("pause",0,-1,pauseId);
            retry.command("play",0);
            eq(retry.command("pause",0,-1,pauseId).playing,
                "retry of a previously redundant pause cannot stop playback");
            String cookie="cz_session="+retry.access.join(retry.access.pin,"127.0.0.1");
            retry.setGuestControls(true,true);
            eq(!retry.authorizedCommand(false,cookie,"pause",0,-1,null).playing,
                "authenticated guest can control when enabled");
            retry.setGuestControls(false,true);
            try{
                retry.authorizedCommand(false,cookie,"play",0,-1,null);
                throw new AssertionError("revoked guest control accepted");
            }catch(SecurityException expectedDenied){checks++;}
            retry.setGuestControls(true,true);
            try{
                retry.authorizedCommand(false,"cz_session=invalid","play",0,-1,null);
                throw new AssertionError("invalid guest cookie accepted");
            }catch(SecurityException expectedDenied){checks++;}
            eq(retry.authorizedCommand(true,null,"play",0,-1,null).playing,
                "owner playback remains permitted");
            // Independent model of playback and queue transitions, with delayed END
            // and repeated no-op commands. Fixed seed makes failures reproducible.
            SharedRoom modelRoom=new SharedRoom("Model",path.toFile(),null);
            modelRoom.queueCommand("add","https://cdn.example.com/two.mp4","Two",0);
            modelRoom.queueCommand("add","https://cdn.example.com/three.mp4","Three",0);
            int modelIndex=0;
            long modelEpoch=1,modelRevision=2;
            boolean modelPlaying=false,modelEnded=false,modelAuto=true;
            java.util.Random random=new java.util.Random(0xC1E3A);
            String[] actions={"play","pause","seek","replay","end","stale-end",
                "next","previous","auto-on","auto-off"};
            for(int step=0;step<12000;step++){
                String action=actions[random.nextInt(actions.length)];
                SharedRoom.Snapshot state;
                boolean changed=false;
                switch(action){
                    case "next":
                    case "previous":
                        int target=modelIndex+("next".equals(action)?1:-1);
                        if(target>=0&&target<3){
                            modelIndex=target;modelEpoch++;modelPlaying=true;modelEnded=false;changed=true;
                        }
                        state=modelRoom.queueCommand(action,null,null,0);break;
                    case "auto-on":
                    case "auto-off":
                        boolean enabled="auto-on".equals(action);
                        changed=modelAuto!=enabled;modelAuto=enabled;
                        state=modelRoom.queueCommand(action,null,null,0);break;
                    case "play":
                        if(!modelEnded&&!modelPlaying){modelPlaying=true;changed=true;}
                        state=modelRoom.command(action,0);break;
                    case "pause":
                        if(!modelEnded&&modelPlaying){modelPlaying=false;changed=true;}
                        state=modelRoom.command(action,0);break;
                    case "seek":
                        modelEnded=false;changed=true;
                        state=modelRoom.command(action,random.nextInt(10000));break;
                    case "replay":
                        modelEnded=false;modelPlaying=true;changed=true;
                        state=modelRoom.command(action,0);break;
                    case "end":
                        if(!modelEnded){
                            changed=true;
                            if(modelAuto&&modelIndex<2){
                                modelIndex++;modelEpoch++;modelPlaying=true;modelEnded=false;
                            }else{modelPlaying=false;modelEnded=true;}
                        }
                        state=modelRoom.command("end",100,modelRevision);break;
                    default:
                        state=modelRoom.command("end",100,modelRevision-1);break;
                }
                if(changed)modelRevision++;
                String trace="seed C1E3A step "+step+" "+action;
                eq(state.queueIndex==modelIndex,trace+" queue position");
                eq(state.sourceEpoch==modelEpoch,trace+" source epoch");
                eq(state.revision==modelRevision,trace+" revision");
                eq(state.playing==modelPlaying,trace+" playing");
                eq(state.ended==modelEnded,trace+" terminal");
                eq(state.autoNext==modelAuto,trace+" autoplay");
                eq(Double.isFinite(state.position)&&state.position>=0,trace+" valid clock");
                eq(!(state.ended&&state.playing),trace+" terminal invariant");
            }
            // Snapshot immutability: observers never see a queue that changes
            // underneath them while a new source is selected.
            RoomQueue observed=new RoomQueue("Initial",path.toFile(),null);
            RoomQueue.View firstView=observed.view();
            eq(firstView==observed.view(),"unchanged queue view reused");
            String unicodeTitle="x".repeat(71)+"🎬"+"extra";
            long added=observed.add(unicodeTitle,"https://cdn.example.com/next.mp4");
            RoomQueue.View addedView=observed.view();
            eq(firstView!=addedView&&firstView.json.indexOf("extra")<0,"old view stays immutable");
            observed.next();
            RoomQueue.View nextView=observed.view();
            eq(nextView.source.id==added&&nextView.epoch==2&&nextView.index==1,
                "source, epoch and index observed as one atomic value");
            eq(nextView.source.title.equals("x".repeat(71)+"🎬"),"title preserves entire Unicode code point");
            eq(firstView.index==0&&firstView.epoch==1&&firstView.source.id!=added,
                "old source snapshot remains unchanged after selection");
            eq(nextView==observed.view(),"current queue view reused");
            long emptyTitle=observed.add(String.valueOf((char)1),"https://cdn.example.com/last.mp4");
            observed.next();
            eq(observed.view().source.id==emptyTitle&&observed.view().source.title.equals("Vídeo compartido"),
                "control-only title falls back to meaningful default");
            // Enumerate every three-command sequence starting at each canonical
            // playback state. The terminal and playing projections must never overlap.
            String[] commands={"play","pause","seek","replay","end"};
            for(int initial=0;initial<3;initial++){
                for(String a1:commands)for(String a2:commands)for(String a3:commands){
                    SharedRoom candidate=new SharedRoom("State machine",path.toFile(),null);
                    if(initial==1)candidate.command("play",0);
                    if(initial==2)candidate.command("end",10,candidate.snapshot().revision);
                    for(String action:new String[]{a1,a2,a3}){
                        SharedRoom.Snapshot state=candidate.command(action,10,candidate.snapshot().revision);
                        eq(!(state.playing&&state.ended),"exclusive playback state: "+initial+"/"+a1+"/"+a2+"/"+a3);
                        eq(Double.isFinite(state.position)&&state.position>=0,"valid playback position");
                    }
                }
            }
            // Replay shortest counterexamples found by the finite-state model.
            // Each case would fail if its corresponding mutation reached production.
            SharedRoom staleEndRoom=new SharedRoom("Stale end",path.toFile(),null);
            long captured=staleEndRoom.snapshot().revision;
            SharedRoom.Snapshot started=staleEndRoom.command("play",0);
            SharedRoom.Snapshot staleDelivery=staleEndRoom.command("end",10,captured);
            eq(staleDelivery.playing&&!staleDelivery.ended&&staleDelivery.revision==started.revision,
                "model stale mutant: capture-end, play, deliver-end");

            SharedRoom noLoop=new SharedRoom("No implicit loop",path.toFile(),null);
            noLoop.queueCommand("add","https://cdn.example.com/second.mp4","Second",0);
            noLoop.queueCommand("add","https://cdn.example.com/third.mp4","Third",0);
            noLoop.queueCommand("next",null,null,0);
            SharedRoom.Snapshot modelLast=noLoop.queueCommand("next",null,null,0);
            SharedRoom.Snapshot modelTerminal=noLoop.command("end",10,modelLast.revision);
            eq(modelTerminal.ended&&!modelTerminal.playing&&modelTerminal.queueIndex==2&&modelTerminal.sourceEpoch==modelLast.sourceEpoch,
                "model loop mutant: next, next, capture-end, deliver-end");
            eq(noLoop.command("end",10,modelLast.revision).revision==modelTerminal.revision,
                "duplicate stale end cannot advance the queue");

            SharedRoom terminalRoom=new SharedRoom("Terminal",path.toFile(),null);
            terminalRoom.queueCommand("auto-off",null,null,0);
            SharedRoom.Snapshot stopped=terminalRoom.command("end",10,terminalRoom.snapshot().revision);
            SharedRoom.Snapshot unsolicited=terminalRoom.command("play",0);
            eq(unsolicited.ended&&!unsolicited.playing&&unsolicited.revision==stopped.revision,
                "model modelTerminal mutant: auto-off, capture-end, deliver-end, play");

            SharedRoom authRoom=new SharedRoom("Authorization",path.toFile(),null);
            for(boolean allowed:new boolean[]{false,true}){
                authRoom.setGuestControls(allowed,true);
                try{
                    authRoom.authorizedCommand(false,"cz_session=invalid","play",0,-1,null);
                    throw new AssertionError("model auth mutant: guest-play");
                }catch(SecurityException deniedByPolicy){checks++;}
                eq(authRoom.snapshot().revision==0&&!authRoom.snapshot().playing,
                    "unauthorized guest never mutates playback, even when guest control is enabled");
            }
            String verifiedGuest="cz_session="+authRoom.access.join(authRoom.access.pin,"127.0.0.1");
            authRoom.setGuestControls(false,true);
            try{
                authRoom.authorizedCommand(false,verifiedGuest,"play",0,-1,null);
                throw new AssertionError("permission revoked but guest accepted");
            }catch(SecurityException deniedByPolicy){checks++;}
            eq(authRoom.snapshot().revision==0,"revocation is independent of session validity");

            SharedRoom retryModel=new SharedRoom("Retry model",path.toFile(),null);
            String tag="model_command_0001";
            retryModel.command("play",0,-1,tag);
            SharedRoom.Snapshot afterPause=retryModel.command("pause",0);
            SharedRoom.Snapshot retryResult=retryModel.command("play",0,-1,tag);
            eq(!retryResult.playing&&retryResult.revision==afterPause.revision,
                "model retry mutant: tag-play, pause, tag-play");
            eq(retryModel.command("replay",0,-1,tag).revision==afterPause.revision,
                "reused command ID cannot smuggle a new action");
            // Queue operations must commit only once after a lost response.
            SharedRoom txQueue=new SharedRoom("Queue transaction",path.toFile(),null);
            String txId="queue_transaction_01";
            long txRevision=txQueue.snapshot().revision;
            rejected(()->txQueue.queueCommand("add","http://example.com/movie.mp4","Bad",0,txId),
                "invalid source leaves receipt unused");
            eq(txQueue.queue.size()==1&&txQueue.snapshot().revision==txRevision,
                "failed queue transaction has no partial mutation");
            SharedRoom.Snapshot txCommitted=txQueue.queueCommand("add","https://cdn.example.com/movie.mp4","Good",0,txId);
            SharedRoom.Snapshot txRetried=txQueue.queueCommand("add","https://cdn.example.com/movie.mp4","Good",0,txId);
            eq(txQueue.queue.size()==2&&txRetried.revision==txCommitted.revision,
                "same transaction cannot add duplicate entries");
            rejected(()->txQueue.queueCommand("next",null,null,0,txId),
                "receipt cannot be reused for a different operation");
            eq(txQueue.snapshot().revision==txCommitted.revision,"conflicting receipt leaves queue unchanged");
            String txNext="queue_transaction_02";
            SharedRoom.Snapshot txMoved=txQueue.queueCommand("next",null,null,0,txNext);
            txQueue.queueCommand("previous",null,null,0);
            long txAfterBack=txQueue.snapshot().revision;
            eq(txQueue.queueCommand("next",null,null,0,txNext).revision==txAfterBack&&txQueue.queue.index()==0,
                "late retry must not redo navigation after a later command");
            eq(txMoved.sourceEpoch==2,"initial transaction advanced exactly one source");
            long expectedQueue=txQueue.snapshot().queueRevision;
            String versionedId="queue_versioned_001";
            SharedRoom.Snapshot committedVersioned=txQueue.queueCommand("next",null,null,0,versionedId,expectedQueue);
            eq(txQueue.queueCommand("next",null,null,0,versionedId,expectedQueue).revision==committedVersioned.revision,
                "committed retry recognized before optimistic revision check");
            try{
                txQueue.queueCommand("previous",null,null,0,"queue_versioned_002",expectedQueue);
                throw new AssertionError("stale new transaction accepted");
            }catch(IllegalStateException staleRevision){checks++;}
            eq(txQueue.queue.index()==1&&txQueue.snapshot().revision==committedVersioned.revision,
                "stale transaction cannot overwrite newer queue state");
            System.out.println("PASS RoomQueueTest: "+checks+" checks");
        }finally{Files.deleteIfExists(path);}
    }
}
