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
    @Test fun assemblyIncludesKeyPointsActiveRecallAndUncertaintySection() {
        val output = NoteBatchOutput(
            sections = listOf(GeneratedNoteSection("Constitutional development", "The doctrine evolved through cases.", listOf(1))),
            coveredBlockIds = setOf(1),
            keyPoints = listOf("The doctrine evolved incrementally."),
            activeRecall = listOf(ActiveRecallItem("How did the doctrine evolve?", "Through successive cases.")),
            uncertainties = listOf("The lecturer's date needs checking.")
        )
        val draft = NoteGenerationPipeline.assemble(listOf(output), setOf(1))
        assertTrue(draft.markdown.contains("## Key Points"))
        assertTrue(draft.markdown.contains("## Active Recall"))
        assertTrue(draft.markdown.contains("## Claims or passages requiring review"))
        assertTrue(draft.markdown.contains("Constitutional development"))
    }

    @Test fun assemblyRejectsIncompleteCoverage() {
        val output = NoteBatchOutput(
            sections = listOf(GeneratedNoteSection("Topic", "Details.", listOf(1))),
            coveredBlockIds = setOf(1),
            keyPoints = listOf("Point."),
            activeRecall = listOf(ActiveRecallItem("Question?", "Answer.")),
            uncertainties = emptyList()
        )
        try {
            NoteGenerationPipeline.assemble(listOf(output), setOf(1, 2))
            throw AssertionError("Expected incomplete source coverage to be rejected.")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun semanticAuditBatchesPreserveEverySourceBlock() {
        val blocks = (1..12).map { id ->
            NoteAuditSourceBlock(id, 1, id * 1000L, id * 1000L + 900L,
                "Transcript detail $id. " + "context ".repeat(90), listOf(NoteAuditMappedSection("Topic", "Mapped note detail $id.", listOf(id to "Transcript detail $id."))))
        }
        val batches = NoteAuditPipeline.createBatches(blocks)
        assertEquals((1..12).toList(), batches.flatMap { it.sourceBlockIds })
        assertEquals(batches.indices.toList(), batches.map { it.index })
    }

    @Test fun semanticAuditRejectsMissingAndInventedBlockIds() {
        val raw = """{"results":[{"block_id":1,"status":"PRESERVED","missing_details":[],"unsupported_claims":[],"rationale":"All key details are represented."}]}"""
        assertEquals(1, NoteAuditPipeline.parseAndValidate(raw, setOf(1)).findings.size)
        try {
            NoteAuditPipeline.parseAndValidate(raw, setOf(1), setOf(1))
            throw AssertionError("Expected unlinked block to require OMITTED status.")
        } catch (_: IllegalArgumentException) { }
        try {
            NoteAuditPipeline.parseAndValidate(raw, setOf(1, 2))
            throw AssertionError("Expected missing audit block to be rejected.")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun semanticAuditReportSeparatesOmissionsAndUnsupportedClaims() {
        val report = NoteAuditPipeline.report(listOf(
            NoteAuditFinding(1, "PRESERVED", emptyList(), emptyList(), "Details align."),
            NoteAuditFinding(2, "PARTIAL", listOf("The lecturer's counterexample."), listOf("An added date."), "Some detail is absent.")
        ))
        assertTrue(report.contains("REVIEW REQUIRED"))
        assertTrue(report.contains("Potentially missing details"))
        assertTrue(report.contains("Potentially unsupported note claims"))
        assertTrue(report.contains("not a guarantee of completeness"))
    }
}
