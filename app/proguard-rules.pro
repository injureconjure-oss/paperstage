-dontwarn **
-keep class app.paper.** { *; }
# распознавание речи: Vosk вызывает нативный код через JNA по именам классов и методов
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }
-keep class org.vosk.** { *; }
