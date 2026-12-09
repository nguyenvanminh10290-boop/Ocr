package com.example.tts

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

interface TtsAudioPlayer {
    val playbackState: StateFlow<AudioPlaybackUiState>
    fun loadAndPlay(audioUrl: String)
    fun togglePlayPause()
    fun seekTo(positionMs: Long)
    fun replay()
    fun stop()
    fun release()
}

class Media3TtsAudioPlayer(
    context: Context
) : TtsAudioPlayer {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val exoPlayer: ExoPlayer = ExoPlayer.Builder(context.applicationContext).build()

    private val _playbackState = MutableStateFlow(AudioPlaybackUiState())
    override val playbackState: StateFlow<AudioPlaybackUiState> = _playbackState.asStateFlow()

    private var positionJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playbackState.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    _playbackState.update { it.copy(isPreparing = true, hasEnded = false) }
                }

                Player.STATE_READY -> {
                    val dur = exoPlayer.duration.coerceAtLeast(0L)
                    _playbackState.update {
                        it.copy(
                            isLoaded = true,
                            isPreparing = false,
                            hasEnded = false,
                            durationMs = dur,
                            playbackError = null
                        )
                    }
                }

                Player.STATE_ENDED -> {
                    val dur = exoPlayer.duration.coerceAtLeast(itPositionOrZero())
                    _playbackState.update {
                        it.copy(
                            isPreparing = false,
                            isPlaying = false,
                            hasEnded = true,
                            positionMs = dur,
                            durationMs = dur
                        )
                    }
                }

                Player.STATE_IDLE -> {
                    _playbackState.update { it.copy(isPreparing = false) }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _playbackState.update {
                it.copy(
                    isPreparing = false,
                    isPlaying = false,
                    playbackError = "Không thể phát tệp âm thanh (liên kết có thể đã hết hạn hoặc mất mạng)."
                )
            }
        }
    }

    init {
        exoPlayer.addListener(listener)
        positionJob = scope.launch {
            while (isActive) {
                if (_playbackState.value.isLoaded) {
                    val dur = exoPlayer.duration.coerceAtLeast(0L)
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    _playbackState.update { current ->
                        if (current.positionMs != pos || current.durationMs != dur) {
                            current.copy(
                                positionMs = pos,
                                durationMs = if (dur > 0L) dur else current.durationMs
                            )
                        } else {
                            current
                        }
                    }
                }
                delay(120L)
            }
        }
    }

    private fun itPositionOrZero(): Long = exoPlayer.currentPosition.coerceAtLeast(0L)

    override fun loadAndPlay(audioUrl: String) {
        _playbackState.value = AudioPlaybackUiState(
            isLoaded = true,
            isPreparing = true,
            isPlaying = false,
            playbackError = null
        )
        exoPlayer.setMediaItem(MediaItem.fromUri(audioUrl))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    override fun togglePlayPause() {
        if (!_playbackState.value.isLoaded) return
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0L)
            }
            exoPlayer.play()
        }
    }

    override fun seekTo(positionMs: Long) {
        if (!_playbackState.value.isLoaded) return
        val maxDur = exoPlayer.duration.coerceAtLeast(_playbackState.value.durationMs)
        val target = if (maxDur > 0L) positionMs.coerceIn(0L, maxDur) else positionMs.coerceAtLeast(0L)
        exoPlayer.seekTo(target)
        _playbackState.update {
            it.copy(positionMs = target, hasEnded = false)
        }
    }

    override fun replay() {
        if (!_playbackState.value.isLoaded) return
        exoPlayer.seekTo(0L)
        exoPlayer.playWhenReady = true
        exoPlayer.play()
        _playbackState.update { it.copy(positionMs = 0L, hasEnded = false, playbackError = null) }
    }

    override fun stop() {
        exoPlayer.stop()
        _playbackState.value = AudioPlaybackUiState()
    }

    override fun release() {
        positionJob?.cancel()
        exoPlayer.removeListener(listener)
        exoPlayer.release()
        scope.cancel()
    }
}
