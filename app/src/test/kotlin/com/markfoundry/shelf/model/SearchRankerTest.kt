package com.markfoundry.shelf.model

import com.markfoundry.shelf.model.TestApps.app
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRankerTest {
    private val collator = SearchRanker.collator(Locale.ENGLISH)
    private val swiggy = app("in.swiggy.android", "Swiggy")
    private val switch = app("com.example.switcher", "Smart Switch")
    private val tswift = app("com.taylor.fan", "Lyrics Swift")
    private val upi = app("in.org.npci.upiapp", "BHIM")
    private val zomato = app("com.application.zomato", "Zomato")
    private val all = listOf(zomato, upi, tswift, switch, swiggy)

    private fun rank(q: String, scores: Map<AppKey, Double> = emptyMap()) = SearchRanker.rank(all, q, scores, collator).map { it.label }

    @Test fun labelStartBeatsWordStartBeatsContainsBeatsPackage() {
        assertEquals(listOf("Swiggy", "Lyrics Swift", "Smart Switch"), rank("swi"))
        assertEquals(listOf("Smart Switch"), rank("itch"))
        assertEquals(listOf("BHIM"), rank("npci"))
        assertEquals(listOf("Zomato"), rank("zom"))
    }

    @Test fun wordStartRanksAboveContains() {
        val apps = listOf(app("a.one", "Kotlin Docs"), app("a.two", "My Docs"), app("a.three", "Redocs"))
        assertEquals(listOf("Kotlin Docs", "My Docs", "Redocs"), SearchRanker.rank(apps, "doc", emptyMap(), collator).map { it.label })
    }

    @Test fun tiesGoToTheHigherScoreThenTheLabel() {
        // "Lyrics Swift" and "Smart Switch" are both word-start hits.
        assertEquals(listOf("Swiggy", "Smart Switch", "Lyrics Swift"), rank("swi", mapOf(switch.key to 2.0)))
    }

    @Test fun caseAndAccentsDoNotMatterAndBlankFindsNothing() {
        val cafe = app("a.cafe", "Café Coffee Day")
        assertEquals(listOf(cafe), SearchRanker.rank(listOf(cafe), "CAFE", emptyMap(), collator))
        assertTrue(SearchRanker.rank(all, "   ", emptyMap(), collator).isEmpty())
        assertTrue(SearchRanker.rank(all, "qqq", emptyMap(), collator).isEmpty())
    }

    @Test fun sectionsAreLettersWithHashForTheRest() {
        assertEquals("S", SearchRanker.section("swiggy"))
        assertEquals("E", SearchRanker.section("Écho"))
        assertEquals("#", SearchRanker.section("9gag"))
        assertEquals("#", SearchRanker.section("बैंक"))
        assertEquals("#", SearchRanker.section(""))
    }

    @Test fun azOrderUsesTheCollatorThenPackageThenProfile() {
        val owner = app("b.pkg", "Same")
        val work = app("b.pkg", "Same", serial = 10)
        val other = app("a.pkg", "Same")
        val apple = app("z.pkg", "apple")
        assertEquals(listOf(apple, other, owner, work), SearchRanker.azOrder(listOf(work, owner, apple, other), collator))
    }
}
