-keep class com.noor.prayer.MainActivity$Bridge { *; }
-keepclassmembers class com.noor.prayer.MainActivity$Bridge {
    @android.webkit.JavascriptInterface <methods>;
}
