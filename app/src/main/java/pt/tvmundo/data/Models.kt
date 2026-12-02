package pt.tvmundo.data

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class Stream(
    val url: String,
    val title: String,
    val quality: String?,
    val referrer: String?,
    val userAgent: String?,
    val labels: List<String>,
) : Parcelable {
    val geoBlocked: Boolean get() = labels.any { it.equals("Geo-blocked", ignoreCase = true) }
    val not247: Boolean get() = labels.any { it.equals("Not 24/7", ignoreCase = true) }

    /**
     * O recetor por defeito do Chromecast não consegue enviar cabeçalhos próprios
     * (Referer/User-Agent) e bloqueia HTTP simples (conteúdo misto). Só estas emissões
     * têm hipótese de funcionar no Chromecast.
     */
    val castable: Boolean
        get() = referrer == null && userAgent == null && url.startsWith("https://", ignoreCase = true)

    /** Valor numérico da qualidade (ex.: "1080p" -> 1080), para ordenar fontes. */
    val qualityValue: Int get() = quality?.filter { it.isDigit() }?.toIntOrNull() ?: 0
}

@Parcelize
data class Channel(
    val id: String,
    val name: String,
    val country: String,
    val website: String?,
    val streams: List<Stream>,
) : Parcelable {
    val castable: Boolean get() = streams.any { it.castable }
    val bestQuality: String? get() = streams.maxByOrNull { it.qualityValue }?.quality
    val allGeoBlocked: Boolean get() = streams.all { it.geoBlocked }
}

data class Country(
    val code: String,
    val name: String,
    val flag: String,
    val channels: List<Channel>,
)
