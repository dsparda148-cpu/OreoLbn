package com.lbnstudio.app
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
class NoteRevisionPipelineTest {
 @Test fun sourceReportPreservesExactTranscriptAndTiming(){
  val source="The lecturer gives a concrete example and then qualifies the rule."
  val report=NoteRevisionPipeline.sourceMarkdown("Doctrine",listOf(NoteSourcePassage(4,2,61000,92000,listOf(11,12),source)))
  assertTrue(report.contains("Source block 4"));assertTrue(report.contains("00:01:01–00:01:32"));assertTrue(report.contains("Transcript chunk IDs: 11, 12"));assertTrue(report.contains(source))
 }
 @Test fun historyIncludesBeforeAfterAndOrigin(){
  val report=NoteRevisionPipeline.historyMarkdown("Doctrine",listOf(NoteRevisionEvidence(8,"MANUAL_EDIT","Old","Before text","New","After text",1000)))
  assertTrue(report.contains("MANUAL_EDIT"));assertTrue(report.contains("Before text"));assertTrue(report.contains("After text"))
 }
 @Test fun finalReportAcceptsFreshAudit(){
  val report=NoteRevisionPipeline.finalReport("Lecture","Audit body",20,19,emptyList(),emptyList())
  assertTrue(report.contains("Audit body"));assertTrue(report.contains("Freshness check"))
 }
 @Test fun finalReportRejectsStaleAudit(){
  try{NoteRevisionPipeline.finalReport("Lecture","Audit body",18,19,emptyList(),emptyList());fail("Expected stale audit rejection.")}
  catch(expected:IllegalArgumentException){assertEquals("The omission audit predates the latest note revision. Rerun the audit before final verification.",expected.message)}
 }
}
