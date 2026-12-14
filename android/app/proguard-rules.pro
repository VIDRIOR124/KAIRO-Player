# Add project specific ProGuard rules here.
# Keep USB-related classes (reflection-free, but just in case)
-keep class com.hifi.dacplayer.usb.** { *; }
# Keep JNI native methods (Phase 2+)
-keepclasseswithmembernames class * {
    native <methods>;
}
