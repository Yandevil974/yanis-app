package com.yanis.arc.ui.hud

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.yanis.arc.R

/** Vidéo locale muette, en boucle. TextureView conserve les superpositions et les gestes Compose. */
internal class HologramVideoView(
    context: Context,
    private val owner: LifecycleOwner,
    private val onReadyChanged: (Boolean) -> Unit
) : TextureView(context), TextureView.SurfaceTextureListener, DefaultLifecycleObserver {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var prepared = false
    private var videoWidth = 0
    private var videoHeight = 0

    init {
        isOpaque = false
        isClickable = false
        isFocusable = false
        contentDescription = "YANIS"
        surfaceTextureListener = this
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        owner.lifecycle.addObserver(this)
        if (isAvailable && player == null) surfaceTexture?.let { openVideo(it) }
    }

    override fun onDetachedFromWindow() {
        owner.lifecycle.removeObserver(this)
        closeVideo()
        super.onDetachedFromWindow()
    }

    override fun onStart(owner: LifecycleOwner) {
        if (prepared) runCatching { player?.start() }.onFailure { closeVideo() }
    }

    override fun onStop(owner: LifecycleOwner) {
        if (prepared) runCatching { player?.pause() }
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        if (player == null) openVideo(texture)
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = fitVideo()
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        closeVideo()
        return true
    }

    private fun openVideo(texture: SurfaceTexture) {
        val output = Surface(texture)
        surface = output
        val media = MediaPlayer()
        player = media
        try {
            media.setSurface(output)
            media.setVolume(0f, 0f)
            media.isLooping = true
            media.setDataSource(context, Uri.parse("android.resource://${context.packageName}/${R.raw.hologramme_boucle}"))
            media.setOnVideoSizeChangedListener { _, width, height ->
                videoWidth = width
                videoHeight = height
                fitVideo()
            }
            media.setOnPreparedListener {
                if (player !== media) return@setOnPreparedListener
                prepared = true
                videoWidth = media.videoWidth
                videoHeight = media.videoHeight
                fitVideo()
                if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    runCatching { media.start() }.onFailure { closeVideo() }
                }
                if (player === media) onReadyChanged(true)
            }
            media.setOnErrorListener { _, _, _ ->
                if (player === media) closeVideo()
                true
            }
            media.prepareAsync()
        } catch (_: Exception) {
            closeVideo()
        }
    }

    private fun fitVideo() {
        if (width <= 0 || height <= 0 || videoWidth <= 0 || videoHeight <= 0) return
        val (sx, sy) = HologramVideoSizing.fit(width, height, videoWidth, videoHeight)
        setTransform(Matrix().apply { setScale(sx, sy, width / 2f, height / 2f) })
    }

    private fun closeVideo() {
        prepared = false
        val old = player
        player = null
        runCatching { old?.reset() }
        runCatching { old?.release() }
        surface?.release()
        surface = null
        onReadyChanged(false)
    }
}
