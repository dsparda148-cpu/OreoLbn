package com.lbnstudio.app

data class TranscriptSourceChunk(
    val chunkId: Long, val audioPartPosition: Int, val sequence: Int,
    val startMs: Long, val endMs: Long, val text: String
)

data class TranscriptStructuralUnit(
    val ordinal: Int, val kind: String, val text: String, val audioPartPosition: Int,
    val startMs: Long, val endMs: Long, val sourceChunkIds: List<Long>, val flags: List<String>
)

/** Deterministic, source-preserving first-pass structure; no inferred topic headings. */
object TranscriptStructurer {
    private const val MAX_BLOCK_CHARS = 1200
    private const val MAX_BLOCK_SENTENCES = 4
    private val sentenceBoundary = Regex("(?<=[.!?])\\s+(?=[\\p{Lu}\\p{N}])")

    fun structure(chunks: List<TranscriptSourceChunk>): List<TranscriptStructuralUnit> {
        val ordered = chunks.sortedWith(compareBy<TranscriptSourceChunk> { it.audioPartPosition }.thenBy { it.sequence })
        val result = mutableListOf<TranscriptStructuralUnit>()
        for (chunk in ordered) {
            val text = chunk.text.trim()
            if (text.isEmpty()) continue
            val sentences = sentenceBoundary.split(text).map { it.trim() }.filter { it.isNotEmpty() }
            var block = mutableListOf<String>()
            var blockLength = 0
            fun flush() {
                if (block.isEmpty()) return
                val value = block.joinToString(" ").trim()
                if (value.isNotEmpty()) result += TranscriptStructuralUnit(
                    result.size, "TRANSCRIPT_BLOCK", value, chunk.audioPartPosition,
                    chunk.startMs, chunk.endMs, listOf(chunk.chunkId),
                    if (chunk.startMs < 0L || chunk.endMs < chunk.startMs) listOf("INVALID_SOURCE_TIMING") else emptyList()
                )
                block = mutableListOf()
                blockLength = 0
            }
            for (sentence in sentences) {
                val extra = if (block.isEmpty()) sentence.length else sentence.length + 1
                if (block.isNotEmpty() && (block.size >= MAX_BLOCK_SENTENCES || blockLength + extra > MAX_BLOCK_CHARS)) flush()
                block += sentence
                blockLength += if (blockLength == 0) sentence.length else sentence.length + 1
            }
            flush()
        }
        return result
    }
}
