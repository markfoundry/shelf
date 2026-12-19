package com.markfoundry.shelf.group

/** The grouping layers, first match wins. [id] starts every reason string. */
enum class Layer(val id: String) {
    OVERRIDE("override"),
    TABLE("table"),
    PREFIX("prefix"),
    PLATFORM("platform"),
    SIGNAL("signal"),
    KEYWORD("keyword"),
    SYSTEM("system"),
    OTHER("other"),
}

/** Where an app goes and why. [reason] is shown on the assignment screen and in exports. */
data class GroupResult(val category: Category, val layer: Layer, val rule: String = "") {
    val reason: String get() = if (rule.isEmpty()) layer.id else "${layer.id}: $rule"
}

object GroupingEngine {
    const val LABEL_WEIGHT = 3
    const val PACKAGE_WEIGHT = 1

    fun classify(facts: AppFacts, table: GroupingTable, overrides: Overrides = Overrides()): GroupResult {
        overrides[facts.packageName]?.let { return GroupResult(it, Layer.OVERRIDE) }
        table.exact[facts.packageName]?.let { return GroupResult(it, Layer.TABLE, facts.packageName) }
        table.prefixMatch(facts.packageName)?.let { return GroupResult(it.second, Layer.PREFIX, it.first) }
        platform(facts)?.let { (cat, rule) ->
            if (cat == Category.PRODUCTIVITY) {
                // A platform "productivity" is weak: finance keywords win over it.
                val kw = keyword(facts, table)
                if (kw?.category == Category.FINANCE) return GroupResult(Category.FINANCE, Layer.PLATFORM, "$rule, ${kw.reason}")
            }
            return GroupResult(cat, Layer.PLATFORM, rule)
        }
        Signals.PRIORITY.firstOrNull { it.first in facts.signals }?.let { return GroupResult(it.second, Layer.SIGNAL, it.first) }
        keyword(facts, table)?.let { return it }
        if (facts.isSystem) return GroupResult(Category.UTILITIES, Layer.SYSTEM)
        return GroupResult(Category.OTHER, Layer.OTHER)
    }

    private fun platform(f: AppFacts): Pair<Category, String>? {
        val cat = when (f.platformCategory) {
            PlatformCategory.GAME -> Category.GAMES
            PlatformCategory.AUDIO, PlatformCategory.VIDEO -> Category.ENTERTAINMENT
            PlatformCategory.IMAGE -> Category.CREATIVITY
            PlatformCategory.SOCIAL -> Category.SOCIAL
            PlatformCategory.NEWS -> Category.READING
            PlatformCategory.MAPS -> Category.TRAVEL
            PlatformCategory.PRODUCTIVITY -> Category.PRODUCTIVITY
            PlatformCategory.ACCESSIBILITY -> Category.UTILITIES
            else -> null
        }
        if (cat != null) return cat to PlatformCategory.name(f.platformCategory)
        if (f.isGameFlag) return Category.GAMES to "game flag"
        return null
    }

    /** Scores every category from label words (x3) and package words (x1). Null when nothing scores. */
    fun keyword(f: AppFacts, table: GroupingTable): GroupResult? {
        val labelTokens = Tokenizer.label(f.label).distinct()
        val pkgTokens = Tokenizer.packageName(f.packageName).distinct()
        var best: Category? = null
        var bestScore = 0
        var bestHits: List<String> = emptyList()
        for (cat in Category.entries) {
            if (cat == Category.OTHER) continue
            var score = 0
            val hits = ArrayList<String>()
            for (t in labelTokens) table.keywordHit(cat, t)?.let { score += LABEL_WEIGHT; hits += it }
            for (t in pkgTokens) table.keywordHit(cat, t)?.let { score += PACKAGE_WEIGHT; hits += it }
            // Strictly greater: a tie keeps the earlier category.
            if (score > bestScore) {
                best = cat
                bestScore = score
                bestHits = hits
            }
        }
        return best?.let { GroupResult(it, Layer.KEYWORD, bestHits.distinct().joinToString(" ")) }
    }
}
