```kotlin
package com.ultron.ai

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale

class UltronVoiceManager(
    private val context: Context,
    private val onListeningChanged: (Boolean) -> Unit,
    private val onPartialText: (String) -> Unit,
    private val onFinalCommand: (String) -> Unit,
    private val onErrorMsg: (String) -> Unit,
    private val onVoiceReady: (String) -> Unit = {},
    private val onWakeWordTriggered: (() -> Unit)? = null
) : TextToSpeech.OnInitListener {
  private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val mainHandler = Handler(Looper.getMainLooper())

    var languageTag: String = "hi-IN"
    var wakeWordOnlyMode: Boolean = false
    var isSpeakingNow: Boolean = false
        private set

    private var wakeTriggeredInSession = false
    private var onSpeakDoneCallback: (() -> Unit)? = null

    private var availableMaleVoices: List<Voice> = emptyList()
    private var currentMaleVoiceIndex = 0
    var activeVoiceLabel: String = "Default Male"
        private set

    private val knownMaleTokens = listOf(
        "hid", "hie", "end", "ene", "iom", "iol", "tpd", "sfg", "gbd", "rjs", "fis", "male"
    )

    init {
        tts = TextToSpeech(context.applicationContext, this)
    }
    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            selectBestMaleVoice()
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    isSpeakingNow = true
                }

                override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                        isSpeakingNow = false
                        val cb = onSpeakDoneCallback
                        onSpeakDoneCallback = null
                        cb?.invoke()
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        isSpeakingNow = false
                        val cb = onSpeakDoneCallback
                        onSpeakDoneCallback = null
                        cb?.invoke()
                    }
                }
            })
            } else {
            onVoiceReady("TTS Unavailable (Deep Fallback)")
        }
    }

    private fun selectBestMaleVoice() {
        val engine = tts ?: return
        val voices = try { engine.voices?.toList().orEmpty() } catch (_: Exception) { emptyList() }

        val candidates = voices.filter { v ->
            val n = v.name.lowercase(Locale.ROOT)
            val lang = v.locale.language.lowercase(Locale.ROOT)
            val isSupportedLang = lang == "hi" || lang == "en"
            val looksFemale = n.contains("female") || n.contains("-hia-") || n.contains("-hic-") || n.contains("-ena-") || n.contains("-enc-")
            val looksMale = knownMaleTokens.any { token -> n.contains(token) }
            isSupportedLang && looksMale && !looksFemale
        }.sortedWith(
            compareByDescending<Voice> { !it.isNetworkConnectionRequired }
                .thenByDescending { it.locale.country.equals("IN", ignoreCase = true) }
                .thenByDescending { it.locale.language.equals("hi", ignoreCase = true) }
        )
        availableMaleVoices = candidates
        if (candidates.isNotEmpty()) {
            applyMaleVoice(0)
        } else {
            engine.language = Locale("en", "IN")
            engine.setPitch(0.80f)
            engine.setSpeechRate(1.10f)
            activeVoiceLabel = "Deep Male (en-IN Fallback)"
            onVoiceReady(activeVoiceLabel)
        }
    }

    fun cycleMaleVoice(): String {
        if (availableMaleVoices.isEmpty()) {
            selectBestMaleVoice()
            speak("Ultron male voice active hai.")
            return activeVoiceLabel
        }
        currentMaleVoiceIndex = (currentMaleVoiceIndex + 1) % availableMaleVoices.size
        applyMaleVoice(currentMaleVoiceIndex)
        speak("Main Ultron hoon. Aawaz check.")
        return activeVoiceLabel
    }

    private fun applyMaleVoice(index: Int) {
        val voice = availableMaleVoices.getOrNull(index) ?: return
      tts?.voice = voice
        tts?.setPitch(0.84f)
        tts?.setSpeechRate(1.12f)
        activeVoiceLabel = "${voice.locale.toLanguageTag()} • ${voice.name.takeLast(14)}"
        onVoiceReady(activeVoiceLabel)
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        if (!ttsReady || text.isBlank()) {
            onDone?.invoke()
            return
        }
        onSpeakDoneCallback = onDone
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ultron_${System.currentTimeMillis()}")
    }

    fun stopSpeaking() {
        isSpeakingNow = false
        onSpeakDoneCallback = null
        try {
            tts?.stop()
        } catch (_: Exception) {}
    }

    fun playWakeChimeAndVibrate() {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85)
            tone.startTone(ToneGenerator.TONE_PROP_ACK, 120)
            mainHandler.postDelayed({
                try { tone.release() } catch (_: Exception) {}
            }, 220L)
        } catch (_: Exception) {}
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                v.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } catch (_: Exception) {}
    }

    fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onErrorMsg("Google Speech Recognition available nahi hai.")
            return
        }
        stopSpeaking()
        stopListeningInternal()
        wakeTriggeredInSession = false

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = onListeningChanged(true)
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() = onListeningChanged(false)

                override fun onError(error: Int) {
                    onListeningChanged(false)
                    if (wakeTriggeredInSession) return
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "NO_MATCH"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "TIMEOUT"
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "BUSY"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "PERMISSION_DENIED"
                        SpeechRecognizer.ERROR_AUDIO -> "AUDIO_ERROR"
                        else -> "ERROR_$error"
                    }
                    onErrorMsg(msg)
                }

                override fun onResults(results: Bundle?) {
                    onListeningChanged(false)
                    if (wakeTriggeredInSession) return
                    val best = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty().trim()
                    if (best.isBlank()) {
                        onErrorMsg("NO_MATCH")
                        return
                    }

                    if (wakeWordOnlyMode) {
                        if (UltronCommandEngine.containsWakeWord(best)) {
                            val remainder = UltronCommandEngine.stripWakeWord(best)
                            playWakeChimeAndVibrate()
                            if (remainder.isNotEmpty()) onFinalCommand(remainder)
                            else onWakeWordTriggered?.invoke()
                        } else {
                            onErrorMsg("NO_MATCH")
                        }
                        } else {
                        onFinalCommand(best)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()?.trim().orEmpty()
                    if (partial.isBlank()) return
                    onPartialText(partial)

                    if (wakeWordOnlyMode && !wakeTriggeredInSession && UltronCommandEngine.containsWakeWord(partial)) {
                        val remainder = UltronCommandEngine.stripWakeWord(partial)
                        if (remainder.isEmpty()) {
                            wakeTriggeredInSession = true
                            playWakeChimeAndVibrate()
                            stopListeningInternal()
                            onWakeWordTriggered?.invoke()
                        }
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 800L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 650L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1200L)
        }
        try {
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            onListeningChanged(false)
            onErrorMsg("MIC_START_FAIL")
        }
    }
    fun stopListening() {
        stopListeningInternal()
        onListeningChanged(false)
    }

    private fun stopListeningInternal() {
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {}
        speechRecognizer = null
    }

    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        stopListeningInternal()
        stopSpeaking()
        try {
            tts?.shutdown()
        } catch (_: Exception) {}
    }
}
```
