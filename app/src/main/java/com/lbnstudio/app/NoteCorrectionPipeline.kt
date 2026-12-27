package com.lbnstudio.app
import org.json.JSONObject
data class NoteCorrectionSource(val blockId:Int,val transcript:String,val finding:String)
data class NoteCorrectionTask(val sectionOrdinal:Int,val heading:String,val content:String,val sources:List<NoteCorrectionSource>)
data class NoteCorrectionProposal(val sectionOrdinal:Int,val originalHeading:String,val originalContent:String,val proposedHeading:String,val proposedContent:String,val rationale:String,val sourceBlockIds:List<Int>)
object NoteCorrectionPipeline {
 fun prompt(task:NoteCorrectionTask):String=buildString {
  appendLine("You are a conservative lecture-note correction assistant.")
  appendLine("Revise ONLY the supplied note section using ONLY the linked transcript and omission-audit findings.")
  appendLine("Preserve already-supported explanations, examples, anecdotes, qualifiers, terminology and structure.")
  appendLine("Restore missing source details where clearly supported. Remove or qualify unsupported claims only when the supplied transcript does not support them.")
  appendLine("Do not add outside facts, silently correct the lecturer, invent examples, or infer missing details.")
  appendLine("If the source is ambiguous, retain original wording and explain uncertainty in rationale.")
  appendLine("Return a complete replacement section, not a patch or summary. Keep Markdown.")
  appendLine("Return ONLY JSON with keys section_ordinal, proposed_heading, proposed_content, rationale.")
  appendLine("The section ordinal must be exactly " + task.sectionOrdinal + ".")
  appendLine();appendLine("ORIGINAL HEADING:");appendLine(task.heading)
  appendLine("ORIGINAL NOTE SECTION:");appendLine(task.content)
  task.sources.forEach { source ->
   appendLine();appendLine("===== TRANSCRIPT BLOCK " + source.blockId + " =====");appendLine(source.transcript)
   appendLine("AUDIT FINDING:");appendLine(source.finding)
  }
 }
 fun parse(raw:String,task:NoteCorrectionTask):NoteCorrectionProposal {
  val start=raw.indexOf('{');val end=raw.lastIndexOf('}')
  require(start>=0&&end>start){"Correction model did not return a JSON object."}
  val json=JSONObject(raw.substring(start,end+1))
  val ordinal=json.getInt("section_ordinal")
  require(ordinal==task.sectionOrdinal){"Correction model returned a different section ordinal."}
  val heading=json.getString("proposed_heading").trim()
  val content=json.getString("proposed_content").trim()
  val rationale=json.getString("rationale").trim()
  require(heading.isNotBlank()&&heading.length<=180){"Correction heading is empty or too long."}
  require(content.isNotBlank()&&content.length<=200000){"Correction content is empty or too large."}
  require(rationale.isNotBlank()&&rationale.length<=4000){"Correction rationale is missing or too long."}
  require(heading!=task.heading||content!=task.content){"Model proposed no change to this section."}
  return NoteCorrectionProposal(ordinal,task.heading,task.content,heading,content,rationale,task.sources.map{it.blockId}.distinct().sorted())
 }
}
