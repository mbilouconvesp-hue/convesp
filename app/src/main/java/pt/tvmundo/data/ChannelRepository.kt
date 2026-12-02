package pt.tvmundo.data

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Descarrega a lista aberta de canais do projeto iptv-org (https://github.com/iptv-org),
 * fica só com os canais das categorias escolhidas que têm emissão pública conhecida,
 * e guarda o resultado em cache durante 24 horas.
 */
class ChannelRepository(context: Context) {

    companion object {
        private const val API = "https://iptv-org.github.io/api"
        private const val CACHE_MAX_AGE_MS = 24L * 60 * 60 * 1000

        /** Categorias incluídas. "general" = canais generalistas. Acrescenta "news", "kids", etc. se quiseres. */
        val CATEGORIES = setOf("general")
    }

    private val cacheFile = File(context.filesDir, "canais_cache.json")

    suspend fun load(forceRefresh: Boolean): List<Channel> = withContext(Dispatchers.IO) {
        val cacheFresh = cacheFile.exists() &&
            System.currentTimeMillis() - cacheFile.lastModified() < CACHE_MAX_AGE_MS
        if (!forceRefresh && cacheFresh) {
            readCache()?.let { return@withContext it }
        }
        try {
            val channels = download()
            writeCache(channels)
            channels
        } catch (e: Exception) {
            // Sem rede: usa a cache antiga, se existir
            readCache() ?: throw e
        }
    }

    // ---------- Download e filtragem ----------

    private class ChannelInfo(val id: String, val name: String, val country: String, val website: String?)

    private fun download(): List<Channel> {
        val infos = HashMap<String, ChannelInfo>()
        openJson("$API/channels.json") { parseChannels(it, infos) }

        val streams = HashMap<String, MutableList<Stream>>()
        openJson("$API/streams.json") { parseStreams(it, infos.keys, streams) }

        return streams.mapNotNull { (id, list) ->
            val info = infos[id] ?: return@mapNotNull null
            val sorted = list.distinctBy { it.url }.sortedWith(
                compareBy<Stream>({ it.geoBlocked }, { !it.castable }, { it.not247 })
                    .thenByDescending { it.qualityValue }
            )
            Channel(info.id, info.name, info.country, info.website, sorted)
        }
    }

    private fun openJson(url: String, block: (JsonReader) -> Unit) {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        try {
            if (conn.responseCode !in 200..299) error("Erro HTTP ${conn.responseCode} em $url")
            JsonReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use(block)
        } finally {
            conn.disconnect()
        }
    }

    private fun parseChannels(r: JsonReader, out: MutableMap<String, ChannelInfo>) {
        r.beginArray()
        while (r.hasNext()) {
            var id: String? = null
            var name: String? = null
            var country: String? = null
            var website: String? = null
            var categories = emptyList<String>()
            var nsfw = false
            var closed: String? = null
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "id" -> id = r.stringOrNull()
                    "name" -> name = r.stringOrNull()
                    "country" -> country = r.stringOrNull()
                    "website" -> website = r.stringOrNull()
                    "categories" -> categories = r.stringList()
                    "is_nsfw" -> nsfw = r.booleanOrFalse()
                    "closed" -> closed = r.stringOrNull()
                    else -> r.skipValue()
                }
            }
            r.endObject()
            if (id != null && name != null && country != null && !nsfw && closed == null &&
                categories.any { it in CATEGORIES }
            ) {
                out[id] = ChannelInfo(id, name, country, website)
            }
        }
        r.endArray()
    }

    private fun parseStreams(r: JsonReader, wanted: Set<String>, out: MutableMap<String, MutableList<Stream>>) {
        r.beginArray()
        while (r.hasNext()) {
            var channel: String? = null
            var url: String? = null
            var title: String? = null
            var quality: String? = null
            var referrer: String? = null
            var userAgent: String? = null
            var labels = emptyList<String>()
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "channel" -> channel = r.stringOrNull()
                    "url" -> url = r.stringOrNull()
                    "title" -> title = r.stringOrNull()
                    "quality" -> quality = r.stringOrNull()
                    "referrer" -> referrer = r.stringOrNull()?.takeIf { it.isNotBlank() }
                    "user_agent" -> userAgent = r.stringOrNull()?.takeIf { it.isNotBlank() }
                    "labels" -> labels = r.stringList()
                    else -> r.skipValue()
                }
            }
            r.endObject()
            if (channel != null && url != null && channel in wanted) {
                out.getOrPut(channel) { mutableListOf() }
                    .add(Stream(url, title ?: channel, quality, referrer, userAgent, labels))
            }
        }
        r.endArray()
    }

    // ---------- Cache local ----------

    private fun writeCache(channels: List<Channel>) {
        val arr = JSONArray()
        channels.forEach { c ->
            val streams = JSONArray()
            c.streams.forEach { s ->
                streams.put(
                    JSONObject()
                        .put("url", s.url).put("title", s.title)
                        .put("quality", s.quality ?: JSONObject.NULL)
                        .put("referrer", s.referrer ?: JSONObject.NULL)
                        .put("ua", s.userAgent ?: JSONObject.NULL)
                        .put("labels", JSONArray(s.labels))
                )
            }
            arr.put(
                JSONObject()
                    .put("id", c.id).put("name", c.name).put("country", c.country)
                    .put("website", c.website ?: JSONObject.NULL)
                    .put("streams", streams)
            )
        }
        val tmp = File(cacheFile.parentFile, cacheFile.name + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(cacheFile)
    }

    private fun readCache(): List<Channel>? = try {
        val arr = JSONArray(cacheFile.readText())
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val sa = o.getJSONArray("streams")
            Channel(
                id = o.getString("id"),
                name = o.getString("name"),
                country = o.getString("country"),
                website = o.optStringOrNull("website"),
                streams = List(sa.length()) { j ->
                    val s = sa.getJSONObject(j)
                    val la = s.getJSONArray("labels")
                    Stream(
                        url = s.getString("url"),
                        title = s.getString("title"),
                        quality = s.optStringOrNull("quality"),
                        referrer = s.optStringOrNull("referrer"),
                        userAgent = s.optStringOrNull("ua"),
                        labels = List(la.length()) { k -> la.getString(k) },
                    )
                },
            )
        }
    } catch (e: Exception) {
        null
    }
}

// ---------- Utilitários de leitura JSON ----------

private fun JsonReader.stringOrNull(): String? = when (peek()) {
    JsonToken.NULL -> { nextNull(); null }
    JsonToken.STRING, JsonToken.NUMBER -> nextString()
    else -> { skipValue(); null }
}

private fun JsonReader.booleanOrFalse(): Boolean = when (peek()) {
    JsonToken.BOOLEAN -> nextBoolean()
    else -> { skipValue(); false }
}

private fun JsonReader.stringList(): List<String> {
    if (peek() != JsonToken.BEGIN_ARRAY) { skipValue(); return emptyList() }
    val list = mutableListOf<String>()
    beginArray()
    while (hasNext()) stringOrNull()?.let(list::add)
    endArray()
    return list
}

private fun JSONObject.optStringOrNull(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }
