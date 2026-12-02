package pt.tvmundo.data

import android.content.Context

class FavoritesStore(context: Context) {
    private val prefs = context.getSharedPreferences("favoritos", Context.MODE_PRIVATE)

    fun load(): Set<String> = prefs.getStringSet("ids", emptySet())!!.toSet()

    fun save(ids: Set<String>) {
        prefs.edit().putStringSet("ids", ids).apply()
    }
}
