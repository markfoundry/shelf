package com.markfoundry.shelf.group

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Names that loose keywords used to put in a wrong tile (review of M2, finding 2). A wrong tile is worse than
 * Other: the Other export never shows it. Checked with the shipped table, label and package only.
 */
class LooseKeywordTest {
    private val table by lazy { GroupingTable.parse(File("src/main/assets/grouping/table.txt").readText()) }

    private fun cat(pkg: String, label: String) = GroupingEngine.classify(AppFacts(pkg, label), table).category

    @Test fun trainingAndClassicAndExampleAreNotTravelOrEducation() {
        assertNotEquals(Category.TRAVEL, cat("com.nike.ntc", "Nike Training Club"))
        assertNotEquals(Category.TRAVEL, cat("com.brainstudio.app", "Brain Training"))
        assertNotEquals(Category.EDUCATION, cat("com.cards.solitaire", "Solitaire Classic"))
        assertNotEquals(Category.EDUCATION, cat("com.example.devbuild", "Dev Build"))
    }

    @Test fun deviceThingsAreNotFinanceOrSocial() {
        assertNotEquals(Category.FINANCE, cat("com.vendor.mdm", "Device Policy"))
        assertNotEquals(Category.SOCIAL, cat("com.vendor.link", "Phone Link"))
        assertEquals(Category.UTILITIES, cat("com.google.android.apps.work.clouddpc", "Device Policy"))
    }

    /** `book*` and `meet*` were prefixes (Fable M6 finding 11): now whole words. Unknown packages, label decides. */
    @Test fun bookAndMeetAreWholeWords() {
        val cases = listOf(
            Triple("com.unknown.booksy", "Booksy", null),
            Triple("com.unknown.meetup", "Meetup", null),
            Triple("com.unknown.bookmark", "Bookmark Saver", null),
            Triple("com.unknown.pocketbook", "PocketBook Reader", Category.READING),
            Triple("com.unknown.ebooks", "Free eBooks", Category.READING),
            Triple("com.unknown.mybooks", "My Books", Category.READING),
            Triple("com.unknown.audio", "Audiobooks Daily", Category.READING),
            Triple("com.unknown.meet", "Meet", Category.PRODUCTIVITY),
            Triple("com.unknown.zm", "Zoom Meetings", Category.PRODUCTIVITY),
            Triple("com.unknown.mtg", "Team Meeting Notes", Category.PRODUCTIVITY),
        )
        for ((pkg, label, want) in cases) {
            val got = cat(pkg, label)
            if (want == null) {
                assertNotEquals(label, Category.READING, got)
                assertNotEquals(label, Category.PRODUCTIVITY, got)
            } else {
                assertEquals(label, want, got)
            }
        }
    }

    @Test fun brandWordsStillLand() {
        assertEquals(Category.FINANCE, cat("com.phonepe.app.business", "PhonePe Business"))
        assertEquals(Category.FINANCE, cat("com.unknown.phonepe.lite", "PhonePe Lite"))
        assertEquals(Category.FINANCE, cat("com.policybazaar", "Policybazaar"))
        assertEquals(Category.TRAVEL, cat("com.unknown.wimt", "Where is my Train"))
        assertEquals(Category.EDUCATION, cat("com.testbook.tbapp", "Testbook Exam Prep"))
        assertEquals(Category.EDUCATION, cat("com.unknown.tuition", "Online Classes"))
    }
}
