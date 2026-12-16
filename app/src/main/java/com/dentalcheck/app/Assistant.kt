package com.dentalcheck.app

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

internal class Guidance(private val context: Context) {
    var voiceReady by mutableStateOf(false)
        private set
    private var tts: TextToSpeech? = null
    private val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 50) }.getOrNull()
    private val vibrator = context.getSystemService(Vibrator::class.java)

    fun start() {
        tts = runCatching {
            TextToSpeech(context) { status ->
                val engine = tts
                if (engine != null && status == TextToSpeech.SUCCESS) {
                    voiceReady = runCatching {
                        val voice = engine.voices?.firstOrNull {
                            it.locale.language == "ru" && !it.isNetworkConnectionRequired &&
                                "notInstalled" !in it.features.orEmpty()
                        }
                        voice != null && engine.setVoice(voice) == TextToSpeech.SUCCESS
                    }.getOrDefault(false)
                }
            }
        }.getOrNull()
    }

    fun say(words: String, done: Boolean = false) {
        if (done && vibrator?.hasVibrator() == true) {
            vibrator.vibrate(VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE))
        }
        if (!voiceReady || tts?.speak(words, TextToSpeech.QUEUE_FLUSH, null, "guidance") != TextToSpeech.SUCCESS) {
            tone?.startTone(if (done) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_BEEP, 125)
        }
    }

    fun stop() { tts?.stop(); tone?.stopTone() }
    fun close() { stop(); tts?.shutdown(); tts = null; tone?.release() }
}

@Composable
internal fun rememberGuidance(session: ScanSession): Guidance {
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    val guidance = remember(context,owner) { Guidance(context) }
    DisposableEffect(guidance) {
        guidance.start()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) guidance.stop()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); guidance.close() }
    }
    LaunchedEffect(session.sound) { if (!session.sound) guidance.stop() }
    return guidance
}

@Composable
internal fun VoiceToggle(session: ScanSession) {
    RoundAction(if (session.sound) R.drawable.ic_sound else R.drawable.ic_mute,
        if (session.sound) "Отключить звук" else "Включить звук",
        { session.sound = !session.sound }, Ink, if (session.sound) Mint else Color.White)
}

@Composable
internal fun CueEffect(sound: Boolean, guidance: Guidance, cue: Cue?, camera: Boolean) {
    LaunchedEffect(cue, sound, guidance) {
        if (cue == null || !sound) return@LaunchedEffect
        delay(300)
        val message = if (camera) cue.text else when (cue) {
            Cue.Hold -> "Кадр устойчив"
            Cue.Dark -> "Темно"
            Cue.Glare -> "Есть блики"
            else -> cue.text
        }
        guidance.say(message)
    }
}
