package es.cinemazero;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Handler;
import android.view.View;
import android.widget.ImageView;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** UI-thread-owned invitation renderer: one running job and one latest queued job. */
final class CinemaQrController implements AutoCloseable {
    private final ImageView view;
    private final Handler ui;
    private final ThreadPoolExecutor qrEncoder=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,
        new ArrayBlockingQueue<>(1),new ThreadPoolExecutor.DiscardOldestPolicy());
    private String qrUrl;
    private long revision;
    private boolean closed;
    CinemaQrController(ImageView view,Handler ui){this.view=view;this.ui=ui;}
    boolean update(String invite){
        if(closed||Objects.equals(invite,qrUrl))return false;
        boolean changed=qrUrl!=null&&invite!=null;
        qrUrl=invite;
        final long requested=++revision;
        qrEncoder.getQueue().clear();
        // Never show an obsolete QR while its replacement is being encoded.
        view.setImageDrawable(null);view.setVisibility(View.GONE);
        if(invite==null)return false;
        qrEncoder.execute(()->{
            Bitmap bitmap;
            try{
                BitMatrix matrix=new MultiFormatWriter().encode(invite,BarcodeFormat.QR_CODE,440,440);
                int[] pixels=new int[440*440];
                for(int y=0;y<440;y++)for(int x=0;x<440;x++)
                    pixels[y*440+x]=matrix.get(x,y)?Color.BLACK:Color.WHITE;
                bitmap=Bitmap.createBitmap(pixels,440,440,Bitmap.Config.ARGB_8888);
            }catch(Exception failure){
                CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);
                return;
            }
            if(!ui.post(()->{
                if(!closed&&requested==revision&&invite.equals(qrUrl)){
                    view.setImageBitmap(bitmap);view.setBackgroundColor(Color.WHITE);
                    view.setVisibility(View.VISIBLE);
                }else bitmap.recycle();
            }))bitmap.recycle();
        });
        return changed;
    }
    @Override public void close(){
        closed=true;++revision;qrUrl=null;
        qrEncoder.shutdownNow();
        view.setImageDrawable(null);
    }
}
