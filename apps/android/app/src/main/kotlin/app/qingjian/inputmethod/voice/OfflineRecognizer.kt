package app.qingjian.inputmethod.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import app.qingjian.inputmethod.R
import app.qingjian.inputmethod.core.BundledData
import app.qingjian.inputmethod.core.Native
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.log10
import kotlin.math.sqrt

/** X-ASR 直接从 APK 读模型。录音和识别各有一条线程，音频和结果只在这次输入期间留在内存。 */
internal class OfflineRecognizer(private val context: Context) : VoiceRecognizer {
    private class Utterance(val listener: VoiceRecognizer.Listener) {
        // 第一次载入模型比后续慢，保留最先说的内容；队列满时停止，避免静默丢字。
        val audio = ArrayBlockingQueue<FloatArray>(100)
        @Volatile var finishAtMs = Long.MAX_VALUE
        @Volatile var canceled = false
        @Volatile var decodeFailed = false
        @Volatile var captureDone = false
        @Volatile var captureError: Int? = null

        fun keepRecording(nowMs: Long): Boolean = !canceled && !decodeFailed && nowMs < finishAtMs

        fun discardAudio() {
            while (true) (audio.poll() ?: return).fill(0f)
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val captureWorker = Executors.newSingleThreadExecutor { Thread(it, "qingjian-voice-capture") }
    private val decoderWorker = Executors.newSingleThreadExecutor { Thread(it, "qingjian-voice-decode") }
    private var active: Utterance? = null
    private var closed = false

    // 只在识别线程读写。每段录音另开流，结束时销毁，模型可以留热。
    private var recognizer: OnlineRecognizer? = null
    private var corrector: Long? = null

    override val needsMicrophone = true
    override val available: Boolean by lazy {
        runCatching {
            context.assets.list(ASSET_DIR).orEmpty().toSet().containsAll(MODEL_FILES)
        }.getOrDefault(false)
    }

    override fun start(listener: VoiceRecognizer.Listener) {
        if (closed || active != null) return
        val utterance = Utterance(listener)
        active = utterance
        captureWorker.execute { capture(utterance) }
        decoderWorker.execute { recognize(utterance) }
    }

    override fun finish() {
        active?.takeIf { it.finishAtMs == Long.MAX_VALUE }?.let {
            it.finishAtMs = SystemClock.elapsedRealtime() + CAPTURE_TAIL_MS
        }
    }

    override fun cancel() {
        active?.let { utterance ->
            utterance.canceled = true
            main.removeCallbacksAndMessages(utterance)
            utterance.discardAudio()
        }
        active = null
    }

    fun close() {
        if (closed) return
        closed = true
        cancel()
        captureWorker.shutdown()
        decoderWorker.execute {
            recognizer?.release()
            recognizer = null
            corrector?.let(Native::destroyVoiceCorrector)
            corrector = null
        }
        decoderWorker.shutdown()
    }

    @SuppressLint("MissingPermission") // VoiceInput 已检查录音权限。
    private fun capture(utterance: Utterance) {
        var record: AudioRecord? = null
        val pcm = ShortArray(CHUNK_SAMPLES)
        try {
            if (!utterance.keepRecording(SystemClock.elapsedRealtime())) return
            val minSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
            val microphone = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, CHANNEL, ENCODING,
                maxOf(minSize, CHUNK_SAMPLES * 8),
            )
            record = microphone
            check(microphone.state == AudioRecord.STATE_INITIALIZED)
            if (!utterance.keepRecording(SystemClock.elapsedRealtime())) return
            microphone.startRecording()
            check(microphone.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            while (utterance.keepRecording(SystemClock.elapsedRealtime())) {
                val count = microphone.read(pcm, 0, pcm.size)
                check(count >= 0)
                if (count == 0) continue
                if (!enqueue(utterance, pcm, count)) break
                if (utterance.finishAtMs == Long.MAX_VALUE) {
                    val level = level(pcm, count)
                    post(utterance) { it.onLevel(level) }
                }
            }
            if (!utterance.canceled && !utterance.decodeFailed && utterance.captureError == null) {
                microphone.stop()
                // 停止采集后，把系统缓冲区里最后不足一块的真实音频也交给识别线程。
                while (!utterance.canceled && !utterance.decodeFailed) {
                    val count = microphone.read(pcm, 0, pcm.size, AudioRecord.READ_NON_BLOCKING)
                    if (count <= 0 || !enqueue(utterance, pcm, count)) break
                }
            }
        } catch (_: Exception) {
            utterance.captureError = R.string.voice_local_microphone_failed
        } finally {
            pcm.fill(0)
            record?.let { microphone ->
                runCatching {
                    if (microphone.recordingState == AudioRecord.RECORDSTATE_RECORDING) microphone.stop()
                }
                runCatching { microphone.release() }
            }
            utterance.captureDone = true
            if (utterance.canceled || utterance.decodeFailed) utterance.discardAudio()
        }
    }

    private fun enqueue(utterance: Utterance, pcm: ShortArray, count: Int): Boolean {
        if (utterance.canceled || utterance.decodeFailed) return false
        val samples = FloatArray(count) { pcm[it] / 32768f }
        if (utterance.audio.offer(samples)) return true
        samples.fill(0f)
        utterance.captureError = R.string.voice_local_busy
        return false
    }

    private fun recognize(utterance: Utterance) {
        var stream: OnlineStream? = null
        var firstSamples: FloatArray? = null
        try {
            // 等到有首包再载入模型。用户很快松手或录音失败时不用加载。
            firstSamples = nextAudio(utterance)
            if (firstSamples == null) {
                finishResult(utterance, "")
                return
            }
            if (utterance.canceled) return
            val model = getModel()
            val current = model.createStream()
            stream = current
            var preview = ""
            var samples: FloatArray? = firstSamples
            while (samples != null) {
                try {
                    if (utterance.canceled) return
                    current.acceptWaveform(samples, SAMPLE_RATE)
                } finally {
                    samples.fill(0f)
                }
                if (decode(model, current, utterance)) {
                    val text = model.getResult(current).text
                    if (text != preview) {
                        preview = text
                        post(utterance) { it.onPartial(text) }
                    }
                }
                samples = nextAudio(utterance)
            }
            if (utterance.canceled) return
            current.acceptWaveform(FloatArray(TAIL_SAMPLES), SAMPLE_RATE)
            current.inputFinished()
            decode(model, current, utterance)
            if (utterance.canceled) return
            val text = model.getResult(current).text.trim()
            val result = if (text.isNotEmpty() && utterance.captureError == null) correct(text) else text
            finishResult(utterance, result)
        } catch (_: Exception) {
            stopOnDecodeError(utterance)
        } catch (_: LinkageError) {
            stopOnDecodeError(utterance)
        } finally {
            firstSamples?.fill(0f)
            stream?.release()
            utterance.discardAudio()
        }
    }

    private fun correct(text: String): String = runCatching {
        val handle = corrector ?: Native.createVoiceCorrector(BundledData.ensure(context).path).also { corrector = it }
        if (handle == 0L) text else Native.correctVoice(handle, text) ?: text
    }.getOrDefault(text)

    private fun nextAudio(utterance: Utterance): FloatArray? {
        while (!utterance.canceled) {
            if (utterance.captureDone) return utterance.audio.poll()
            utterance.audio.poll(50L, TimeUnit.MILLISECONDS)?.let { return it }
        }
        return null
    }

    private fun getModel(): OnlineRecognizer = recognizer ?: OnlineRecognizer(
        context.assets,
        OnlineRecognizerConfig(
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "$ASSET_DIR/encoder.int8.onnx",
                    decoder = "$ASSET_DIR/decoder.onnx",
                    joiner = "$ASSET_DIR/joiner.int8.onnx",
                ),
                tokens = "$ASSET_DIR/tokens.txt",
                numThreads = 2,
                modelType = "zipformer2",
            ),
            enableEndpoint = false,
        ),
    ).also { recognizer = it }

    private fun decode(model: OnlineRecognizer, stream: OnlineStream, utterance: Utterance): Boolean {
        var decoded = false
        while (!utterance.canceled && model.isReady(stream)) {
            model.decode(stream)
            decoded = true
        }
        return decoded
    }

    private fun finishResult(utterance: Utterance, text: String) {
        post(utterance, terminal = true) { listener ->
            val error = utterance.captureError
            if (error == null) listener.onFinal(text) else listener.onError(context.getString(error))
        }
    }

    private fun stopOnDecodeError(utterance: Utterance) {
        if (utterance.canceled) return
        utterance.decodeFailed = true
        post(utterance, terminal = true) { it.onError(context.getString(R.string.voice_local_model_failed)) }
    }

    private fun post(
        utterance: Utterance,
        terminal: Boolean = false,
        action: (VoiceRecognizer.Listener) -> Unit,
    ) {
        if (utterance.canceled) return
        main.postAtTime({
            if (active === utterance) {
                if (terminal) active = null
                action(utterance.listener)
            }
        }, utterance, SystemClock.uptimeMillis())
    }

    private fun level(pcm: ShortArray, count: Int): Float {
        var squares = 0.0
        for (i in 0 until count) squares += pcm[i].toDouble() * pcm[i]
        val rms = sqrt(squares / count) / 32768.0
        val db = if (rms > 0) 20 * log10(rms) else -55.0
        return ((db + 55) / 40).toFloat().coerceIn(0f, 1f)
    }

    private companion object {
        const val ASSET_DIR = "speech"
        val MODEL_FILES = setOf("encoder.int8.onnx", "decoder.onnx", "joiner.int8.onnx", "tokens.txt")
        const val SAMPLE_RATE = 16_000
        const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
        const val CHUNK_SAMPLES = SAMPLE_RATE / 20
        const val CAPTURE_TAIL_MS = 180L
        const val TAIL_SAMPLES = SAMPLE_RATE / 4
    }
}
