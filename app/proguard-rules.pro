# Add project specific ProGuard rules here.
-keepclassmembers class * extends androidx.room.RoomDatabase {
    <init>();
}

# libtorrent4j SWIG/JNI classes and native callbacks
-keep class org.libtorrent4j.** { *; }
-dontwarn org.libtorrent4j.**
