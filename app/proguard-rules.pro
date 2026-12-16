# The launcher and compatibility fallback live in a separate primary DEX.
# Kotlin emits these compile-time nullability markers in the prebuilt core.
-dontwarn org.jetbrains.annotations.NotNull
-dontwarn org.jetbrains.annotations.Nullable
-keepnames class dev.local.hongguotv.**
-keep class dev.local.hongguotv.ModernActivity { public <init>(); }
-keep class dev.local.hongguotv.PlayerActivity { public <init>(); }
-keep class dev.local.hongguotv.TvApplication { *; }

# WebView resolves these four methods by name from the local TV frontend.
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault,InnerClasses,EnclosingMethod,Signature
-keep class dev.local.hongguotv.ModernActivity$Bridge {
    @android.webkit.JavascriptInterface <methods>;
}
