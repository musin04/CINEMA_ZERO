package es.cinemazero;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.projection.MediaProjection;
import android.os.Build;
import es.cinemazero.core.PcmCaptureLoop;

/**
 * Opt-in Android Q+ playback audio capture, from the SAME MediaProjection that
 * captures video. Android and the source application decide what can be heard.
 * PCM frames are handed off to a bounded, lossy WebRTC data-channel sender.
 * Never stores audio on disk and never attempts to capture protected content.
 */
public final class InternalAudioCapture implements AutoCloseable {
    public interface Sink { void onPcm(byte[] littleEndianMono48k); }
    private volatile AudioRecord record;
    private Thread reader;
    private static final int SAMPLE_RATE=48000;
    private static final int FRAME_SAMPLES=960; // 20ms PCM16 mono

    public synchronized void start(Context context,MediaProjection projection,Sink sink) {
        if(Build.VERSION.SDK_INT<29)throw new UnsupportedOperationException("Audio interno requiere Android 10+");
        if(projection==null)throw new IllegalStateException("Sin MediaProjection autorizada");
        if(record!=null)throw new IllegalStateException("Captura ya iniciada");
        if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
            throw new SecurityException("Sin permiso de audio");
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
        catch(SecurityException denied){next.release();throw denied;}
        catch(RuntimeException denied){next.release();throw denied;}
        record=next;
        reader=new Thread(()->PcmCaptureLoop.run(FRAME_SAMPLES*2,()->record==next,
            block->next.read(block,0,block.length,AudioRecord.READ_BLOCKING),
            sink::onPcm),"CinemaInternalAudioCapture");
        reader.setDaemon(true);
        try{reader.start();}
        catch(RuntimeException|Error failed){close();throw failed;}
    }

    @Override public synchronized void close() {
        AudioRecord old=record;
        record=null;
        Thread previous=reader;
        reader=null;
        if(previous!=null)previous.interrupt();
        if(old!=null){
            try{old.stop();}catch(RuntimeException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.CLEANUP_FAILURE);}
            old.release();
        }
    }
}
