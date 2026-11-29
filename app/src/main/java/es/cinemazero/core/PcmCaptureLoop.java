package es.cinemazero.core;

import java.util.Arrays;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** A single capture generation owns its read loop; retired reads cannot feed a new session. */
public final class PcmCaptureLoop {
    private PcmCaptureLoop() {}
    @FunctionalInterface public interface Reader { int read(byte[] block); }

    public static void run(int frameBytes, BooleanSupplier current, Reader reader, Consumer<byte[]> sink) {
        byte[] block = new byte[frameBytes];
        while (current.getAsBoolean() && !Thread.currentThread().isInterrupted()) {
            final int count;
            try { count = reader.read(block); }
            catch (RuntimeException stopped) { break; }
            if (!current.getAsBoolean() || Thread.currentThread().isInterrupted() || count < 0) break;
            if (count == 0) {
                // A zero-length native read must not turn into a busy loop.
                try { Thread.sleep(10); }
                catch (InterruptedException stopped) { Thread.currentThread().interrupt(); break; }
                continue;
            }
            if (count > block.length || (count & 1) != 0) continue;
            try { sink.accept(Arrays.copyOf(block, count)); }
            catch (RuntimeException disconnected) { /* A disconnected guest must not stop capture. */ }
        }
    }
}
