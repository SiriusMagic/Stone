# El núcleo Rust (libstone_motor.so) llama a estos métodos por su nombre desde JNI.
-keep class com.zirakusa.stone.nativeapp.motor.MotorNative { *; }
-keep class com.zirakusa.stone.nativeapp.motor.TagsNative { *; }
-keep class com.zirakusa.stone.nativeapp.motor.TogetherNative { *; }
# El avance de una conversión: Rust llama a onProgress por su nombre.
-keep interface com.zirakusa.stone.nativeapp.motor.MotorNative$Progress { *; }
-keepclassmembers class * implements com.zirakusa.stone.nativeapp.motor.MotorNative$Progress {
    boolean onProgress(int);
}
