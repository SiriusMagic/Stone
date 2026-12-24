# El núcleo Rust (libstone_motor.so) llama a estos métodos por su nombre desde JNI.
-keep class com.zirakusa.stone.nativeapp.motor.MotorNative { *; }
# El avance de una conversión: Rust llama a onProgress por su nombre.
-keep interface com.zirakusa.stone.nativeapp.motor.MotorNative$Progress { *; }
-keepclassmembers class * implements com.zirakusa.stone.nativeapp.motor.MotorNative$Progress {
    boolean onProgress(int);
}
# jaudiotagger (LGPL 2.1, editar etiquetas): crea los cuerpos de los marcos por su nombre (reflexión). Se conserva
# entero y sin ofuscar, tal como se publica, para que se pueda sustituir por otra versión de la biblioteca.
-keep class org.jaudiotagger.** { *; }
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**
-dontwarn java.beans.**
