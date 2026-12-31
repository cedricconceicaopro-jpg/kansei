# L'IA appelle ces classes par leur nom depuis son code natif : ne rien retirer ni renommer.
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.google.gson.** { *; }
-dontobfuscate
