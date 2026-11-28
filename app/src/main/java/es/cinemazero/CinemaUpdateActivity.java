package es.cinemazero;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ScrollView;
import androidx.core.content.FileProvider;
import org.json.JSONObject;
import java.io.*;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Stable channel only. No credentials, silent installation or downgrade. */
public final class CinemaUpdateActivity extends Activity {
    private static final String FEED="https://cinema-zero-https-production.up.railway.app/api/update/android";
    private static final long MAX_APK=200L*1024*1024;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean disposed;
    private TextView status;
    private Button check,download;
    private JSONObject offer;
    private File verified;

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(20*getResources().getDisplayMetrics().density);
        root.setPadding(pad,pad,pad,pad);
        root.setBackgroundColor(0xff0C0918);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xff0C0918);scroll.addView(root,new ScrollView.LayoutParams(-1,-2));
        TextView heading=new TextView(this);
        heading.setText("CINEMA PRO · Actualizaciones");
        heading.setTextSize(24);heading.setTextColor(0xfff5edff);
        root.addView(heading);
        status=new TextView(this);status.setTextColor(0xffe4d8f5);status.setTextSize(16);
        status.setPadding(0,pad,0,pad);root.addView(status);
        check=new Button(this);check.setText("Buscar de nuevo");root.addView(check);
        download=new Button(this);download.setText("Descargar e instalar");root.addView(download);
        Button back=new Button(this);back.setText("Volver");root.addView(back);
        back.setOnClickListener(v->finish());
        check.setOnClickListener(v->check());
        for(Button action:new Button[]{check,download,back}){action.setAllCaps(false);action.setMinimumHeight((int)(48*getResources().getDisplayMetrics().density));}
        download.setOnClickListener(v->{
            if(verified!=null){install();return;}
            if(offer!=null)new CinemaDialog.Builder(this).setTitle("Actualizar CINEMA PRO")
                .setMessage("Se descargará la versión "+offer.optString("versionName")+
                    ". Android solicitará autorización para instalarla.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Descargar",(d,w)->fetchApk()).show();
        });
        setContentView(scroll);
        check();
    }
    private void ui(Runnable r){runOnUiThread(()->{if(!disposed&&!isFinishing())r.run();});}
    private void busy(String message){status.setText(message);check.setEnabled(false);download.setEnabled(false);}
    private void result(String message){status.setText(message);check.setEnabled(true);download.setEnabled(offer!=null||verified!=null);}
    private static HttpsURLConnection open(String url) throws Exception{
        URL parsed=new URL(url);
        if(!"https".equals(parsed.getProtocol())||parsed.getUserInfo()!=null||
            parsed.getRef()!=null||parsed.getHost().isEmpty()||(parsed.getPort()!=-1&&parsed.getPort()!=443))
            throw new IOException("URL de actualización no válida");
        HttpsURLConnection conn=(HttpsURLConnection)parsed.openConnection();
        conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(8000);conn.setReadTimeout(12000);
        conn.setUseCaches(false);
        return conn;
    }
    /** The feed is pinned to its configured endpoint. Only an APK download may
     * follow one HTTPS redirect on the exact same host and port.
     */
    private static HttpsURLConnection openDownload(String url)throws Exception{
        HttpsURLConnection first=open(url);
        try{
            int status=first.getResponseCode();
            if(status!=301&&status!=302&&status!=303&&status!=307&&status!=308)return first;
            String location=first.getHeaderField("Location");
            if(location==null||location.isEmpty())throw new IOException("Redirección sin destino");
            URL source=first.getURL(),next=new URL(source,location);
            int sourcePort=source.getPort()==-1?443:source.getPort(),nextPort=next.getPort()==-1?443:next.getPort();
            if(!"https".equals(next.getProtocol())||!source.getHost().equalsIgnoreCase(next.getHost())||
                sourcePort!=nextPort||next.getUserInfo()!=null||next.getRef()!=null)
                throw new IOException("Redirección de descarga no autorizada");
            HttpsURLConnection redirected=open(next.toExternalForm());
            first.disconnect();
            return redirected;
        }catch(Exception e){first.disconnect();throw e;}
    }
    private void cleanStaleDownloads(){
        File dir=new File(getCacheDir(),"cinema-updates");
        File[] stale=dir.listFiles();
        if(stale!=null)for(File old:stale)if(old.isFile()&&
            System.currentTimeMillis()-old.lastModified()>86400000L&&!old.delete())
            android.util.Log.w("CinemaUpdate","Could not remove expired update cache file");
    }
    private static byte[] readFeed() throws Exception{
        HttpsURLConnection conn=open(FEED);
        try{
            if(conn.getResponseCode()!=200)throw new IOException("Canal estable todavía no disponible");
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[4096];int n;
                long deadline=android.os.SystemClock.elapsedRealtime()+20000;
                while((n=in.read(buf))!=-1){
                    if(android.os.SystemClock.elapsedRealtime()>deadline)throw new IOException("Tiempo agotado");
                    if(out.size()+n>16384)throw new IOException("Manifiesto demasiado grande");
                    out.write(buf,0,n);
                }
                return out.toByteArray();
            }
        }finally{conn.disconnect();}
    }
    private long installedVersion() throws Exception{
        PackageInfo installed=getPackageManager().getPackageInfo(getPackageName(),0);
        return version(installed);
    }
    private static long version(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    private void check(){
        if(verified!=null)verified.delete();
        offer=null;verified=null;download.setText("Descargar e instalar");busy("Consultando canal estable…");
        worker.execute(()->{
            try{
                cleanStaleDownloads();
                JSONObject data=new JSONObject(new String(readFeed(),java.nio.charset.StandardCharsets.UTF_8));
                if(!data.optBoolean("available",false)){ui(()->result("No hay una actualización estable publicada."));return;}
                long code=data.getLong("versionCode"),size=data.getLong("size");
                String digest=data.getString("sha256"),name=data.getString("versionName");
                if(!getPackageName().equals(data.optString("packageName"))||
                    !name.matches("[0-9]+(\\.[0-9]+){1,3}")||!digest.matches("[0-9a-f]{64}")||
                    size<=0||size>MAX_APK||code<=0||code>Integer.MAX_VALUE)
                    throw new IOException("Manifiesto de actualización inválido");
                if(code<=installedVersion()){ui(()->result("Ya tienes la última versión disponible."));return;}
                URL url=new URL(data.getString("url"));
                if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||url.getRef()!=null||url.getHost().isEmpty()||(url.getPort()!=-1&&url.getPort()!=443))
                    throw new IOException("Descarga no segura");
                ui(()->{offer=data;result("Nueva versión estable: "+name);});
            }catch(Exception e){ui(()->result("No se pudo consultar el canal estable. Puedes intentarlo de nuevo."));}
        });
    }
    private void fetchApk(){
        JSONObject selected=offer;
        if(selected==null)return;
        busy("Descargando y verificando APK…");
        worker.execute(()->{
            File target=null;
            try{
                File dir=new File(getCacheDir(),"cinema-updates");
                if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Sin espacio de actualización");
                // Only this activity uses this private cache. Remove stale previous downloads.
                cleanStaleDownloads();
                target=File.createTempFile("cinema-",".apk",dir);
                HttpsURLConnection conn=openDownload(selected.getString("url"));
                MessageDigest sha=MessageDigest.getInstance("SHA-256");
                long total=0,expected=selected.getLong("size");
                long deadline=android.os.SystemClock.elapsedRealtime()+180000;
                try{
                    if(conn.getResponseCode()!=200)throw new IOException("Descarga no disponible");
                    try(InputStream in=conn.getInputStream();OutputStream out=new FileOutputStream(target)){
                        byte[] buf=new byte[32768];int n;
                        while((n=in.read(buf))!=-1){
                            if(disposed||Thread.currentThread().isInterrupted()||android.os.SystemClock.elapsedRealtime()>deadline)
                                throw new IOException("Descarga cancelada");
                            total+=n;
                            if(total>expected||total>MAX_APK)throw new IOException("Tamaño inesperado");
                            sha.update(buf,0,n);out.write(buf,0,n);
                        }
                    }
                }finally{conn.disconnect();}
                StringBuilder hex=new StringBuilder();
                for(byte b:sha.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
                if(total!=expected||!hex.toString().equals(selected.getString("sha256")))
                    throw new IOException("Integridad de APK incorrecta");
                verifyPackage(target,selected.getLong("versionCode"),selected.getString("versionName"));
                if(disposed)throw new IOException("Cancelado");
                final File ready=target;
                ui(()->{verified=ready;download.setText("Instalar APK verificada");result("APK verificada: versión, paquete, SHA-256 y firma coinciden.");install();});
            }catch(Exception e){
                if(target!=null)target.delete();
                ui(()->result("Actualización rechazada: "+(e instanceof IOException?e.getMessage():"no se pudo verificar el APK")));
            }
        });
    }
    @SuppressWarnings("deprecation")
    private void verifyPackage(File file,long expected,String expectedName) throws Exception{
        PackageManager pm=getPackageManager();
        int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
        PackageInfo current=pm.getPackageInfo(getPackageName(),flags);
        PackageInfo candidate=pm.getPackageArchiveInfo(file.getAbsolutePath(),flags);
        if(candidate==null||candidate.applicationInfo==null||!getPackageName().equals(candidate.packageName)||
            version(candidate)!=expected||!expectedName.equals(candidate.versionName)||version(candidate)<=version(current)||
            (candidate.applicationInfo.flags&ApplicationInfo.FLAG_DEBUGGABLE)!=0)
            throw new IOException("Paquete, versión o canal no válidos");
        Signature[] a=signers(current),b=signers(candidate);
        if(!compatibleSigners(current,candidate,a,b))
            throw new IOException("La firma no coincide con la instalada; no se modificaron tus datos");
    }
    private static boolean compatibleSigners(PackageInfo current,PackageInfo candidate,Signature[] a,Signature[] b){
        if(a==null||b==null||a.length==0||b.length==0)return false;
        if(new HashSet<>(Arrays.asList(a)).equals(new HashSet<>(Arrays.asList(b))))return true;
        // API 28+ exposes the verified signing lineage for single-signer
        // APKs. Accept a forward extension only; no rollback to an ancestor,
        // no unrelated key, and no rotation of a multi-signer set.
        if(Build.VERSION.SDK_INT<28||a.length!=1||b.length!=1||
            current.signingInfo==null||candidate.signingInfo==null||
            current.signingInfo.hasMultipleSigners()||candidate.signingInfo.hasMultipleSigners())return false;
        Signature[] before=current.signingInfo.getSigningCertificateHistory();
        Signature[] after=candidate.signingInfo.getSigningCertificateHistory();
        if(before==null||after==null||before.length==0||after.length<=before.length||
            !a[0].equals(before[before.length-1])||!b[0].equals(after[after.length-1]))return false;
        for(int i=0;i<before.length;i++)if(!before[i].equals(after[i]))return false;
        return true;
    }
    @SuppressWarnings("deprecation")
    private static Signature[] signers(PackageInfo p){
        return Build.VERSION.SDK_INT>=28?(p.signingInfo==null?null:p.signingInfo.getApkContentsSigners()):p.signatures;
    }
    private void install(){
        if(verified==null||!verified.isFile())return;
        try{
            if(!getPackageManager().canRequestPackageInstalls()){
                status.setText("Autoriza instalar desde CINEMA PRO y vuelve a pulsar Instalar APK verificada.");
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));
                return;
            }
            Uri uri=FileProvider.getUriForFile(this,getPackageName()+".updates",verified);
            Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
        }catch(Exception e){status.setText("Android no pudo abrir el instalador. No se modificaron tus datos.");}
    }
    @Override protected void onDestroy(){disposed=true;worker.shutdownNow();super.onDestroy();}
}
