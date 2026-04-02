# Keep JavaScript interfaces and WebView methods used via reflection.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
