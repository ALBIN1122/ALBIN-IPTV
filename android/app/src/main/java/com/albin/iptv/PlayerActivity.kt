package com.albin.iptv

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.load
import kotlin.math.abs

@SuppressLint("UnsafeOptInUsageError")
class PlayerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_INDEX = "index"
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
    }

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var buffering: ProgressBar
    private lateinit var error: TextView
    private lateinit var info: View
    private lateinit var infoName: TextView
    private lateinit var infoGroup: TextView
    private lateinit var infoLogo: ImageView
    private lateinit var favourites: Favourites

    private val queue get() = ChannelRepository.queue
    private var index = 0
    private val handler = Handler(Looper.getMainLooper())
    private val hideInfo = Runnable { info.visibility = View.GONE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (queue.isEmpty()) { finish(); return }
        setContentView(R.layout.activity_player)
        favourites = Favourites(this)

        playerView = findViewById(R.id.playerView)
        buffering = findViewById(R.id.buffering)
        error = findViewById(R.id.error)
        info = findViewById(R.id.info)
        infoName = findViewById(R.id.infoName)
        infoGroup = findViewById(R.id.infoGroup)
        infoLogo = findViewById(R.id.infoLogo)

        index = (savedInstanceState?.getInt(EXTRA_INDEX) ?: intent.getIntExtra(EXTRA_INDEX, 0))
            .coerceIn(0, queue.size - 1)

        hideSystemBars()
        setUpGestures()
    }

    override fun onStart() {
        super.onStart()
        if (queue.isEmpty()) return
        player = ExoPlayer.Builder(this).build().also { exo ->
            playerView.player = exo
            exo.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    buffering.visibility = if (state == Player.STATE_BUFFERING) View.VISIBLE else View.GONE
                    if (state == Player.STATE_READY) error.visibility = View.GONE
                }

                override fun onPlayerError(e: PlaybackException) {
                    if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                        exo.seekToDefaultPosition()
                        exo.prepare()
                        return
                    }
                    buffering.visibility = View.GONE
                    error.visibility = View.VISIBLE
                    showInfo()
                }
            })
        }
        play()
    }

    override fun onStop() {
        super.onStop()
        player?.release()
        player = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(EXTRA_INDEX, index)
    }

    private fun play() {
        val exo = player ?: return
        val channel = queue[index]
        error.visibility = View.GONE

        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(channel.userAgent ?: DEFAULT_USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(15000)
        channel.referrer?.let { http.setDefaultRequestProperties(mapOf("Referer" to it)) }

        val item = MediaItem.Builder().setUri(channel.url).apply {
            if (channel.url.contains(".m3u8", ignoreCase = true)) setMimeType(MimeTypes.APPLICATION_M3U8)
        }.build()

        exo.setMediaSource(DefaultMediaSourceFactory(http).createMediaSource(item))
        exo.prepare()
        exo.playWhenReady = true
        showInfo()
    }

    private fun changeChannel(step: Int) {
        if (queue.isEmpty()) return
        index = (index + step + queue.size) % queue.size
        play()
    }

    private fun showInfo() {
        val channel = queue[index]
        val star = if (favourites.contains(channel)) "  ★" else ""
        infoName.text = "${index + 1}.  ${channel.name}$star"
        infoGroup.text = channel.group
        infoLogo.load(channel.logo) {
            error(R.drawable.ic_tv)
            fallback(R.drawable.ic_tv)
        }
        info.visibility = View.VISIBLE
        handler.removeCallbacks(hideInfo)
        handler.postDelayed(hideInfo, 5000)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> { changeChannel(-1); return true }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> { changeChannel(1); return true }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_INFO,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> { showInfo(); return true }
            KeyEvent.KEYCODE_MENU -> {
                favourites.toggle(queue[index])
                showInfo()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setUpGestures() {
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                showInfo()
                return true
            }

            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (abs(velocityY) > abs(velocityX) && abs(velocityY) > 800) {
                    // Swipe up: next channel. Swipe down: previous channel.
                    changeChannel(if (velocityY < 0) 1 else -1)
                    return true
                }
                return false
            }
        })
        findViewById<View>(R.id.root).setOnTouchListener { _, event -> detector.onTouchEvent(event) }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}
