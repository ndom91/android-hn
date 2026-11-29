# kotlinx.serialization, Glance and WorkManager ship their own consumer rules.

# sherpa-onnx's native code looks up its Kotlin config classes and fields by name over JNI,
# and its AAR ships no keep rules.
-keep class com.k2fsa.sherpa.onnx.** { *; }
