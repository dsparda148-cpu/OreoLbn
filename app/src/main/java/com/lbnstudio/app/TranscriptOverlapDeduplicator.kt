package com.lbnstudio.app

import java.util.Locale

data class OverlapDeduplicationResult(
    val text: String,
    val removedWords: Int
)

/**
 * Removes only an exact, normalized word-prefix repeat when chunk source windows overlap.
 * This deliberately avoids fuzzy matching: uncertain speech is preserved rather than deleted.
 */
object TranscriptOverlapDeduplicator {
    private data class Word(val normalized: String, val endExclusive: Int)

    private val wordPattern = Regex("[\\p{L}\\p{N}]+(?:['’][\\p{L}\\p{N}]+)*")

    fun removeRepeatedPrefix(
        previousText: String,
        currentText: String,
        windowsOverlap: Boolean,
        minimumWords: Int = 4,
        maximumWords: Int = 100
    ): OverlapDeduplicationResult {
        if (!windowsOverlap || minimumWords < 1 || maximumWords < minimumWords) {
            return OverlapDeduplicationResult(currentText, 0)
        }
        val previous = words(previousText)
        val current = words(currentText)
        val limit = minOf(previous.size, current.size, maximumWords)
        if (limit < minimumWords) return OverlapDeduplicationResult(currentText, 0)

        var match = limit
        while (match >= minimumWords) {
            var equal = true
            val previousOffset = previous.size - match
            for (index in 0 until match) {
                if (previous[previousOffset + index].normalized != current[index].normalized) {
                    equal = false
                    break
                }
            }
            if (equal) {
                val cut = current[match - 1].endExclusive
                val remainder = currentText.substring(cut).dropWhile { it.isWhitespace() || it in ",;:.!?—–-" }
                return OverlapDeduplicationResult(remainder, match)
            }
            match--
        }
        return OverlapDeduplicationResult(currentText, 0)
    }

    private fun words(value: String): List<Word> =
        wordPattern.findAll(value).map {
            Word(it.value.lowercase(Locale.ROOT).replace('’', '\''), it.range.last + 1)
        }.toList()
}
