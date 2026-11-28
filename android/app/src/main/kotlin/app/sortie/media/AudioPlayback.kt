package app.sortie.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** What [AudioPlayback] needs from a media player. Every call may throw. */
interface AudioEngine {
    fun prepare(path: String, onPrepared: () -> Unit, onCompletion: () -> Unit, onError: () -> Unit)
    fun start()
    fun pause()
    fun seekTo(ms: Int)
    val positionMs: Int
    val durationMs: Int
    fun release()
}

/** Audio focus: [request] is false when playing is not allowed now; [onLoss] asks to pause. */
interface AudioFocus {
    fun request(onLoss: () -> Unit): Boolean
    fun abandon()
}

/**
 * Plays one file. Preparing is asynchronous and every failure ends in [State.FAILED] instead of an
 * exception. Main thread only. Call [release] when done.
 */
class AudioPlayback(private val path: String, private val focus: AudioFocus, private val newEngine: () -> AudioEngine) {
    enum class State { IDLE, PREPARING, PLAYING, PAUSED, FAILED }

    var state by mutableStateOf(State.IDLE)
        private set
    var positionMs by mutableIntStateOf(0)
        private set
    var durationMs by mutableIntStateOf(0)
        private set

    private var engine: AudioEngine? = null

    /** Play or pause; after a failure it tries again. */
    fun toggle() {
        when (state) {
            State.IDLE, State.FAILED -> load()
            State.PREPARING -> pause()
            State.PLAYING -> pause()
            State.PAUSED -> if (engine == null) load() else start()
        }
    }

    /** Stops the sound, keeping the position. While preparing, the file will not start by itself. */
    fun pause() {
        when (state) {
            State.PLAYING -> attempt {
                it.pause()
                positionMs = it.positionMs
                state = State.PAUSED
                focus.abandon()
            }
            State.PREPARING -> release()
            else -> {}
        }
    }

    fun seekTo(ms: Int) {
        if (state != State.PLAYING && state != State.PAUSED) return
        val target = ms.coerceIn(0, durationMs)
        attempt {
            it.seekTo(target)
            positionMs = target
        }
    }

    /** Reads the current position; call it regularly while playing. */
    fun tick() {
        if (state == State.PLAYING) attempt { positionMs = it.positionMs }
    }

    fun release() {
        val e = engine
        engine = null
        if (e != null) {
            runCatching { e.release() }
            focus.abandon()
        }
        state = State.IDLE
        positionMs = 0
        durationMs = 0
    }

    private fun load() {
        release()
        state = State.PREPARING
        try {
            val e = newEngine()
            engine = e
            e.prepare(
                path,
                onPrepared = {
                    if (engine === e) {
                        attempt { durationMs = it.durationMs.coerceAtLeast(0) }
                        if (engine === e) start()
                    }
                },
                onCompletion = {
                    if (engine === e && state == State.PLAYING) {
                        state = State.PAUSED
                        positionMs = durationMs
                        focus.abandon()
                    }
                },
                onError = { if (engine === e) fail() },
            )
        } catch (_: Exception) {
            fail()
        }
    }

    private fun start() {
        if (!focus.request(::pause)) {
            state = State.PAUSED
            return
        }
        attempt {
            it.start()
            state = State.PLAYING
        }
    }

    private fun attempt(body: (AudioEngine) -> Unit) {
        val e = engine ?: return
        try {
            body(e)
        } catch (_: Exception) {
            fail()
        }
    }

    private fun fail() {
        release()
        state = State.FAILED
    }
}

/** [AudioEngine] over the platform [MediaPlayer]. */
class MediaPlayerEngine : AudioEngine {
    private val player = MediaPlayer()

    override fun prepare(path: String, onPrepared: () -> Unit, onCompletion: () -> Unit, onError: () -> Unit) {
        player.setAudioAttributes(playbackAttributes())
        player.setOnPreparedListener { onPrepared() }
        player.setOnCompletionListener { onCompletion() }
        player.setOnErrorListener { _, _, _ ->
            onError()
            true
        }
        player.setDataSource(path)
        player.prepareAsync()
    }

    override fun start() = player.start()
    override fun pause() = player.pause()
    override fun seekTo(ms: Int) = player.seekTo(ms)
    override val positionMs: Int get() = player.currentPosition
    override val durationMs: Int get() = player.duration
    override fun release() = player.release()
}

/** [AudioFocus] over the system [AudioManager]. */
class SystemAudioFocus(context: Context) : AudioFocus {
    private val manager = context.getSystemService(AudioManager::class.java)
    private var held: AudioFocusRequest? = null

    override fun request(onLoss: () -> Unit): Boolean {
        abandon()
        val r = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(playbackAttributes())
            .setOnAudioFocusChangeListener { if (it < 0) onLoss() }
            .build()
        if (manager.requestAudioFocus(r) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        held = r
        return true
    }

    override fun abandon() {
        held?.let { manager.abandonAudioFocusRequest(it) }
        held = null
    }
}

private fun playbackAttributes(): AudioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_MEDIA)
    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
    .build()
