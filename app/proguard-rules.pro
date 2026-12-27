# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# WireGuard GoBackend JNI & Config keep rules
-keep class com.wireguard.android.backend.GoBackend { *; }
-keep class com.wireguard.android.backend.GoBackend$** { *; }
-keep class com.wireguard.android.backend.Tunnel { *; }
-keep class com.wireguard.android.backend.Statistics { *; }
-keep class com.wireguard.android.backend.BackendException { *; }
-keep class com.wireguard.config.** { *; }
-keep class com.wireguard.crypto.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
-keepclassmembers class com.wireguard.android.backend.GoBackend$VpnService {
    protected void onCreate();
    protected void onDestroy();
}
