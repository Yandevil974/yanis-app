package com.yanis.arc.data

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.delay

/* ============================================================
   MODULE MUSIQUE — MediaSessionManager
   Contrôle le lecteur réellement actif (Spotify, YT Music, etc.)
   Nécessite l'accès aux notifications (même permission).
   ============================================================ */

@Immutable
data class MusicNow(
    val active: Boolean = false,
    val title: String = "AUCUNE SOURCE",
    val artist: String = "—",
    val album: String = "",
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val art: ImageBitmap? = null,
    val appPkg: String = ""
) {
    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    fun fmt(ms: Long): String {
        val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60)
    }
}

class MusicBridge(private val ctx: Context) {
    private fun controller(): MediaController? = runCatching {
        val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        val comp = ComponentName(ctx, YanisNotificationService::class.java)
        msm.getActiveSessions(comp).firstOrNull()
    }.getOrNull()

    fun snapshot(): MusicNow {
        val c = controller() ?: return MusicNow()
        val md = c.metadata
        val ps = c.playbackState
        val artBmp: Bitmap? = md?.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART)
        return MusicNow(
            active = md != null,
            title = md?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) ?: "AUCUNE SOURCE",
            artist = md?.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST) ?: "—",
            album = md?.getString(android.media.MediaMetadata.METADATA_KEY_ALBUM).orEmpty(),
            playing = ps?.state == PlaybackState.STATE_PLAYING,
            positionMs = ps?.position ?: 0L,
            durationMs = md?.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION) ?: 0L,
            art = artBmp?.asImageBitmap(),
            appPkg = c.packageName.orEmpty()
        )
    }

    fun playPause() = controller()?.transportControls?.let {
        if (controller()?.playbackState?.state == PlaybackState.STATE_PLAYING) it.pause() else it.play()
    }
    fun next() = controller()?.transportControls?.skipToNext()
    fun prev() = controller()?.transportControls?.skipToPrevious()
}

@Composable
fun rememberMusic(): Pair<State<MusicNow>, MusicBridge> {
    val ctx = LocalContext.current
    val bridge = remember { MusicBridge(ctx) }
    val state = remember { mutableStateOf(MusicNow()) }
    LaunchedEffect(Unit) {
        while (true) {
            state.value = bridge.snapshot()
            delay(700)
        }
    }
    return state to bridge
}
