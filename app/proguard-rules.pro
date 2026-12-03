# Modern libxposed API 102 entry registration, per upstream API documentation.
-dontwarn io.github.libxposed.annotation.**
-adaptresourcefilecontents META-INF/xposed/java_init.list
-keep,allowoptimization,allowobfuscation public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}
# libxposed service: the framework calls XposedProvider by name and talks AIDL to the binder.
-keep class io.github.libxposed.service.** { *; }
# App-side android.util.Log debug/info calls are stripped in release. The hook side logs through
# XposedInterface.log() and is controlled at runtime by the "Verbose logging" switch instead.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
