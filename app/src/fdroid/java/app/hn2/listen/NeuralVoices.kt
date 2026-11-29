package app.hn2.listen

import android.content.Context
import app.hn2.data.VoiceEngine

// The fdroid flavor leaves out sherpa-onnx, whose native libraries F-Droid can't build. These
// stand in for the full flavor's classes so shared code compiles; AppSettings never selects
// Piper or Kokoro in this flavor, and the voice settings hide their downloads.

object SherpaSpeechEngine {
    fun create(context: Context, engine: VoiceEngine, voice: String?): SpeechEngine =
        error("${engine.label} isn't included in this build")

    fun voices(context: Context, engine: VoiceEngine): List<VoiceOption> = emptyList()
}

object VoiceDownloadWorker {
    const val KEY_PROGRESS = "progress"
    const val KEY_ERROR = "error"

    fun workName(model: VoiceModel) = "voice-download-${model.name}"

    fun start(context: Context, model: VoiceModel) = Unit

    fun cancel(context: Context, model: VoiceModel) = Unit
}
