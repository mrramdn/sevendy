package io.github.mrramdn.sevendy.net

import android.content.Context
import java.util.UUID

private const val KEY = "install_id"

/** A random number for this installation. The server uses it for the daily limit and nothing else. */
object InstallId {

    @Synchronized
    fun of(context: Context): String {
        val preferences = context.getSharedPreferences("install", Context.MODE_PRIVATE)
        val known = preferences.getString(KEY, null)
        if (known != null) return known

        val fresh = UUID.randomUUID().toString()
        preferences.edit().putString(KEY, fresh).apply()
        return fresh
    }

    /** The next call of [of] makes a new one. */
    @Synchronized
    fun forget(context: Context) {
        context.getSharedPreferences("install", Context.MODE_PRIVATE).edit().clear().apply()
    }
}
