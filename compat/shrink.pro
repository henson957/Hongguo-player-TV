-dontoptimize
-repackageclasses dev.local.hongguotv.legacy.internal
-keep class dev.local.hongguotv.MainActivity { *; }
# Both engines are shrunk separately. Keep this package-private launcher helper
# out of the short-name space used by generated classes in the modern DEX.
-keepnames class dev.local.hongguotv.RuntimeRoute
-keep class dev.local.hongguotv.legacy.MainActivity { public <init>(); *; }
-keep class dev.local.hongguotv.legacy.PlayerActivity { public <init>(); *; }
-keep class org.conscrypt.** { *; }
-keepattributes InnerClasses,EnclosingMethod,Signature
-dontwarn android.annotation.**
-dontwarn javax.annotation.**
-dontwarn okhttp3.internal.platform.ConscryptPlatform
-dontwarn android.net.ssl.**
-dontwarn com.android.org.conscrypt.**
-dontwarn dalvik.system.**
# Compatibility implementations reference newer JSSE APIs and old Android hidden classes.
# Conscrypt 2.5.2 and OkHttp 3.12 supply their own version checks for these paths.
-dontwarn java.lang.ReflectiveOperationException
-dontwarn java.security.AlgorithmConstraints
-dontwarn java.security.cert.CertPathChecker
-dontwarn java.security.cert.PKIXRevocationChecker**
-dontwarn org.apache.harmony.xnet.provider.jsse.**
-dontwarn java.lang.invoke.**
-dontwarn java.time.**
-dontwarn java.util.function.**
-dontwarn javax.net.ssl.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn org.jetbrains.annotations.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**
-dontwarn sun.security.**
