package com.lbnstudio.app
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class NoteRevisionEvidence(val id:Long,val source:String,val oldHeading:String,val oldContent:String,val newHeading:String,val newContent:String,val createdAt:Long)
data class NoteSourcePassage(val blockOrdinal:Int,val audioPartPosition:Int,val startMs:Long,val endMs:Long,val sourceChunkIds:List<Long>,val transcript:String)

object NoteRevisionPipeline {
 fun sourceMarkdown(heading:String,passages:List<NoteSourcePassage>):String=buildString {
  appendLine("# Transcript evidence: $heading");appendLine()
  appendLine("> Exact stored transcript-structure passages linked to this section. These references establish provenance, not completeness or factual correctness.");appendLine()
  if(passages.isEmpty())appendLine("No transcript passages are linked to this section.")
  passages.forEach{s->appendLine("## Source block ${s.blockOrdinal}");appendLine();appendLine("- Audio part: ${s.audioPartPosition}");appendLine("- Source time: ${time(s.startMs)}–${time(s.endMs)}");appendLine("- Transcript chunk IDs: ${s.sourceChunkIds.joinToString(", ").ifBlank{"not recorded"}}");appendLine();appendLine(s.transcript);appendLine()}
 }.trim()
 fun historyMarkdown(heading:String,revisions:List<NoteRevisionEvidence>):String=buildString {
  appendLine("# Revision history: $heading");appendLine()
  if(revisions.isEmpty())appendLine("No saved revisions exist for this section yet.")
  revisions.forEachIndexed{i,r->appendLine("## Revision ${i+1} · ${r.source}");appendLine();appendLine("- Recorded: ${date(r.createdAt)}");appendLine();appendLine("### Before");appendLine();appendLine("**${r.oldHeading}**");appendLine();appendLine(r.oldContent);appendLine();appendLine("### After");appendLine();appendLine("**${r.newHeading}**");appendLine();appendLine(r.newContent);appendLine()}
 }.trim()
 fun finalReport(title:String,auditMarkdown:String,auditedAt:Long,latestRevisionAt:Long,sections:List<Pair<String,List<NoteSourcePassage>>>,revisions:List<NoteRevisionEvidence>):String {
  require(auditedAt>=latestRevisionAt){"The omission audit predates the latest note revision. Rerun the audit before final verification."}
  return buildString {
   appendLine("# Final Verification & Source Provenance");appendLine();appendLine("**Lecture:** $title");appendLine("**Latest semantic audit:** ${date(auditedAt)}");appendLine("**Latest recorded note revision:** ${if(latestRevisionAt==0L)"None" else date(latestRevisionAt)}");appendLine()
   appendLine("> Freshness check: the saved semantic omission audit is at least as recent as every recorded note revision. This is not proof of factual correctness and does not guarantee that the model detected every omission.");appendLine();appendLine("---");appendLine();appendLine(auditMarkdown);appendLine();appendLine("---");appendLine();appendLine("# Section-by-section transcript provenance")
   sections.forEach{(heading,sources)->appendLine();appendLine(sourceMarkdown(heading,sources))}
   appendLine();appendLine("---");appendLine();appendLine("# Complete revision ledger")
   if(revisions.isEmpty())appendLine("No note revisions have been recorded.")
   revisions.forEachIndexed{i,r->appendLine();appendLine("## ${i+1}. ${r.source} · ${date(r.createdAt)}");appendLine();appendLine("**Before — ${r.oldHeading}**");appendLine();appendLine(r.oldContent);appendLine();appendLine("**After — ${r.newHeading}**");appendLine();appendLine(r.newContent)}
  }.trim()
 }
 private fun time(ms:Long):String{val s=ms/1000L;return String.format(Locale.ROOT,"%02d:%02d:%02d",s/3600,(s%3600)/60,s%60)}
 private fun date(ms:Long):String=SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.ROOT).format(Date(ms))
}
