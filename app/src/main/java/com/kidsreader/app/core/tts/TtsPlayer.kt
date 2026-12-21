package com.kidsreader.app.core.tts

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 朗读播放状态。 */
enum class TtsPlaybackState { IDLE, PLAYING, PAUSED }

/**
 * 仅封装 Android 系统 [TextToSpeech] 的朗读播放器：
 * - 不接云 TTS、不下载模型、不新增任何权限、不打印正文日志；
 * - 朗读文本由 [TtsSegmenter] 按语言分块：中文块 `setLanguage(Locale.CHINA)`，英文块 `setLanguage(Locale.US)`；
 *   上一块 onDone 后才入队下一块，保证块边界处的语言切换稳定生效（不依赖各厂商引擎对排队 utterance 语言的处理差异）；
 * - 高亮区间完全来自系统回调 [UtteranceProgressListener.onRangeStart] 的 [start, end)，不做任何进度估算；
 * - 系统 TextToSpeech 没有公开 pause API：暂停 = `stop()` 并记住当前高亮起点，继续时从该偏移截断重读；
 * - 播放中调节语速/音调时，会从当前位置以新参数重读当前块，保证立即生效；
 * - 引擎缺失 / 未安装对应语言语音数据时进入 IDLE，并通过 [errorMessage] 提示「请在系统设置中安装语音数据」，不崩溃；
 * - 所有可变状态只在主线程变更（系统回调统一 post 到主线程），通过 StateFlow 暴露给 Compose。
 */
class TtsPlayer(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(TtsPlaybackState.IDLE)
    val state: StateFlow<TtsPlaybackState> = _state.asStateFlow()

    private val _highlight = MutableStateFlow<TtsHighlight?>(null)
    val highlight: StateFlow<TtsHighlight?> = _highlight.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var tts: TextToSpeech? = null
    private var ready = false
    private var initializing = false
    private var initGeneration = 0

    private var rate = DEFAULT_RATE
    private var pitch = DEFAULT_PITCH

    /** 当前全文的语言分块（全文坐标）。 */
    private var chunks: List<TtsChunk> = emptyList()

    /** 本次会话实际要读的子队列（从暂停/调速位置截断后的分块，start 仍为全文坐标）。 */
    private var queue: List<TtsChunk> = emptyList()
    private var queueIndex = -1
    private var activeUtteranceId: String? = null
    private var currentChunkStart = -1
    private var resumeOffset = 0
    private var pendingStart = false
    private var session = 0

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) {
            mainHandler.post { handleDone(utteranceId) }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            mainHandler.post { handleError(utteranceId) }
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            mainHandler.post { handleError(utteranceId) }
        }

        override fun onStop(utteranceId: String?, interrupted: Boolean) {
            // stop()/pause()/shutdown() 已经同步更新了状态，这里无需处理
        }

        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            mainHandler.post { handleRange(utteranceId, start, end) }
        }
    }

    // ---------- 对外接口 ----------

    /**
     * 从头播放 [text]。text 必须是「朗读纯文本」：[com.kidsreader.app.core.layout.AnnotatedDocument.speechText]，
     * 只包含正文（不含任何拼音/音标标注）。init 未完成时先记为待播，初始化成功后再入队。
     * @param defaultLanguage 全文没有任何可判定语言的字符（如纯数字）时使用的 Locale
     */
    fun play(text: String, defaultLanguage: TtsLanguage = TtsLanguage.ZH) {
        if (text.isBlank()) return
        val segs = TtsSegmenter.segment(text, defaultLanguage)
        if (segs.isEmpty()) return
        _errorMessage.value = null
        session++
        activeUtteranceId = null
        queueIndex = -1
        currentChunkStart = -1
        chunks = segs
        queue = emptyList()
        resumeOffset = 0
        _highlight.value = null
        _state.value = TtsPlaybackState.PLAYING
        if (ready && tts != null) {
            startFromOffset(0)
        } else {
            pendingStart = true
            ensureInitialized()
        }
    }

    /** 暂停：停止发声并记住当前高亮起点，状态变为 PAUSED。 */
    fun pause() {
        if (_state.value != TtsPlaybackState.PLAYING) return
        val lastEnd = chunks.lastOrNull()?.end ?: 0
        val position = _highlight.value?.start ?: currentChunkStart
        resumeOffset = if (position >= 0) position.coerceIn(0, lastEnd) else 0
        session++
        activeUtteranceId = null
        pendingStart = false
        runCatching { tts?.stop() }
        _state.value = TtsPlaybackState.PAUSED
    }

    /** 继续：从暂停时的高亮起点重新分块朗读。 */
    fun resume() {
        if (_state.value != TtsPlaybackState.PAUSED) return
        if (chunks.isEmpty()) {
            _state.value = TtsPlaybackState.IDLE
            return
        }
        _errorMessage.value = null
        session++
        activeUtteranceId = null
        _state.value = TtsPlaybackState.PLAYING
        if (ready && tts != null) {
            startFromOffset(resumeOffset)
        } else {
            pendingStart = true
            ensureInitialized()
        }
    }

    /** 停止：回到 IDLE 并清空高亮（不释放引擎，可立即再次调用 [play]）。 */
    fun stop() {
        session++
        activeUtteranceId = null
        pendingStart = false
        queueIndex = -1
        currentChunkStart = -1
        resumeOffset = 0
        runCatching { tts?.stop() }
        _state.value = TtsPlaybackState.IDLE
        _highlight.value = null
    }

    /** 释放系统 TTS 引擎（退出阅读页 / 切后台时调用）。释放后再次 [play] 会按需重新初始化。 */
    fun shutdown() {
        session++
        initGeneration++
        activeUtteranceId = null
        pendingStart = false
        queueIndex = -1
        currentChunkStart = -1
        resumeOffset = 0
        chunks = emptyList()
        queue = emptyList()
        val engine = tts
        tts = null
        ready = false
        initializing = false
        _state.value = TtsPlaybackState.IDLE
        _highlight.value = null
        if (engine != null) {
            runCatching { engine.setOnUtteranceProgressListener(null) }
            runCatching { engine.stop() }
            runCatching { engine.shutdown() }
        }
    }

    /** 设置语速（0.5~2.0，默认 1.0）。播放中调用会从当前位置以新语速重读当前块。 */
    fun setRate(rate: Float) {
        val r = rate.coerceIn(MIN_RATE, MAX_RATE)
        if (this.rate == r) return
        this.rate = r
        runCatching { tts?.setSpeechRate(r) }
        restartIfPlaying()
    }

    /** 设置音调（0.5~2.0，默认 1.0）。播放中调用会从当前位置以新音调重读当前块。 */
    fun setPitch(pitch: Float) {
        val p = pitch.coerceIn(MIN_RATE, MAX_RATE)
        if (this.pitch == p) return
        this.pitch = p
        runCatching { tts?.setPitch(p) }
        restartIfPlaying()
    }

    /** 是否正在朗读（含正在初始化/排队）。 */
    fun isSpeaking(): Boolean = _state.value == TtsPlaybackState.PLAYING || tts?.isSpeaking == true

    fun clearError() {
        _errorMessage.value = null
    }

    // ---------- 内部实现（全部运行在主线程） ----------

    private fun ensureInitialized() {
        if (ready || initializing) return
        initializing = true
        val generation = ++initGeneration
        val created = try {
            TextToSpeech(appContext) { status ->
                mainHandler.post { handleInit(generation, status) }
            }
        } catch (_: Exception) {
            null
        }
        if (created == null) {
            initializing = false
            pendingStart = false
            _state.value = TtsPlaybackState.IDLE
            _highlight.value = null
            _errorMessage.value = MSG_ENGINE_MISSING
            return
        }
        tts = created
        runCatching { created.setOnUtteranceProgressListener(progressListener) }
    }

    private fun handleInit(generation: Int, status: Int) {
        if (generation != initGeneration) return
        initializing = false
        if (status == TextToSpeech.SUCCESS && tts != null) {
            ready = true
            runCatching { tts?.setSpeechRate(rate) }
            runCatching { tts?.setPitch(pitch) }
            if (pendingStart) {
                pendingStart = false
                startFromOffset(resumeOffset)
            }
        } else {
            val engine = tts
            tts = null
            ready = false
            pendingStart = false
            runCatching { engine?.shutdown() }
            _state.value = TtsPlaybackState.IDLE
            _highlight.value = null
            _errorMessage.value = MSG_ENGINE_MISSING
        }
    }

    private fun startFromOffset(offset: Int) {
        val engine = tts
        if (!ready || engine == null) {
            pendingStart = false
            _state.value = TtsPlaybackState.IDLE
            return
        }
        val q = TtsSegmenter.remaining(chunks, offset)
        if (q.isEmpty()) {
            finishPlayback()
            return
        }
        queue = q
        queueIndex = -1
        activeUtteranceId = null
        resumeOffset = offset
        _state.value = TtsPlaybackState.PLAYING
        speakChunk(0, engine)
    }

    private fun speakChunk(index: Int, engine: TextToSpeech) {
        if (index >= queue.size) {
            finishPlayback()
            return
        }
        val chunk = queue[index]
        // 每块朗读前切换 Locale：中文 Locale.CHINA / 英文 Locale.US
        val langResult = try {
            engine.setLanguage(chunk.language.locale)
        } catch (_: Exception) {
            TextToSpeech.LANG_NOT_SUPPORTED
        }
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            failMissingLanguage(chunk.language)
            return
        }
        queueIndex = index
        currentChunkStart = chunk.start
        val id = "$UTTERANCE_PREFIX${session}_$index"
        activeUtteranceId = id
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val mode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val ret = try {
            engine.speak(chunk.text, mode, params, id)
        } catch (_: Exception) {
            TextToSpeech.ERROR
        }
        if (ret == TextToSpeech.ERROR) {
            activeUtteranceId = null
            _state.value = TtsPlaybackState.IDLE
            _highlight.value = null
            _errorMessage.value = MSG_SPEAK_FAILED
        }
    }

    private fun handleRange(utteranceId: String?, start: Int, end: Int) {
        if (utteranceId == null || utteranceId != activeUtteranceId) return
        if (_state.value != TtsPlaybackState.PLAYING) return
        val chunk = queue.getOrNull(queueIndex) ?: return
        val s = start.coerceIn(0, chunk.text.length)
        val e = end.coerceIn(s, chunk.text.length)
        if (e <= s) return
        val globalStart = chunk.start + s
        val globalEnd = chunk.start + e
        if (globalEnd > globalStart) _highlight.value = TtsHighlight(globalStart, globalEnd)
    }

    private fun handleDone(utteranceId: String?) {
        if (utteranceId == null || utteranceId != activeUtteranceId) return
        val engine = tts
        if (!ready || engine == null) {
            finishPlayback()
            return
        }
        activeUtteranceId = null
        val next = queueIndex + 1
        if (next < queue.size) {
            speakChunk(next, engine)
        } else {
            finishPlayback()
        }
    }

    private fun handleError(utteranceId: String?) {
        if (utteranceId == null || utteranceId != activeUtteranceId) return
        activeUtteranceId = null
        _state.value = TtsPlaybackState.IDLE
        _highlight.value = null
        _errorMessage.value = MSG_SPEAK_FAILED
    }

    private fun finishPlayback() {
        activeUtteranceId = null
        queueIndex = -1
        currentChunkStart = -1
        resumeOffset = 0
        _state.value = TtsPlaybackState.IDLE
        _highlight.value = null
    }

    private fun failMissingLanguage(language: TtsLanguage) {
        activeUtteranceId = null
        queueIndex = -1
        currentChunkStart = -1
        runCatching { tts?.stop() }
        _state.value = TtsPlaybackState.IDLE
        _highlight.value = null
        val langName = if (language == TtsLanguage.ZH) "中文" else "英文"
        _errorMessage.value =
            "未安装${langName}语音数据，请在系统设置中安装语音数据（系统设置 → 文字转语音 / TTS → 安装语音数据）。"
    }

    private fun restartIfPlaying() {
        if (_state.value != TtsPlaybackState.PLAYING) return
        if (!ready || chunks.isEmpty()) return
        val position = _highlight.value?.start ?: currentChunkStart
        if (position < 0) return
        session++
        activeUtteranceId = null
        runCatching { tts?.stop() }
        startFromOffset(position)
    }

    companion object {
        const val MIN_RATE = 0.5f
        const val MAX_RATE = 2.0f
        const val DEFAULT_RATE = 1.0f
        const val DEFAULT_PITCH = 1.0f
        const val MSG_ENGINE_MISSING =
            "未找到可用的系统语音引擎，请在系统设置中安装语音数据并开启文字转语音服务。"
        const val MSG_SPEAK_FAILED =
            "语音朗读失败，请重试；若仍失败请在系统设置中检查文字转语音引擎。"
        private const val UTTERANCE_PREFIX = "kidsreader_tts_"
    }
}
