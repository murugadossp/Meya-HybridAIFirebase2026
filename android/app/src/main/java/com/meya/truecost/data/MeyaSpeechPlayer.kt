package com.meya.truecost.data

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.generationConfig
import com.meya.truecost.domain.MeyaLanguage
import com.meya.truecost.domain.MeyaVoice
import com.meya.truecost.domain.SpeechScriptBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

/**
 * Hybrid streaming Text-to-Speech player for Meya Android.
 *
 * - Cloud path: Streams 24 kHz mono 16-bit PCM directly from Firebase AI Logic Gemini TTS
 *   (`gemini-3.8-flash-tts` / `gemini-3.1-flash-tts-preview`) into Android [AudioTrack] when
 *   [CloudConfig.isConfigured] and the user's `allowCloudAi` setting is enabled.
 * - Offline / Private fallback: Uses Android's built-in on-device [TextToSpeech] when Cloud AI
 *   is turned off, Firebase is unconfigured, or streaming fails.
 */
@OptIn(PublicPreviewAPI::class)
class MeyaSpeechPlayer(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        private const val TAG = "MeyaSpeechPlayer"
        private const val SAMPLE_RATE = 24_000
        val ttsModels: List<String> = listOf(
            "gemini-3.8-flash-tts",
            "gemini-3.1-flash-tts-preview"
        )
    }

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _activeSourceLabel = MutableStateFlow<String?>(null)
    val activeSourceLabel: StateFlow<String?> = _activeSourceLabel.asStateFlow()

    private var activeJob: Job? = null
    @Volatile
    private var activeTrack: AudioTrack? = null
    private var localTts: TextToSpeech? = null
    @Volatile
    private var localTtsReady = false
    @Volatile
    private var playbackToken: Long = 0L
    @Volatile
    private var activeUtteranceId: String? = null

    fun speak(
        plainScript: String,
        voice: MeyaVoice,
        allowCloudAi: Boolean,
        language: MeyaLanguage = MeyaLanguage.ENGLISH,
        englishFallbackScript: String = plainScript
    ) {
        stop()
        if (plainScript.isBlank()) return
        val token = ++playbackToken

        activeJob = scope.launch {
            _isSpeaking.value = true
            try {
                if (allowCloudAi && CloudConfig.isConfigured) {
                    _activeSourceLabel.value = "☁ Gemini TTS (${voice.voiceName} · ${language.displayName})"
                    val streamed = tryStreamGeminiTts(
                        prompt = SpeechScriptBuilder.withDirectorCue(plainScript, language),
                        voice = voice,
                        language = language,
                        token = token
                    )
                    if (streamed) return@launch
                }
                if (token != playbackToken) return@launch
                // Private / Offline / Unconfigured fallback: strictly offline Android TextToSpeech voice
                _activeSourceLabel.value = "● On-device voice"
                speakOnDevice(plainScript, englishFallbackScript, token, language)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Speech playback failed: ${e.message}")
                if (token == playbackToken) {
                    _isSpeaking.value = false
                    _activeSourceLabel.value = null
                }
            }
        }
    }

    private suspend fun tryStreamGeminiTts(
        prompt: String,
        voice: MeyaVoice,
        language: MeyaLanguage,
        token: Long
    ): Boolean = withContext(Dispatchers.IO) {
        val ai = Firebase.ai(
            backend = GenerativeBackend.agentPlatform(),
            useLimitedUseAppCheckTokens = true
        )
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.AUDIO)
            speechConfig = SpeechConfig(
                voice = Voice(voice.voiceName),
                languageCode = language.bcp47
            )
        }

        for (modelName in ttsModels) {
            var track: AudioTrack? = null
            try {
                val model = ai.generativeModel(modelName = modelName, generationConfig = config)
                val minBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)

                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                activeTrack = track
                track.play()

                var receivedAudio = false
                model.generateContentStream(prompt).collect { chunk ->
                    chunk.candidates.firstOrNull()?.content?.parts?.forEach { part ->
                        if (part is InlineDataPart && part.mimeType.startsWith("audio/")) {
                            val bytes = part.inlineData
                            if (bytes.isNotEmpty()) {
                                if (!receivedAudio) {
                                    Log.i(TAG, "Streaming Gemini TTS ($modelName): mime=${part.mimeType}, firstChunk=${bytes.size}B")
                                }
                                receivedAudio = true
                                track.write(bytes, 0, bytes.size)
                            }
                        }
                    }
                }
                if (receivedAudio) {
                    if (token == playbackToken) {
                        // Allow AudioTrack MODE_STREAM ring buffer to drain cleanly before release so tail audio isn't clipped.
                        runCatching { track.stop() }
                        kotlinx.coroutines.delay(250)
                        if (token == playbackToken) {
                            _isSpeaking.value = false
                            _activeSourceLabel.value = null
                        }
                    }
                    return@withContext true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Gemini TTS ($modelName) failed: ${e.message}")
            } finally {
                runCatching {
                    track?.stop()
                    track?.release()
                }
                if (activeTrack === track) activeTrack = null
            }
        }
        false
    }

    private enum class OfflineVoiceMatch { MATCHED_TARGET, FALLBACK_ENGLISH, NONE }

    private fun speakOnDevice(
        text: String,
        englishFallbackText: String,
        token: Long,
        language: MeyaLanguage = MeyaLanguage.ENGLISH
    ) {
        if (token != playbackToken) return
        val utteranceId = UUID.randomUUID().toString()
        activeUtteranceId = utteranceId
        val existing = localTts
        if (existing != null && localTtsReady) {
            val match = selectOfflineVoice(existing, language)
            if (match == OfflineVoiceMatch.NONE) {
                if (activeUtteranceId == utteranceId) {
                    _isSpeaking.value = false
                    _activeSourceLabel.value = null
                }
                return
            }
            val spokenText = if (match == OfflineVoiceMatch.FALLBACK_ENGLISH) englishFallbackText else text
            if (existing.speak(spokenText, TextToSpeech.QUEUE_FLUSH, null, utteranceId) == TextToSpeech.ERROR) {
                if (activeUtteranceId == utteranceId) {
                    _isSpeaking.value = false
                    _activeSourceLabel.value = null
                }
            }
            return
        }
        // Shut down any prior unready TextToSpeech instance before creating a new one to avoid leaking engine bindings.
        runCatching { localTts?.shutdown() }
        localTts = null
        localTtsReady = false
        var created: TextToSpeech? = null
        created = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                localTtsReady = true
                val engine = created ?: return@TextToSpeech
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) {
                        if (id != null && id == activeUtteranceId) {
                            _isSpeaking.value = false
                            _activeSourceLabel.value = null
                        }
                    }
                    @Deprecated("Deprecated in Android API")
                    override fun onError(id: String?) {
                        if (id != null && id == activeUtteranceId) {
                            _isSpeaking.value = false
                            _activeSourceLabel.value = null
                        }
                    }
                })
                if (token != playbackToken || activeUtteranceId != utteranceId) return@TextToSpeech
                val match = selectOfflineVoice(engine, language)
                if (match == OfflineVoiceMatch.NONE) {
                    _isSpeaking.value = false
                    _activeSourceLabel.value = null
                    return@TextToSpeech
                }
                val spokenText = if (match == OfflineVoiceMatch.FALLBACK_ENGLISH) englishFallbackText else text
                if (engine.speak(spokenText, TextToSpeech.QUEUE_FLUSH, null, utteranceId) == TextToSpeech.ERROR) {
                    if (activeUtteranceId == utteranceId) {
                        _isSpeaking.value = false
                        _activeSourceLabel.value = null
                    }
                }
            } else if (activeUtteranceId == utteranceId) {
                _isSpeaking.value = false
                _activeSourceLabel.value = null
            }
        }
        localTts = created
    }

    /** Selects an offline-only Android TTS voice (preferring the user's chosen language / en-IN) and verifies setVoice succeeded. */
    private fun selectOfflineVoice(engine: TextToSpeech, language: MeyaLanguage): OfflineVoiceMatch {
        val offlineVoices = runCatching {
            engine.voices?.filter { !it.isNetworkConnectionRequired }.orEmpty()
        }.getOrDefault(emptyList())
        val targetVoice = if (language == MeyaLanguage.ENGLISH) {
            offlineVoices.firstOrNull { it.locale.language == "en" && it.locale.country.equals("IN", ignoreCase = true) }
                ?: offlineVoices.firstOrNull { it.locale.language == "en" }
        } else {
            offlineVoices.firstOrNull { it.locale.language == language.isoLang }
        }
        if (targetVoice != null && runCatching { engine.setVoice(targetVoice) == TextToSpeech.SUCCESS }.getOrDefault(false)) {
            return OfflineVoiceMatch.MATCHED_TARGET
        }
        if (language != MeyaLanguage.ENGLISH) {
            val enVoice = offlineVoices.firstOrNull { it.locale.language == "en" && it.locale.country.equals("IN", ignoreCase = true) }
                ?: offlineVoices.firstOrNull { it.locale.language == "en" }
            if (enVoice != null && runCatching { engine.setVoice(enVoice) == TextToSpeech.SUCCESS }.getOrDefault(false)) {
                return OfflineVoiceMatch.FALLBACK_ENGLISH
            }
        }
        return OfflineVoiceMatch.NONE
    }

    fun stop() {
        playbackToken++
        activeUtteranceId = null
        activeJob?.cancel()
        activeJob = null
        runCatching {
            activeTrack?.pause()
            activeTrack?.flush()
            activeTrack?.stop()
            activeTrack?.release()
        }
        activeTrack = null
        runCatching { localTts?.stop() }
        _isSpeaking.value = false
        _activeSourceLabel.value = null
    }

    fun release() {
        stop()
        runCatching { localTts?.shutdown() }
        localTts = null
        localTtsReady = false
    }
}
