import es.cinemazero.core.*;
import java.io.*;
import java.nio.file.*;
import java.util.Arrays;

/** Disk failure, interrupted staging, replay and process restart without Android. */
public final class RoomCheckpointTest {
    private static int checks;
    private static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        Path directory=Files.createTempDirectory("cinema-checkpoint-");
        Path movie=directory.resolve("movie.mp4"),parent=directory.resolve("state"),target=parent.resolve("room.bin");
        Path savedParent=directory.resolve("saved-state");
        try{
            Files.write(movie,new byte[]{1,2,3});
            SharedRoom first=new SharedRoom("Original",movie.toFile(),null);
            RoomCheckpointStore store=new RoomCheckpointStore(target.toFile());
            first.attachCheckpoint(store,false);
            String add="durable_queue_0001",seek="durable_control_01";
            long expected=first.snapshot().queueRevision;
            first.queueCommand("add","https://cdn.example.com/second.mp4","Second",0,add,expected);
            first.queueCommand("next",null,null,0);
            first.command("pause",0);
            first.command("seek",42,-1,seek);
            SharedRoom.Snapshot committed=first.snapshot();
            byte[] confirmed=store.read();
            // Staging debris cannot replace the last confirmed checkpoint.
            Files.write(parent.resolve("crashed.pending"),new byte[]{0,1,2});
            check(Arrays.equals(confirmed,store.read()),"uncommitted staging ignored");
            // Deterministic I/O failure: parent path becomes a regular file.
            Files.move(parent,savedParent);
            Files.write(parent,new byte[]{1});
            try{
                try{first.queueCommand("previous",null,null,0,"uncommitted_queue_01");throw new AssertionError("disk failure accepted");}
                catch(IllegalStateException expectedFailure){checks++;}
                check(first.snapshot().revision==committed.revision&&first.queue.index()==1&&first.snapshot().position==42,
                    "queue and playback roll back together after failed commit");
                try{first.command("seek",999,-1,"uncommitted_seek_01");throw new AssertionError("disk failure accepted");}
                catch(IllegalStateException expectedFailure){checks++;}
                check(first.snapshot().revision==committed.revision&&first.snapshot().position==42,
                    "playback and receipt roll back after failed commit");
                RoomQueue.View committedView=first.queueView();
                check(committedView.index==committed.queueIndex&&committedView.epoch==committed.sourceEpoch&&
                    committedView.revision==committed.queueRevision&&committedView.source.id==2,
                    "HTTP-facing view never exposes rolled-back source");
            }finally{Files.delete(parent);Files.move(savedParent,parent);}
            check(Arrays.equals(confirmed,store.read()),"last durable commit remains unchanged");
            SharedRoom restored=new SharedRoom("Original",movie.toFile(),null,first.token,first.access.pin,first.access.ownerSecret);
            restored.attachCheckpoint(new RoomCheckpointStore(target.toFile()),true);
            SharedRoom.Snapshot recovered=restored.snapshot();
            check(recovered.stateGeneration==committed.stateGeneration+1,"restart advances durable observation generation");
            SharedRoom.Snapshot observedAgain=restored.snapshot();
            check(observedAgain.revision==recovered.revision&&observedAgain.stateSequence>recovered.stateSequence,
                "observations are ordered even without playback mutations");
            check(observedAgain.toJson().contains("\"stateGeneration\":"+observedAgain.stateGeneration)&&
                observedAgain.toJson().contains("\"stateSequence\":"+observedAgain.stateSequence),
                "all transports receive logical observation order");
            check(recovered.queueIndex==1&&restored.queue.size()==2&&restored.currentSource().id==2,"queue restored exactly");
            check(recovered.position==42&&!recovered.playing,"confirmed playhead restored paused");
            check(recovered.revision==committed.revision+1&&recovered.sourceEpoch==committed.sourceEpoch+1,
                "restart invalidates old playback events");
            check(restored.queueCommand("add","https://cdn.example.com/second.mp4","Second",0,add,expected).revision==recovered.revision
                &&restored.queue.size()==2,"durable receipt wins over stale revision on retry");
            check(restored.command("seek",42,-1,seek).revision==recovered.revision,"control receipt survives restart");
            check(restored.command("end",50,committed.revision).revision==recovered.revision,"pre-restart END ignored");
            check(restored.command("seek",8,-1,"uncommitted_seek_01").position==8,"failed receipt can retry");
            restored.queueCommand("previous",null,null,0,"uncommitted_queue_01");
            check(restored.queue.index()==0,"failed queue receipt can retry");
            byte[] broken=Files.readAllBytes(target);broken[broken.length-1]^=1;Files.write(target,broken);
            try{store.read();throw new AssertionError("corrupt checkpoint accepted");}
            catch(IOException expectedFailure){checks++;}
        }finally{
            try(java.util.stream.Stream<Path> all=Files.walk(directory)){
                for(Path p:(Iterable<Path>)all.sorted(java.util.Comparator.reverseOrder())::iterator)Files.deleteIfExists(p);
            }
        }
        System.out.println("PASS RoomCheckpointTest: "+checks+" checks");
    }
}
