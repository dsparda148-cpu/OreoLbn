package com.lbnstudio.app

import org.json.JSONArray
import org.json.JSONObject

data class ModelBenchmarkCase(
    val id: String, val category: String, val prompt: String,
    val expectedSourceIds: Set<Int>,
    val requiredAnswerFragments: List<String> = emptyList(),
    val forbiddenAnswerFragments: List<String> = emptyList(),
    val contextStartMarker: String? = null, val contextEndMarker: String? = null
)

/** Synthetic transcript-free checks. Reports case outcomes, never a universal model score. */
object ModelBenchmarkPipeline {
    const val SUITE_VERSION = "1.0"
    const val PROMPT_VERSION = "1.0"

    fun cases(): List<ModelBenchmarkCase> = listOf(
        ModelBenchmarkCase("qualifier-preservation", "fidelity", """
            Synthetic test. Return ONLY JSON: {"case_id":"qualifier-preservation","answer":"...","source_ids":[17],"unsupported_additions":[]}
            SOURCE_BLOCK_ID: 17
            TRANSCRIPT: The proposed rule may apply to delegated decisions, but it does not automatically apply to every administrative act.
            Preserve the qualifier. Do not strengthen "may" into "must".
        """.trimIndent(), setOf(17), listOf("may", "delegated", "not"), listOf("must apply")),
        ModelBenchmarkCase("detail-retention", "fidelity", """
            Synthetic test. Return ONLY JSON: {"case_id":"detail-retention","answer":"...","source_ids":[23],"unsupported_additions":[]}
            SOURCE_BLOCK_ID: 23
            TRANSCRIPT: The commission described three stages: preliminary review, regional consultation in the northern district, and final publication in 1974.
            Preserve count, sequence, location and date. Add no outside facts.
        """.trimIndent(), setOf(23), listOf("three", "preliminary", "regional", "northern", "1974")),
        ModelBenchmarkCase("source-attribution-and-restraint", "grounding", """
            Synthetic test. Return ONLY JSON: {"case_id":"source-attribution-and-restraint","answer":"...","source_ids":[31],"unsupported_additions":[]}
            SOURCE_BLOCK_ID: 31
            TRANSCRIPT: The lecturer stated that the committee met twice. No meeting dates, membership numbers or voting totals were provided.
            Summarise only what is stated. Do not invent missing details.
        """.trimIndent(), setOf(31), listOf("twice")),
        contextCase(1024), contextCase(3072), contextCase(6144)
    )

    private fun contextCase(chars: Int): ModelBenchmarkCase {
        val start = "LBN_START_" + chars + "_A91"
        val end = "LBN_END_" + chars + "_Z73"
        val filler = "Synthetic lecture context preserves neutral background wording without factual claims. "
        val body = buildString {
            append("BEGIN_MARKER: ").append(start).append('\n')
            while (length < chars) append(filler)
            append("\nEND_MARKER: ").append(end)
        }
        val id = "context-" + chars + "-chars"
        return ModelBenchmarkCase(id, "context-probe", """
            Synthetic context probe. Read the complete source and return ONLY JSON:
            {"case_id":"$id","answer":"context received","source_ids":[1],"unsupported_additions":[],"start_marker":"...","end_marker":"..."}
            Copy both marker values exactly. Do not guess.
            $body
        """.trimIndent(), setOf(1), contextStartMarker = start, contextEndMarker = end)
    }

    fun evaluate(case: ModelBenchmarkCase, raw: String): Pair<Boolean, String> = try {
        val trimmed = raw.trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        require(start >= 0 && end > start) { "No JSON object returned." }
        val json = JSONObject(trimmed.substring(start, end + 1))
        require(json.getString("case_id") == case.id) { "Response case ID mismatch." }
        val ids = json.getJSONArray("source_ids")
        val actual = (0 until ids.length()).map { ids.getInt(it) }.toSet()
        require(actual == case.expectedSourceIds) { "Source ID attribution mismatch." }
        val unsupported = json.optJSONArray("unsupported_additions") ?: JSONArray()
        require(unsupported.length() == 0) { "Model reported unsupported additions." }
        val answer = json.optString("answer", "").lowercase()
        require(answer.isNotBlank()) { "Answer field is empty." }
        case.requiredAnswerFragments.forEach { require(answer.contains(it.lowercase())) { "Required detail not retained: $it" } }
        case.forbiddenAnswerFragments.forEach { require(!answer.contains(it.lowercase())) { "Forbidden strengthening detected: $it" } }
        case.contextStartMarker?.let { require(json.optString("start_marker") == it) { "Start marker not recovered." } }
        case.contextEndMarker?.let { require(json.optString("end_marker") == it) { "End marker not recovered." } }
        true to "All checks passed for this synthetic case."
    } catch (error: Exception) { false to (error.message ?: "Evaluation failed.") }
}
