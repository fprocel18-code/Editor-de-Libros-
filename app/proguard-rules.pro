# Keep Compose and Kotlin metadata/runtime classes intact under R8
-dontwarn kotlin.jvm.functions.**
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}
