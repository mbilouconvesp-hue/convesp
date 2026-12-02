package pt.tvmundo.ui

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import pt.tvmundo.data.Channel
import pt.tvmundo.player.PlayerActivity

private const val FAVORITES = "__favoritos__"

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TvMundoTheme { App(viewModel()) }
        }
    }
}

@Composable
private fun App(vm: MainViewModel) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = selected != null) { selected = null }

    when (val s = vm.state) {
        UiState.Loading -> Centered {
            CircularProgressIndicator()
            Text(
                "A descarregar a lista de canais…\nNa primeira vez pode demorar alguns segundos.",
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        is UiState.Error -> Centered {
            Text(s.message, textAlign = TextAlign.Center)
            Button(onClick = { vm.load(force = true) }, modifier = Modifier.padding(top = 16.dp)) {
                Text("Tentar outra vez")
            }
        }
        is UiState.Loaded -> {
            val code = selected
            if (code == null) {
                CountriesScreen(s, vm, onOpen = { selected = it })
            } else {
                val (title, channels) = if (code == FAVORITES) {
                    "★ Favoritos" to s.all.filter { it.id in vm.favorites }
                } else {
                    val c = s.countries.firstOrNull { it.code == code }
                    "${c?.flag ?: ""} ${c?.name ?: code}" to (c?.channels ?: emptyList())
                }
                ChannelsScreen(title, channels, vm, showFlag = code == FAVORITES, onBack = { selected = null })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CountriesScreen(s: UiState.Loaded, vm: MainViewModel, onOpen: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("TV Mundo") },
                actions = {
                    IconButton(onClick = { vm.load(force = true) }, enabled = !vm.refreshing) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Atualizar lista")
                    }
                },
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (vm.refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Procurar país ou canal") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                        Icon(Icons.Filled.Clear, contentDescription = "Limpar")
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )

            val q = query.trim()
            if (q.isEmpty()) {
                LazyColumn {
                    if (vm.favorites.isNotEmpty()) {
                        item {
                            ListItem(
                                headlineContent = { Text("Favoritos") },
                                supportingContent = { Text("${s.all.count { it.id in vm.favorites }} canais") },
                                leadingContent = { Text("★", fontSize = 26.sp, color = MaterialTheme.colorScheme.primary) },
                                modifier = Modifier.clickable { onOpen(FAVORITES) },
                            )
                            HorizontalDivider()
                        }
                    }
                    items(s.countries, key = { it.code }) { c ->
                        ListItem(
                            headlineContent = { Text(c.name) },
                            supportingContent = { Text("${c.channels.size} ${if (c.channels.size == 1) "canal" else "canais"}") },
                            leadingContent = { Text(c.flag, fontSize = 26.sp) },
                            modifier = Modifier.clickable { onOpen(c.code) },
                        )
                    }
                    item {
                        Text(
                            "Lista de canais: iptv-org (projeto comunitário). Só canais generalistas.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else {
                val matchingCountries = s.countries.filter { it.name.contains(q, ignoreCase = true) }
                val matchingChannels = s.all.filter { it.name.contains(q, ignoreCase = true) }
                LazyColumn {
                    items(matchingCountries, key = { "c_" + it.code }) { c ->
                        ListItem(
                            headlineContent = { Text(c.name) },
                            supportingContent = { Text("País · ${c.channels.size} canais") },
                            leadingContent = { Text(c.flag, fontSize = 26.sp) },
                            modifier = Modifier.clickable { onOpen(c.code) },
                        )
                    }
                    items(matchingChannels, key = { "ch_" + it.id }) { ch ->
                        ChannelRow(ch, vm, showFlag = true)
                    }
                    if (matchingCountries.isEmpty() && matchingChannels.isEmpty()) {
                        item { Text("Sem resultados.", modifier = Modifier.padding(16.dp)) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChannelsScreen(
    title: String,
    channels: List<Channel>,
    vm: MainViewModel,
    showFlag: Boolean,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
            )
        }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            items(channels, key = { it.id }) { ch -> ChannelRow(ch, vm, showFlag) }
            if (channels.isEmpty()) {
                item { Text("Sem canais.", modifier = Modifier.padding(16.dp)) }
            }
        }
    }
}

@Composable
private fun ChannelRow(ch: Channel, vm: MainViewModel, showFlag: Boolean) {
    val context = LocalContext.current
    val info = remember(ch) {
        buildList {
            ch.bestQuality?.let { add(it) }
            add(if (ch.castable) "Cast" else "Só telemóvel")
            if (ch.allGeoBlocked) add("Pode estar geo-bloqueado")
            if (ch.streams.size > 1) add("${ch.streams.size} fontes")
        }.joinToString(" · ")
    }
    val fav = ch.id in vm.favorites
    ListItem(
        headlineContent = { Text(ch.name) },
        supportingContent = { Text(info) },
        leadingContent = if (showFlag) ({ Text(flag(ch.country), fontSize = 22.sp) }) else null,
        trailingContent = {
            IconButton(onClick = { vm.toggleFavorite(ch.id) }) {
                Icon(
                    if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (fav) "Remover dos favoritos" else "Adicionar aos favoritos",
                    tint = if (fav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        modifier = Modifier.clickable { context.startActivity(PlayerActivity.intent(context, ch)) },
    )
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            content()
        }
    }
}
