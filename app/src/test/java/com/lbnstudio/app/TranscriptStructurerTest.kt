package com.lbnstudio.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptStructurerTest {
    @Test fun preservesWordingAndSourceChunkReference() {
        val units = TranscriptStructurer.structure(listOf(TranscriptSourceChunk(
            41L, 2, 0, 12_000L, 90_000L,
            "The doctrine developed gradually. It was shaped by several cases."
        )))
        assertEquals(1, units.size)
        assertEquals("The doctrine developed gradually. It was shaped by several cases.", units[0].text)
        assertEquals(listOf(41L), units[0].sourceChunkIds)
        assertEquals(2, units[0].audioPartPosition)
        assertEquals(12_000L, units[0].startMs)
    }

    @Test fun preservesAudioPartAndChunkOrdering() {
        val input = listOf(
            TranscriptSourceChunk(9, 2, 0, 0, 1000, "Second audio part."),
            TranscriptSourceChunk(8, 1, 4, 4000, 5000, "First audio part, later chunk."),
            TranscriptSourceChunk(7, 1, 1, 1000, 2000, "First audio part, earlier chunk.")
        )
        val units = TranscriptStructurer.structure(input)
        assertEquals(listOf(7L, 8L, 9L), units.map { it.sourceChunkIds.single() })
        assertEquals(listOf(0, 1, 2), units.map { it.ordinal })
    }

    @Test fun splitsLongPassageWithoutDroppingSentences() {
        val sentences = (1..12).map { "Sentence $it explains an important point." }
        val units = TranscriptStructurer.structure(listOf(
            TranscriptSourceChunk(1, 1, 0, 0, 30_000, sentences.joinToString(" "))
        ))
        assertTrue(units.size > 1)
        assertEquals(sentences.joinToString(" "), units.joinToString(" ") { it.text })
        assertTrue(units.all { it.text.length <= 1200 })
    }

    @Test fun ignoresBlankChunksAndMarksInvalidTiming() {
        val units = TranscriptStructurer.structure(listOf(
            TranscriptSourceChunk(1, 1, 0, 100, 50, "   "),
            TranscriptSourceChunk(2, 1, 1, 100, 50, "A retained statement.")
        ))
        assertEquals(1, units.size)
        assertTrue(units[0].flags.contains("INVALID_SOURCE_TIMING"))
    }
}
