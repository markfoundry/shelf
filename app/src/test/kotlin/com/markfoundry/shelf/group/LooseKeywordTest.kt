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

    @Test fun brandWordsStillLand() {
        assertEquals(Category.FINANCE, cat("com.phonepe.app.business", "PhonePe Business"))
        assertEquals(Category.FINANCE, cat("com.unknown.phonepe.lite", "PhonePe Lite"))
        assertEquals(Category.FINANCE, cat("com.policybazaar", "Policybazaar"))
        assertEquals(Category.TRAVEL, cat("com.unknown.wimt", "Where is my Train"))
        assertEquals(Category.EDUCATION, cat("com.testbook.tbapp", "Testbook Exam Prep"))
        assertEquals(Category.EDUCATION, cat("com.unknown.tuition", "Online Classes"))
    }
}
