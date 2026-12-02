package pt.tvmundo.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.google.android.gms.cast.framework.CastContext
import pt.tvmundo.data.Stream

/**
 * Gere dois leitores: o ExoPlayer (no telemóvel) e o CastPlayer (no Chromecast),
 * e passa automaticamente de um para o outro quando a sessão de Cast liga ou desliga.
 */
@OptIn(UnstableApi::class)
class PlaybackManager(
    private val context: Context,
    castContext: CastContext?,
) : SessionAvailabilityListener {

    private companion object {
        const val DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
    }

    val localPlayer: ExoPlayer = ExoPlayer.Builder(context).build()
    private val castPlayer: CastPlayer? = castContext?.let { CastPlayer(it) }

    var currentPlayer: Player by mutableStateOf(localPlayer)
        private set
    var isCasting by mutableStateOf(false)
        private set
    /** Aviso curto para o utilizador (ex.: fonte sem suporte para Chromecast). */
    var notice by mutableStateOf<String?>(null)

    /** Chamado quando a fonte atual falha; o ecrã decide se tenta a seguinte. */
    var onError: ((castingFailed: Boolean) -> Unit)? = null

    private var title = ""
    private var stream: Stream? = null

    private val errorListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            onError?.invoke(isCasting)
        }
    }

    init {
        localPlayer.addListener(errorListener)
        castPlayer?.addListener(errorListener)
        castPlayer?.setSessionAvailabilityListener(this)
    }

    val castAvailable: Boolean get() = castPlayer?.isCastSessionAvailable == true

    fun play(title: String, stream: Stream) {
        this.title = title
        this.stream = stream
        notice = null
        if (castAvailable && stream.castable) {
            startCast()
        } else {
            if (castAvailable) notice = "Esta fonte não funciona no Chromecast. A reproduzir no telemóvel."
            startLocal()
        }
    }

    private fun mediaItem(s: Stream, forCast: Boolean): MediaItem {
        val lower = s.url.lowercase()
        val mime = when {
            ".m3u8" in lower -> MimeTypes.APPLICATION_M3U8
            ".mpd" in lower -> MimeTypes.APPLICATION_MPD
            forCast -> MimeTypes.APPLICATION_M3U8 // o CastPlayer exige um tipo; quase todas são HLS
            else -> null
        }
        return MediaItem.Builder()
            .setUri(s.url)
            .setMimeType(mime)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .build()
    }

    private fun startLocal() {
        val s = stream ?: return
        castPlayer?.stop()
        val http = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent(s.userAgent ?: DEFAULT_UA)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        s.referrer?.let { ref ->
            val headers = mutableMapOf("Referer" to ref)
            runCatching { java.net.URI(ref) }.getOrNull()
                ?.takeIf { it.scheme != null && it.host != null }
                ?.let { headers["Origin"] = "${it.scheme}://${it.host}" }
            http.setDefaultRequestProperties(headers)
        }

        val source = DefaultMediaSourceFactory(context)
            .setDataSourceFactory(http)
            .createMediaSource(mediaItem(s, forCast = false))
        localPlayer.setMediaSource(source)
        localPlayer.prepare()
        localPlayer.playWhenReady = true
        currentPlayer = localPlayer
        isCasting = false
    }

    private fun startCast() {
        val cp = castPlayer ?: return
        val s = stream ?: return
        localPlayer.stop()
        cp.setMediaItem(mediaItem(s, forCast = true))
        cp.prepare()
        cp.playWhenReady = true
        currentPlayer = cp
        isCasting = true
    }

    /** Volta a reproduzir a fonte atual no telemóvel (ex.: depois de o Chromecast falhar). */
    fun fallbackToLocal() {
        startLocal()
    }

    override fun onCastSessionAvailable() {
        val s = stream ?: return
        if (s.castable) startCast()
        else notice = "Esta fonte não funciona no Chromecast. Escolhe outra fonte marcada com Cast."
    }

    override fun onCastSessionUnavailable() {
        if (isCasting) startLocal()
    }

    fun release() {
        onError = null
        castPlayer?.setSessionAvailabilityListener(null)
        castPlayer?.release()
        localPlayer.release()
    }
}
