package com.lbnstudio.app

import org.junit.Assert.assertEquals
import org.junit.Test

class TranscriptOverlapDeduplicatorTest {
    @Test
    fun removesExactRepeatedPrefixOnlyWhenWindowsOverlap() {
        val result = TranscriptOverlapDeduplicator.removeRepeatedPrefix(
            "We studied the concept of federalism",
            "the concept of federalism, and it has several dimensions",
            windowsOverlap = true
        )
        assertEquals(4, result.removedWords)
        assertEquals("and it has several dimensions", result.text)
    }

    @Test
    fun preservesTextWhenWindowsDoNotOverlap() {
        val current = "the concept of federalism and its dimensions"
        val result = TranscriptOverlapDeduplicator.removeRepeatedPrefix(
            "the concept of federalism", current, windowsOverlap = false
        )
        assertEquals(0, result.removedWords)
        assertEquals(current, result.text)
    }

    @Test
    fun doesNotDeleteShortCommonPhrases() {
        val current = "the next lecture will continue"
        val result = TranscriptOverlapDeduplicator.removeRepeatedPrefix(
            "we discussed this before the next lecture",
            current,
            windowsOverlap = true
        )
        assertEquals(0, result.removedWords)
        assertEquals(current, result.text)
    }

    @Test
    fun matchesCaseInsensitivelyAndAcrossPunctuation() {
        val result = TranscriptOverlapDeduplicator.removeRepeatedPrefix(
            "A detailed explanation of the Constitution",
            "a detailed explanation of the constitution. Then we move on.",
            windowsOverlap = true
        )
        assertEquals(6, result.removedWords)
        assertEquals("Then we move on.", result.text)
    }

    @Test
    fun capsRemovalToConfiguredMaximum() {
        val previous = (1..50).joinToString(" ") { "word$it" }
        val current = (1..100).joinToString(" ") { "word$it" } + " next section"
        val result = TranscriptOverlapDeduplicator.removeRepeatedPrefix(
            previous, current, windowsOverlap = true, maximumWords = 50
        )
        assertEquals(50, result.removedWords)
        assertEquals((51..100).joinToString(" ") { "word$it" } + " next section", result.text)
    }
}
