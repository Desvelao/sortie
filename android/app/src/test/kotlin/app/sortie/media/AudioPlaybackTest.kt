package app.sortie.media

import app.sortie.media.AudioPlayback.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPlaybackTest {
    private class Engine(val broken: Boolean = false) : AudioEngine {
        var prepared: () -> Unit = {}
        var completed: () -> Unit = {}
        var error: () -> Unit = {}
        var playing = false
        var released = false

        override fun prepare(path: String, onPrepared: () -> Unit, onCompletion: () -> Unit, onError: () -> Unit) {
            if (broken) throw java.io.IOException("unsupported")
            prepared = onPrepared
            completed = onCompletion
            error = onError
        }

        override fun start() { playing = true }
        override fun pause() { playing = false }
        override fun seekTo(ms: Int) { positionMs = ms }
        override var positionMs = 0
        override val durationMs = 60_000
        override fun release() { released = true; playing = false }
    }

    private class Focus(var grant: Boolean = true) : AudioFocus {
        var held = false
        var loss: () -> Unit = {}
        override fun request(onLoss: () -> Unit): Boolean {
            loss = onLoss
            held = grant
            return grant
        }
        override fun abandon() { held = false }
    }

    private val engines = ArrayList<Engine>()
    private val focus = Focus()
    private var broken = false
    private val playback = AudioPlayback("/a.mp3", focus) { Engine(broken).also { engines += it } }

    private fun play(): Engine {
        playback.toggle()
        return engines.last().also { it.prepared() }
    }

    @Test
    fun playsAfterPreparingThenPausesAndResumes() {
        playback.toggle()
        assertEquals(State.PREPARING, playback.state)
        val e = engines.single()
        e.prepared()
        assertEquals(State.PLAYING, playback.state)
        assertTrue(e.playing && focus.held)
        assertEquals(60_000, playback.durationMs)
        playback.toggle()
        assertEquals(State.PAUSED, playback.state)
        assertTrue(!e.playing && !focus.held)
        playback.toggle()
        assertTrue(e.playing && engines.size == 1)
    }

    @Test
    fun unplayableFileFailsInsteadOfThrowing() {
        broken = true
        playback.toggle()
        assertEquals(State.FAILED, playback.state)
        assertTrue(engines.single().released)
        broken = false
        play()
        assertEquals("a retry works", State.PLAYING, playback.state)
        engines.last().error()
        assertEquals(State.FAILED, playback.state)
        assertTrue(engines.last().released && !focus.held)
    }

    @Test
    fun pausingWhilePreparingNeverStartsTheSound() {
        playback.toggle()
        playback.pause() // the app went to the background
        engines.single().prepared()
        assertEquals(State.IDLE, playback.state)
        assertTrue(!engines.single().playing && engines.single().released)
    }

    @Test
    fun losingAudioFocusPauses() {
        val e = play()
        focus.loss()
        assertEquals(State.PAUSED, playback.state)
        assertTrue(!e.playing)
    }

    @Test
    fun refusedFocusStaysSilent() {
        focus.grant = false
        val e = play()
        assertEquals(State.PAUSED, playback.state)
        assertTrue(!e.playing)
    }

    @Test
    fun seekingIsClampedAndIgnoredWhenNotLoaded() {
        playback.seekTo(5_000)
        assertEquals(0, playback.positionMs)
        val e = play()
        playback.seekTo(90_000)
        assertEquals(60_000, e.positionMs)
        playback.seekTo(-1)
        assertEquals(0, playback.positionMs)
        e.positionMs = 1_234
        playback.tick()
        assertEquals(1_234, playback.positionMs)
    }

    @Test
    fun completionAndReleaseFreeTheFocus() {
        val e = play()
        e.completed()
        assertEquals(State.PAUSED, playback.state)
        assertEquals(60_000, playback.positionMs)
        assertTrue(!focus.held)
        playback.release()
        assertEquals(State.IDLE, playback.state)
        assertTrue(e.released)
    }
}
