package com.markfoundry.shelf.group

import org.junit.Assert.assertEquals
import org.junit.Test

class TokenizerTest {
    @Test fun labelSplitsOnPunctuationAndCamelCaseAndLowerCases() {
        assertEquals(listOf("bharat", "coop", "bank"), Tokenizer.label("Bharat Coop Bank"))
        assertEquals(listOf("my", "bank", "app"), Tokenizer.label("myBankApp"))
        assertEquals(listOf("pdf", "reader"), Tokenizer.label("PDFReader"))
        assertEquals(listOf("eat", "sure", "food", "delivery"), Tokenizer.label("EatSure: Food-Delivery"))
        assertEquals(listOf("kotak811"), Tokenizer.label("Kotak811"))
    }

    @Test fun labelKeepsNonLatinLettersAndDropsEmptyParts() {
        assertEquals(listOf("बैंक", "pay"), Tokenizer.label("  बैंक / Pay  "))
        assertEquals(emptyList<String>(), Tokenizer.label(" - "))
    }

    @Test fun packageDropsStopWordsAndSplitsOnDotsAndUnderscores() {
        assertEquals(listOf("whatsapp"), Tokenizer.packageName("com.whatsapp"))
        assertEquals(listOf("bharatcoop", "mbank"), Tokenizer.packageName("com.bharatcoop.mbank"))
        assertEquals(listOf("mobikwik", "new"), Tokenizer.packageName("com.mobikwik_new"))
        assertEquals(listOf("game", "gamehome"), Tokenizer.packageName("com.samsung.android.game.gamehome"))
        assertEquals(listOf("upi"), Tokenizer.packageName("in.co.app.upi"))
        assertEquals(listOf("splitwise", "splitwise"), Tokenizer.packageName("com.Splitwise.SplitwiseMobile"))
    }
}
