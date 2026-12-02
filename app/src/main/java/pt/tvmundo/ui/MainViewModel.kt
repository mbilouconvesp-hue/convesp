package pt.tvmundo.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pt.tvmundo.data.Channel
import pt.tvmundo.data.ChannelRepository
import pt.tvmundo.data.Country
import pt.tvmundo.data.FavoritesStore
import java.text.Collator
import java.util.Locale

sealed interface UiState {
    data object Loading : UiState
    data class Error(val message: String) : UiState
    data class Loaded(val countries: List<Country>, val all: List<Channel>) : UiState
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = ChannelRepository(app)
    private val favStore = FavoritesStore(app)

    var state by mutableStateOf<UiState>(UiState.Loading)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var favorites by mutableStateOf(favStore.load())
        private set

    init {
        load(force = false)
    }

    fun load(force: Boolean) {
        if (state !is UiState.Loaded) state = UiState.Loading
        refreshing = true
        viewModelScope.launch {
            state = try {
                val channels = repo.load(force)
                withContext(Dispatchers.Default) { group(channels) }
            } catch (e: Exception) {
                (state as? UiState.Loaded) ?: UiState.Error(
                    "Não foi possível descarregar a lista de canais. Verifica a ligação à internet.\n(${e.message})"
                )
            }
            refreshing = false
        }
    }

    fun toggleFavorite(id: String) {
        favorites = if (id in favorites) favorites - id else favorites + id
        favStore.save(favorites)
    }

    private fun group(channels: List<Channel>): UiState.Loaded {
        val pt = Locale("pt", "PT")
        val collator = Collator.getInstance(pt)
        val countries = channels.groupBy { it.country }.map { (code, list) ->
            Country(
                code = code,
                name = countryName(code, pt),
                flag = flag(code),
                channels = list.sortedWith(compareBy(collator) { it.name }),
            )
        }.sortedWith(
            compareBy<Country> { it.code != "PT" }.thenComparator { a, b -> collator.compare(a.name, b.name) }
        )
        return UiState.Loaded(countries, channels.sortedWith(compareBy(collator) { it.name }))
    }
}

/** O iptv-org usa "UK" para o Reino Unido; o standard ISO é "GB". */
private fun isoCode(code: String) = if (code.equals("UK", true)) "GB" else code.uppercase()

fun countryName(code: String, locale: Locale = Locale("pt", "PT")): String {
    val iso = isoCode(code)
    val name = Locale("", iso).getDisplayCountry(locale)
    return if (name.isBlank() || name == iso) code else name.replaceFirstChar { it.uppercase() }
}

fun flag(code: String): String {
    val iso = isoCode(code)
    if (iso.length != 2 || !iso.all { it in 'A'..'Z' }) return "🌐"
    return iso.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
}
