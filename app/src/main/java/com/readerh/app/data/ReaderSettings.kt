package com.readerh.app.data

import android.content.Context
import com.readerh.app.core.LibraryKind
import com.readerh.app.core.PageLayout
import com.readerh.app.core.PageTheme
import com.readerh.app.core.PageTurnMotion
import com.readerh.app.core.ReaderPreferences
import com.readerh.app.core.ReadingDirection

class ReaderSettings(context: Context, namespace: String = "reader_settings") {
    private val preferences = context.getSharedPreferences(namespace, Context.MODE_PRIVATE)
    var introductionSeen: Boolean
        get() = preferences.getBoolean("introductionSeen", false)
        set(value) { preferences.edit().putBoolean("introductionSeen", value).apply() }

    fun read(kind: LibraryKind): ReaderPreferences {
        val key = kind.name
        val private = kind == LibraryKind.PRIVATE
        return ReaderPreferences(
            layout = runCatching { PageLayout.valueOf(preferences.getString("$key.layout", "AUTO")!!) }.getOrDefault(PageLayout.AUTO),
            direction = runCatching { ReadingDirection.valueOf(preferences.getString("$key.direction", if (private) "RIGHT_TO_LEFT" else "LEFT_TO_RIGHT")!!) }.getOrDefault(ReadingDirection.LEFT_TO_RIGHT),
            theme = runCatching { PageTheme.valueOf(preferences.getString("$key.theme", if (private) "NIGHT" else "PAPER")!!) }.getOrDefault(PageTheme.PAPER),
            textSize = preferences.getInt("$key.textSize", 19).coerceIn(14, 30),
            animate = preferences.getBoolean("$key.animate", true),
            turnMotion = runCatching { PageTurnMotion.valueOf(preferences.getString("$key.turnMotion", if (private) "RIGHT" else "FOLLOW_READING_DIRECTION")!!) }
                .getOrDefault(if (private) PageTurnMotion.RIGHT else PageTurnMotion.FOLLOW_READING_DIRECTION),
        )
    }

    fun save(kind: LibraryKind, value: ReaderPreferences) {
        val key = kind.name
        preferences.edit().putString("$key.layout", value.layout.name).putString("$key.direction", value.direction.name)
            .putString("$key.theme", value.theme.name).putInt("$key.textSize", value.textSize)
            .putBoolean("$key.animate", value.animate).putString("$key.turnMotion", value.turnMotion.name).apply()
    }
}
