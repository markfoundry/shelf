package com.markfoundry.shelf.group

/**
 * The 13 Library categories. Declaration order is the fixed tile order and the keyword tie order.
 * [id] is the word used in table.txt, overrides.txt and exports.
 */
enum class Category(val id: String, val title: String) {
    SOCIAL("social", "Social"),
    PRODUCTIVITY("productivity", "Productivity"),
    FINANCE("finance", "Finance"),
    UTILITIES("utilities", "Utilities"),
    CREATIVITY("creativity", "Creativity"),
    ENTERTAINMENT("entertainment", "Entertainment"),
    SHOPPING("shopping", "Shopping & Food"),
    TRAVEL("travel", "Travel"),
    READING("reading", "Information & Reading"),
    HEALTH("health", "Health & Fitness"),
    GAMES("games", "Games"),
    EDUCATION("education", "Education"),
    OTHER("other", "Other");

    companion object {
        private val byId = entries.associateBy { it.id }

        fun fromId(id: String): Category? = byId[id]

        /** The title of the merged tile when "Combine Finance with Productivity" is on. */
        const val MERGED_TITLE = "Productivity & Finance"
    }
}
