# Add project specific ProGuard rules here.
# Keep USB-related classes (reflection-free, but just in case)
-keep class com.hifi.dacplayer.usb.** { *; }
# Keep JNI native bridge and native methods under R8 full mode
-keep class com.hifi.dacplayer.nativeaudio.NativeUsbBridge { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
# TDLib MTProto JNI bindings
-keep class org.drinkless.tdlib.** { *; }
-keepclassmembers class org.drinkless.tdlib.** { *; }
-dontwarn org.drinkless.tdlib.**
-keep class io.github.tdlibandroid.ktx.** { *; }
