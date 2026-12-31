# L'IA appelle ces classes par leur nom depuis son code natif : ne rien retirer ni renommer.
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.google.gson.** { *; }
-dontobfuscate
# Annotation utile seulement à la compilation d’une bibliothèque du SDK de Claude.
-dontwarn com.google.auto.value.AutoValue
