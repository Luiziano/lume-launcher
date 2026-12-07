# Regras do R8 para a Lume.
# Login com Google (Credential Manager): a implementação do Play Services é carregada por reflexão.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Mantém nomes de linha nos erros (ajuda a descobrir bugs).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
