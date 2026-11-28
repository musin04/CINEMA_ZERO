package es.cinemazero;

import android.content.Context;
import android.os.Build;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Keeps a tiny privacy-safe record of Java crashes. Never records URLs, media,
 * room credentials, exception messages, or app content.
 *
 * A native SIGSEGV or a process killed by Android cannot be intercepted here;
 * those failures still require adb logcat.
 */
public final class CrashDiagnostics {
    private static final AtomicBoolean installed=new AtomicBoolean(false);
    private static final String STORAGE="diagnostics";
    private static final String LAST="lastFatalError";
    private static final es.cinemazero.core.RoomDiagnostics NON_FATAL=new es.cinemazero.core.RoomDiagnostics();
    private CrashDiagnostics(){}
    static void nonFatal(es.cinemazero.core.RoomDiagnostics.Code code){NON_FATAL.record(code);}
    static String nonFatalReport(){return NON_FATAL.toJson();}

    public static void install(Context context){
        if(!installed.compareAndSet(false,true))return;
        final Context app=context.getApplicationContext();
        final Thread.UncaughtExceptionHandler original=
            Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread,error)->{
            try{
                StringBuilder report=new StringBuilder("CINEMA ZERO | Android ")
                    .append(Build.VERSION.SDK_INT)
                    .append(" | ")
                    .append(error.getClass().getName())
                    .append("\n");
                int count=0;
                for(StackTraceElement frame:error.getStackTrace()){
                    String name=frame.getClassName();
                    // Only class/method/line information: no sensitive arguments.
                    if(name.startsWith("es.cinemazero.")||
                       name.startsWith("androidx.mediarouter.")||
                       name.startsWith("androidx.fragment.")||
                       name.startsWith("com.google.android.gms.cast.")){
                        report.append("at ").append(name).append(".")
                            .append(frame.getMethodName()).append(":")
                            .append(frame.getLineNumber()).append("\n");
                        if(++count>=12)break;
                    }
                }
                if(count==0&&error.getStackTrace().length>0){
                    StackTraceElement first=error.getStackTrace()[0];
                    report.append("at ").append(first.getClassName()).append(".")
                        .append(first.getMethodName()).append(":")
                        .append(first.getLineNumber());
                }
                app.getSharedPreferences(STORAGE,Context.MODE_PRIVATE).edit()
                    .putString(LAST,report.toString()).commit();
            }catch(Throwable storageUnavailable){
                android.util.Log.w("CinemaCrash","Crash report unavailable");
            }finally{
                // Android's normal crash reporter must still receive the crash.
                if(original!=null)original.uncaughtException(thread,error);
                else{
                    android.os.Process.killProcess(android.os.Process.myPid());
                    System.exit(10);
                }
            }
        });
    }

    public static String lastReport(Context context){
        return context.getSharedPreferences(STORAGE,Context.MODE_PRIVATE)
            .getString(LAST,"");
    }
}
