# El núcleo Rust (libstone_motor.so) llama a estos métodos por su nombre desde JNI.
-keep class com.zirakusa.stone.nativeapp.motor.MotorNative { *; }
-keep interface com.zirakusa.stone.nativeapp.motor.MotorNative$Listener { *; }
-keepclassmembers class * implements com.zirakusa.stone.nativeapp.motor.MotorNative$Listener {
    boolean onProgress(long);
    void onCover(byte[]);
}
