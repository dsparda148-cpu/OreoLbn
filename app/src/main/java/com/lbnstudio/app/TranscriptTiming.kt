package com.lbnstudio.app

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToLong

/** Encodes only token timing actually returned by sherpa-onnx; never fabricates alignment. */
object TranscriptTiming {
    fun encode(tokens: Array<String>, timestampsSeconds: FloatArray, sequence: Int, startMs: Long, endMs: Long): String? {
        if (tokens.isEmpty() || timestampsSeconds.size != tokens.size) return null
        val duration = (endMs - startMs).coerceAtLeast(0L)
        val entries = JSONArray()
        var previous = 0L
        for (i in tokens.indices) {
            val seconds = timestampsSeconds[i]
            if (!seconds.isFinite() || seconds < 0f) continue
            val relative = (seconds * 1000.0).roundToLong().coerceIn(0L, duration).coerceAtLeast(previous)
            previous = relative
            entries.put(JSONObject().put("token",tokens[i]).put("start_ms",startMs + relative))
        }
        if (entries.length() == 0) return null
        return JSONObject().put("schema_version",1).put("chunk_sequence",sequence)
            .put("chunk_start_ms",startMs).put("chunk_end_ms",endMs)
            .put("token_timestamps",entries).toString()
    }
}
