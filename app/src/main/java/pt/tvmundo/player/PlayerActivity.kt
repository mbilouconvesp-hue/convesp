package pt.tvmundo.player

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastContext
import pt.tvmundo.data.Channel
import pt.tvmundo.data.Stream
import pt.tvmundo.ui.TvMundoTheme

class PlayerActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_CHANNEL = "channel"

        fun intent(context: Context, channel: Channel): Intent =
            Intent(context, PlayerActivity::class.java).putExtra(EXTRA_CHANNEL, channel)
    }

    private lateinit var manager: PlaybackManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val channel: Channel = (if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_CHANNEL, Channel::class.java)
        } else {
            @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_CHANNEL)
        }) ?: run { finish(); return }

        // Sem Google Play Services o Cast não existe; a app continua a funcionar no telemóvel.
        val castContext = try {
            @Suppress("DEPRECATION") CastContext.getSharedInstance(this)
        } catch (e: Exception) {
            null
        }
        manager = PlaybackManager(this, castContext)

        setContent {
            TvMundoTheme {
                PlayerScreen(channel, manager, castEnabled = castContext != null, onBack = { finish() })
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // No telemóvel pausa ao sair da app; no Chromecast continua a dar.
        if (::manager.isInitialized && !manager.isCasting) manager.localPlayer.pause()
    }

    override fun onStart() {
        super.onStart()
        if (::manager.isInitialized && !manager.isCasting && manager.localPlayer.playbackState != androidx.media3.common.Player.STATE_IDLE) {
            manager.localPlayer.play()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::manager.isInitialized) manager.release()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerScreen(channel: Channel, manager: PlaybackManager, castEnabled: Boolean, onBack: () -> Unit) {
    var index by remember { mutableIntStateOf(0) }
    var attempt by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    val streams = channel.streams

    LaunchedEffect(index, attempt) {
        error = null
        manager.play(channel.name, streams[index])
    }

    DisposableEffect(Unit) {
        manager.onError = { castingFailed ->
            if (castingFailed) {
                // Tenta a próxima fonte compatível com Cast; se não houver, volta ao telemóvel.
                val next = (index + 1 until streams.size).firstOrNull { streams[it].castable }
                if (next != null) index = next
                else {
                    manager.fallbackToLocal()
                    manager.notice = "O Chromecast não conseguiu abrir este canal (o canal pode bloquear leitores externos). A reproduzir no telemóvel."
                }
            } else if (index + 1 < streams.size) {
                index += 1
            } else {
                error = "Nenhuma fonte deste canal está a funcionar agora. Pode estar offline ou bloqueada no teu país."
            }
        }
        onDispose { manager.onError = null }
    }

    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val view = LocalView.current
    LaunchedEffect(landscape) {
        val window = (view.context as Activity).window
        val controller = WindowCompat.getInsetsController(window, view)
        if (landscape) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    if (landscape) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            VideoSurface(manager, Modifier.fillMaxSize())
        }
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(channel.name, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
                actions = { if (castEnabled) CastButton() },
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
                VideoSurface(manager, Modifier.fillMaxSize())
                if (manager.isCasting) {
                    Text(
                        "A transmitir para o Chromecast",
                        color = Color.White,
                        modifier = Modifier.align(Alignment.TopCenter).padding(12.dp),
                    )
                }
            }

            manager.notice?.let {
                Text(it, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp))
            }
            error?.let {
                Column(Modifier.padding(16.dp)) {
                    Text(it, color = MaterialTheme.colorScheme.error)
                    Button(onClick = { index = 0; attempt += 1 }, modifier = Modifier.padding(top = 8.dp)) {
                        Text("Tentar outra vez")
                    }
                }
            }

            Text(
                "Fontes (${streams.size})",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp),
            )
            LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(streams) { i, s ->
                    SourceRow(i, s, selected = i == index) { index = i; attempt += 1 }
                    HorizontalDivider()
                }
            }

            channel.website?.let { site ->
                val ctx = LocalView.current.context
                TextButton(
                    onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(site))) } },
                    modifier = Modifier.padding(8.dp),
                ) { Text("Site oficial do canal") }
            }
        }
    }
}

@Composable
private fun SourceRow(i: Int, s: Stream, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            Icons.Filled.PlayArrow, contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
            modifier = Modifier.size(20.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                "Fonte ${i + 1}" + (s.quality?.let { " · $it" } ?: ""),
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            )
            val tags = buildList {
                add(if (s.castable) "Funciona com Cast" else "Só no telemóvel")
                if (s.geoBlocked) add("Pode estar geo-bloqueado")
                if (s.not247) add("Não emite 24h")
            }
            Text(tags.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(manager: PlaybackManager, modifier: Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                keepScreenOn = true
                useController = true
                setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
            }
        },
        update = { it.player = manager.currentPlayer },
        onRelease = { it.player = null },
    )
}

@Composable
private fun CastButton() {
    AndroidView(factory = { ctx ->
        MediaRouteButton(ctx).also { CastButtonFactory.setUpMediaRouteButton(ctx, it) }
    })
}
