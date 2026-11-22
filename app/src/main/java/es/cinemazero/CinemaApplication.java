package es.cinemazero;

import android.app.Application;

/**
 * Install crash diagnostics before any Activity, foreground service or Cast
 * widget is created. A failure in RemoteControlActivity.super.onCreate()
 * otherwise happens before MainActivity/ShareService can register a handler.
 */
public final class CinemaApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        CrashDiagnostics.install(this);
    }
}
