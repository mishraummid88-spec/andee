package net.kuafuai.andee.asr

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AndroidAsr(
    private val context: Context,
    private val listener: AsrEngine.Listener,
) : AsrEngine {
    override val finalWaitMs = 3000L
    override val silenceMs = 3000L
    private val main = Handler(Looper.getMainLooper())
    private val latch = CountDownLatch(1)
    private var rec: SpeechRecognizer? = null
    @Volatile private var done = false

    private fun words(b: Bundle?): String =
        b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

    private fun finish(deliver: () -> Unit) {
        if (done) return
        done = true
        deliver()
        latch.countDown()
    }

    override fun start(sampleRate: Int, channels: Int) {
        main.post {
            try {
                val r = SpeechRecognizer.createSpeechRecognizer(context)
                rec = r
                r.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) { listener.onReady() }
                    override fun onPartialResults(b: Bundle?) { if (!done) listener.onPartial(words(b)) }
                    override fun onResults(b: Bundle?) { finish { listener.onFinal(words(b)) } }
                    override fun onError(e: Int) {
                        finish {
                            if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) listener.onFinal("")
                            else listener.onError("speech error $e")
                        }
                    }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                r.startListening(
                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                )
            } catch (t: Throwable) {
                finish { listener.onError(t.message ?: "speech error") }
            }
        }
    }

    override fun sendAudio(pcm: ByteArray, isLast: Boolean) {}
    override fun endOfTurn(bySilence: Boolean) { main.post { rec?.stopListening() } }
    override fun waitFinished(timeoutMs: Long): Boolean = latch.await(timeoutMs, TimeUnit.MILLISECONDS)
    override fun close() {
        done = true
        main.post { rec?.destroy(); rec = null }
    }
}
