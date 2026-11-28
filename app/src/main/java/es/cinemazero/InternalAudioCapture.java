package es.cinemazero;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.projection.MediaProjection;
import android.os.Build;
import java.util.Arrays;

/**
 * Opt-in Android Q+ playback audio capture, from the SAME MediaProjection that
 * captures video. Android and the source application decide what can be heard.
 * PCM frames are handed off to a bounded, lossy WebRTC data-channel sender.
 * Never stores audio on disk and never attempts to capture protected content.
 */
public final class InternalAudioCapture implements AutoCloseable {
    public interface Sink { void onPcm(byte[] littleEndianMono48k); }
    private volatile boolean running;
    private AudioRecord record;
    private Thread reader;
    private static final int SAMPLE_RATE=48000;
    private static final int FRAME_SAMPLES=960; // 20ms PCM16 mono

    public synchronized void start(MediaProjection projection,Sink sink) {
        if(Build.VERSION.SDK_INT<29)throw new UnsupportedOperationException("Audio interno requiere Android 10+");
        if(projection==null)throw new IllegalStateException("Sin MediaProjection autorizada");
        if(running)throw new IllegalStateException("Captura ya iniciada");
        AudioPlaybackCaptureConfiguration capture=
            new AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME).build();
        int min=AudioRecord.getMinBufferSize(SAMPLE_RATE,AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT);
        if(min<=0)throw new IllegalStateException("AudioRecord no acepta 48 kHz");
        AudioFormat format=new AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO).build();
        AudioRecord next=new AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(Math.max(min,FRAME_SAMPLES*2*8))
            .setAudioPlaybackCaptureConfig(capture).build();
        if(next.getState()!=AudioRecord.STATE_INITIALIZED){
            next.release();
            throw new IllegalStateException("Captura de audio no inicializada");
        }
        try{next.startRecording();}
        catch(RuntimeException denied){next.release();throw denied;}
        record=next;
        running=true;
        reader=new Thread(()->{
            byte[] block=new byte[FRAME_SAMPLES*2];
            while(running){
                final int read;
                try{read=next.read(block,0,block.length,AudioRecord.READ_BLOCKING);}
                catch(RuntimeException stopping){break;}
                if(read<0)break;
                if(read>0&&(read&1)==0){
                    try{sink.onPcm(Arrays.copyOf(block,read));}
                    catch(RuntimeException transmissionIssue){/* Keep capture alive if a guest disconnects. */}
                }
            }
        },"CinemaInternalAudioCapture");
        reader.setDaemon(true);
        reader.start();
    }

    @Override public synchronized void close() {
        running=false;
        AudioRecord old=record;
        record=null;
        if(old!=null){
            try{old.stop();}catch(RuntimeException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.CLEANUP_FAILURE);}
            old.release();
        }
        if(reader!=null){reader.interrupt();reader=null;}
    }
}
