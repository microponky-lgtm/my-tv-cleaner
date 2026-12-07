# Keep Android entry points referenced from AndroidManifest.xml
-keep public class com.microponky.firehome.MainActivity
-keep public class com.microponky.firehome.HomeWatcherService
-keep public class com.microponky.firehome.BootReceiver
-keep public class com.microponky.firehome.ConfigReceiver

# Strip debug logging in release builds for minimal DEX size
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
    public static int i(...);
}
