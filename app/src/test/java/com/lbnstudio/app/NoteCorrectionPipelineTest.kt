package com.lbnstudio.app
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
class NoteCorrectionPipelineTest {
 private fun task()=NoteCorrectionTask(2,"Doctrine","The doctrine has two elements.",listOf(NoteCorrectionSource(7,"The lecturer explains a third exception with an example.","Status: PARTIAL\nPotentially missing: the third exception and example.")))
 @Test fun promptUsesOnlyLinkedSourceAndAudit(){val p=NoteCorrectionPipeline.prompt(task());assertTrue(p.contains("third exception and example"));assertTrue(p.contains("third exception with an example"));assertTrue(p.contains("Do not add outside facts"));assertTrue(p.contains("complete replacement section"))}
 @Test fun parsesMatchingSectionAndPreservesSourceIds(){val p=NoteCorrectionPipeline.parse("""{"section_ordinal":2,"proposed_heading":"Doctrine and exception","proposed_content":"Two elements, plus the lecturer's stated exception.","rationale":"Restores the exception described in block 7."}""",task());assertEquals(2,p.sectionOrdinal);assertEquals(listOf(7),p.sourceBlockIds);assertTrue(p.proposedContent.contains("exception"))}
 @Test(expected=IllegalArgumentException::class) fun rejectsInventedSectionOrdinal(){NoteCorrectionPipeline.parse("""{"section_ordinal":3,"proposed_heading":"Other","proposed_content":"Changed.","rationale":"Reason."}""",task())}
 @Test(expected=IllegalArgumentException::class) fun rejectsNoOpProposal(){NoteCorrectionPipeline.parse("""{"section_ordinal":2,"proposed_heading":"Doctrine","proposed_content":"The doctrine has two elements.","rationale":"No change."}""",task())}
}
