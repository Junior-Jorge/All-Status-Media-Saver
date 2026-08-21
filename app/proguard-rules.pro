# OkHttp e Okio trazem as suas próprias regras; estas cobrem os avisos residuais
# de classes opcionais (Conscrypt, BouncyCastle, Animal Sniffer) que não usamos.
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn org.codehaus.mojo.animal_sniffer.**

# Mantém os nomes das nossas exceções legíveis nos relatórios de crash da Play.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
