import es.cinemazero.core.PcmCaptureLoop;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public final class PcmCaptureLoopTest {
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    public static void main(String[] args) throws Exception {
        List<byte[]> frames = new ArrayList<>();
        int[] counts = {0, 3, 10, 4, 2, 2, -1};
        AtomicInteger index = new AtomicInteger(), calls = new AtomicInteger();
        PcmCaptureLoop.run(8, () -> true, block -> {
            Arrays.fill(block, (byte) index.get());
            return counts[index.getAndIncrement()];
        }, frame -> {
            if (calls.getAndIncrement() == 1) throw new IllegalStateException("guest disconnected");
            frames.add(frame);
        });
        check(index.get() == counts.length && calls.get() == 3, "invalid read or sink exception handling");
        check(frames.size() == 2 && frames.get(0).length == 4 && frames.get(1).length == 2, "PCM frame lengths");
        check(frames.get(0)[0] == 3 && frames.get(1)[0] == 5, "frames must not alias native buffer");
        AtomicReference<Object> generation = new AtomicReference<>(new Object());
        Object old = generation.get();
        CountDownLatch reading = new CountDownLatch(1), release = new CountDownLatch(1);
        AtomicInteger oldFrames = new AtomicInteger();
        Thread previous = new Thread(() -> PcmCaptureLoop.run(8, () -> generation.get() == old, block -> {
            reading.countDown();
            try { if (!release.await(3, TimeUnit.SECONDS)) throw new IllegalStateException("timeout"); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); return -1; }
            return 2;
        }, frame -> oldFrames.incrementAndGet()));
        previous.setDaemon(true);
        previous.start();
        try {
            check(reading.await(3, TimeUnit.SECONDS), "old reader did not enter native read");
            generation.set(new Object());
        } finally { release.countDown(); }
        previous.join(3000);
        check(!previous.isAlive() && oldFrames.get() == 0, "retired capture delivered a stale frame");
        AtomicInteger failedRead = new AtomicInteger();
        PcmCaptureLoop.run(8, () -> true, block -> { throw new IllegalStateException("closed"); }, frame -> failedRead.incrementAndGet());
        check(failedRead.get() == 0, "failed read delivered PCM");
        Thread.currentThread().interrupt();
        try { PcmCaptureLoop.run(8, () -> true, block -> { throw new AssertionError("interrupted reader ran"); }, frame -> {}); }
        finally { Thread.interrupted(); }
        System.out.println("PASS PcmCaptureLoopTest: stale generation, read bounds, independent buffers, sink recovery and cancellation");
    }
}
