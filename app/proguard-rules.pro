# kotlinx.serialization: los modelos que se guardan como JSON.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers @kotlinx.serialization.Serializable class com.mathyusolutions.calarmi.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.mathyusolutions.calarmi.**$$serializer { *; }

# Credential Manager (iniciar sesión con Google): el proveedor de Play Services se carga
# por reflexión. Regla recomendada en la guía de Credential Manager.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** {
  *;
}

# MediaPipe (reto «Flexiones»): el código nativo llama a clases y protos de Java por su
# nombre, y la biblioteca no trae reglas propias.
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**
# Flogger (el registro de MediaPipe) se busca a sí mismo en la pila por su nombre:
# renombrado, el modelo no arranca («no caller found on the stack»).
-keep class com.google.common.flogger.** { *; }
-dontwarn com.google.common.flogger.**
# LiteRT-LM se excluye (ver build.gradle.kts): solo lo usa el ImageEmbedder.
-dontwarn com.google.ai.edge.litertlm.**
