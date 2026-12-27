package com.lbnstudio.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteGenerationPipelineTest {
    private fun unit(ordinal: Int, text: String) = TranscriptStructuralUnit(
        ordinal, "TRANSCRIPT_BLOCK", text, 1, ordinal * 1000L, (ordinal + 1) * 1000L,
        listOf(ordinal.toLong() + 10L), emptyList()
    )

    @Test fun batchingPreservesEveryBlockExactlyOnceAndInOrder() {
        val units = (0 until 20).map { unit(it, "Lecture block $it. " + "detail ".repeat(70)) }
        val batches = NoteGenerationPipeline.createBatches(units)
        val flattened = batches.flatMap { it.units.map { block -> block.ordinal } }
        assertEquals((0 until 20).toList(), flattened)
        assertTrue(batches.size > 1)
        assertEquals(batches.indices.toList(), batches.map { it.index })
    }

    @Test fun promptContainsSourceIdentifiersAndFidelityRules() {
        val prompt = NoteGenerationPipeline.prompt(NotePromptBatch(0, listOf(unit(0, "A doctrine has three elements."))))
        assertTrue(prompt.contains("BLOCK_ID: 1"))
        assertTrue(prompt.contains("Do not add facts from memory"))
        assertTrue(prompt.contains("covered_block_ids"))
        assertTrue(prompt.contains("AUDIO_PART: 1"))
    }

    @Test fun emptyStructureProducesNoBatches() {
        assertTrue(NoteGenerationPipeline.createBatches(emptyList()).isEmpty())
    }
}
