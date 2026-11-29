# kotlinx.serialization, Glance and WorkManager ship their own consumer rules.

# sherpa-onnx's native code looks up its Kotlin config classes and fields by name over JNI,
# and its AAR ships no keep rules.
-keep class com.k2fsa.sherpa.onnx.** { *; }

# Room creates WorkManager's WorkDatabase_Impl through its no-argument constructor by reflection,
# and the Room version WorkManager pulls in doesn't keep it. Without this the app crashes at startup.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
