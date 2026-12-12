# Media3 / OkHttp / Coroutines ship their own consumer ProGuard rules inside AARs.
# Keep only app model types and targeted reflection entrypoints so R8 shrinks unused classes cleanly.
-keep class com.xinghaifm.radio.model.** { *; }
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**
