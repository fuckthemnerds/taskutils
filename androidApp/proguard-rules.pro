-keepattributes *Annotation*,InnerClasses
-dontnote kotlinx.serialization.**

-keep,includedescriptorclasses class dev.taskutil.**$$serializer { *; }
-keepclassmembers class dev.taskutil.** {
    *** Companion;
}
-keepclasseswithmembers class dev.taskutil.** {
    kotlinx.serialization.KSerializer serializer(...);
}
