# Native WebRTC calls Java by JNI across the org.webrtc package.
# Keep the native binding surface intact; Play Services/Media3 also include
# their own library consumer rules for Cast and player internals.
-keep class org.webrtc.** { *; }

# Google Cast loads this provider by manifest string, not by direct Java use.
-keep class androidx.media3.cast.DefaultCastOptionsProvider { *; }

# Android's default optimized rules keep manifest entry points and WebView
# @JavascriptInterface bindings. Do not disable optimization globally.
