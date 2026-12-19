package com.markfoundry.shelf.group

/**
 * Everything the grouping engine may know about one app, as plain data.
 * [platformCategory] is ApplicationInfo.category (-1 when unset). [signals] are names from [Signals].
 */
data class AppFacts(
    val packageName: String,
    val label: String,
    val platformCategory: Int = PlatformCategory.UNDEFINED,
    val isGameFlag: Boolean = false,
    val isSystem: Boolean = false,
    val signals: Set<String> = emptySet(),
    val installer: String? = null,
)

/** ApplicationInfo.CATEGORY_* values, copied so this package needs no android.* import (checked against android-36). */
object PlatformCategory {
    const val UNDEFINED = -1
    const val GAME = 0
    const val AUDIO = 1
    const val VIDEO = 2
    const val IMAGE = 3
    const val SOCIAL = 4
    const val NEWS = 5
    const val MAPS = 6
    const val PRODUCTIVITY = 7
    const val ACCESSIBILITY = 8

    private val names = mapOf(
        UNDEFINED to "UNDEFINED", GAME to "GAME", AUDIO to "AUDIO", VIDEO to "VIDEO", IMAGE to "IMAGE",
        SOCIAL to "SOCIAL", NEWS to "NEWS", MAPS to "MAPS", PRODUCTIVITY to "PRODUCTIVITY", ACCESSIBILITY to "ACCESSIBILITY",
    )

    fun name(value: Int): String = names[value] ?: value.toString()

    fun fromName(name: String): Int? = names.entries.firstOrNull { it.value == name }?.key
}

/** Capability signals found by SignalCollector, in the priority order used when an app has several. */
object Signals {
    val PRIORITY: List<Pair<String, Category>> = listOf(
        "dialer" to Category.SOCIAL,
        "sms" to Category.SOCIAL,
        "messaging" to Category.SOCIAL,
        "contacts" to Category.SOCIAL,
        "email" to Category.PRODUCTIVITY,
        "calendar" to Category.PRODUCTIVITY,
        "camera" to Category.CREATIVITY,
        "gallery" to Category.CREATIVITY,
        "music" to Category.ENTERTAINMENT,
        "maps" to Category.TRAVEL,
        "fitness" to Category.HEALTH,
        "weather" to Category.READING,
        "browser" to Category.UTILITIES,
        "calculator" to Category.UTILITIES,
        "files" to Category.UTILITIES,
        "market" to Category.UTILITIES,
        "home" to Category.UTILITIES,
        "ime" to Category.UTILITIES,
        "vpn" to Category.UTILITIES,
    )

    val ALL: Set<String> = PRIORITY.map { it.first }.toSet()
}
