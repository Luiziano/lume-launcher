# Regras do R8 para a Lume.
# Login com Google (Credential Manager): a implementação do Play Services é carregada por reflexão.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Mantém nomes de linha nos erros (ajuda a descobrir bugs).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Vosk (ouvir "Lume" offline) usa JNA: as classes são chamadas pelo código nativo.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class org.vosk.** { *; }
-dontwarn java.awt.**
