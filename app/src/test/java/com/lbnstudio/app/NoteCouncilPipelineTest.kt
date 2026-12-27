package com.lbnstudio.app
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NoteCouncilPipelineTest {
 private fun raw(id:Int=1,omissions:String="[]",unsupported:String="[]") =
  """{"results":[{"block_id":$id,"observations":["Definition retained"],"omissions":$omissions,"unsupported_claims":$unsupported,"confidence":4,"rationale":"Compared the mapped note against the source block."}]}"""
 @Test fun reviewerPromptsHaveDistinctRolesAndSameSource(){
  val batch=NoteAuditBatch(0,listOf(NoteAuditSourceBlock(1,1,0,5000,"Source example",emptyList())))
  val a=NoteCouncilPipeline.prompt(batch,NoteCouncilPipeline.REVIEWER_FIDELITY)
  val b=NoteCouncilPipeline.prompt(batch,NoteCouncilPipeline.REVIEWER_CRITICAL)
  assertTrue(a.contains("FIDELITY reviewer"));assertTrue(b.contains("SKEPTICAL CLAIM reviewer"))
  assertTrue(a.contains("Source example"));assertTrue(b.contains("Source example"))
 }
 @Test fun parserAcceptsExactBlockAndConfidence(){
  val result=NoteCouncilPipeline.parseAndValidate(raw(),NoteCouncilPipeline.REVIEWER_FIDELITY,setOf(1))
  assertEquals(4,result.findings.single().confidence)
 }
 @Test fun parserRejectsInventedBlockIds(){
  try{NoteCouncilPipeline.parseAndValidate(raw(2),NoteCouncilPipeline.REVIEWER_FIDELITY,setOf(1));org.junit.Assert.fail("Expected unknown ID rejection")}
  catch(expected:IllegalArgumentException){assertTrue(expected.message!!.contains("omitted or invented"))}
 }
 @Test fun parserRequiresMissingSourceToBeFlagged(){
  try{NoteCouncilPipeline.parseAndValidate(raw(),NoteCouncilPipeline.REVIEWER_FIDELITY,setOf(1),setOf(1));org.junit.Assert.fail("Expected missing source flag")}
  catch(expected:IllegalArgumentException){assertTrue(expected.message!!.contains("without mapped notes"))}
 }
 @Test fun reportRecordsTheTwoActualModelNames(){
  val a=NoteCouncilPipeline.parseAndValidate(raw(),NoteCouncilPipeline.REVIEWER_FIDELITY,setOf(1))
  val b=NoteCouncilPipeline.parseAndValidate(raw(),NoteCouncilPipeline.REVIEWER_CRITICAL,setOf(1))
  val report=NoteCouncilPipeline.report(listOf(a to b),"Fidelity-7B","Skeptic-3B")
  assertTrue(report.contains("Fidelity-7B"));assertTrue(report.contains("Skeptic-3B"))
  assertTrue(report.contains("two distinct local model files"))
 }
 @Test fun reportSeparatesSharedAndReviewerSpecificConcerns(){
  val a=NoteCouncilPipeline.parseAndValidate(raw(1,"[\"missing example\"]","[\"unsupported date\"]"),NoteCouncilPipeline.REVIEWER_FIDELITY,setOf(1))
  val b=NoteCouncilPipeline.parseAndValidate(raw(1,"[\"missing example\"]","[\"unproven claim\"]"),NoteCouncilPipeline.REVIEWER_CRITICAL,setOf(1))
  val report=NoteCouncilPipeline.report(listOf(a to b))
  assertTrue(report.contains("Exact-text overlapping concerns: **1**"))
  assertTrue(report.contains("Fidelity-only concerns: **1**"))
  assertTrue(report.contains("Critical-review-only concerns: **1**"))
  assertTrue(report.contains("two distinct local model files"))
 }

 @Test fun councilAssignmentRejectsUsingSameModelTwice(){
  val models=listOf(CouncilModelEntry("a","Model A",File("a")),CouncilModelEntry("b","Model B",File("b")))
  try{validateCouncilModelAssignment(models,CouncilModelAssignment("a","a"));org.junit.Assert.fail("Expected duplicate role rejection")}
  catch(expected:IllegalArgumentException){assertTrue(expected.message!!.contains("different model files"))}
 }
 @Test fun councilAssignmentRejectsMissingModel(){
  val models=listOf(CouncilModelEntry("a","Model A",File("a")),CouncilModelEntry("b","Model B",File("b")))
  try{validateCouncilModelAssignment(models,CouncilModelAssignment("a","missing"));org.junit.Assert.fail("Expected missing model rejection")}
  catch(expected:IllegalArgumentException){assertTrue(expected.message!!.contains("still be installed"))}
 }
 @Test fun councilAssignmentAcceptsTwoDistinctInstalledModels(){
  val models=listOf(CouncilModelEntry("a","Model A",File("a")),CouncilModelEntry("b","Model B",File("b")))
  val result=validateCouncilModelAssignment(models,CouncilModelAssignment("b","a"))
  assertEquals("b",result.fidelityModelId);assertEquals("a",result.criticalModelId)
 }
}
