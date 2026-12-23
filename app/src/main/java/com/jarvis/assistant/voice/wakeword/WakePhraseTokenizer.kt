package com.jarvis.assistant.voice.wakeword

import java.util.Locale

data class WakePhraseResult(
    val displayPhrase: String,
    val encodedLines: List<String>,
    val error: String? = null,
) {
    val isValid: Boolean get() = error == null && encodedLines.isNotEmpty()
    val sherpaStreamSpec: String get() = encodedLines.joinToString("/")
}

/**
 * Pure-Kotlin Unigram BPE tokenizer matching the bundled sherpa-onnx GigaSpeech
 * `bpe.model` vocabulary (`bpe_vocab.tsv`), so users can choose preset or custom
 * wake phrases without any native SentencePiece dependency.
 */
class WakePhraseTokenizer(
    private val pieceScores: Map<String, Float>,
) {
    fun encodePhrase(rawPhrase: String): WakePhraseResult {
        val cleaned = rawPhrase
            .trim()
            .replace(Regex("""\s+"""), " ")

        if (cleaned.isEmpty()) {
            return WakePhraseResult(cleaned, emptyList(), "Enter a wake phrase.")
        }
        if (cleaned.length < 3) {
            return WakePhraseResult(cleaned, emptyList(), "Phrase is too short (at least 3 letters).")
        }
        if (cleaned.length > 32) {
            return WakePhraseResult(cleaned, emptyList(), "Phrase is too long (max 32 characters).")
        }
        if (!cleaned.matches(Regex("""^[A-Za-z' ]+$"""))) {
            return WakePhraseResult(cleaned, emptyList(), "Use English letters and spaces only.")
        }

        val upper = cleaned.uppercase(Locale.US)
        val tag = "@" + upper.replace(" ", "_")

        // Verified "All 4" preset: Jarvis, Wake up Jarvis, Hey Jarvis, OK Jarvis.
        if (upper == "ALL PRESETS" || upper == "ALL") {
            return WakePhraseResult(
                displayPhrase = "All presets",
                encodedLines = ALL_PRESET_LINES,
            )
        }
        if (upper == "JARVIS") {
            return WakePhraseResult(
                displayPhrase = "Jarvis",
                encodedLines = listOf(
                    "▁JA R VI S $tag",
                    "▁JA R V IS $tag",
                ),
            )
        }
        if (upper == "WAKE UP JARVIS") {
            return WakePhraseResult(
                displayPhrase = "Wake up Jarvis",
                encodedLines = listOf("▁WA KE ▁UP ▁JA R VI S $tag"),
            )
        }
        if (upper == "HEY JARVIS") {
            return WakePhraseResult(
                displayPhrase = "Hey Jarvis",
                encodedLines = listOf("▁HE Y ▁JA R VI S $tag"),
            )
        }
        if (upper == "OK JARVIS" || upper == "OKAY JARVIS") {
            return WakePhraseResult(
                displayPhrase = "OK Jarvis",
                encodedLines = listOf(
                    "▁O K ▁JA R VI S @OK_JARVIS",
                    "▁OKAY ▁JA R VI S @OK_JARVIS",
                ),
            )
        }

        val input = "▁" + upper.replace(" ", "▁")
        val tokens = viterbiEncode(input)
            ?: return WakePhraseResult(
                displayPhrase = cleaned,
                encodedLines = emptyList(),
                error = "Could not tokenize \"$cleaned\" with the offline model.",
            )

        return WakePhraseResult(
            displayPhrase = cleaned,
            encodedLines = listOf("${tokens.joinToString(" ")} $tag"),
        )
    }

    private fun viterbiEncode(text: String): List<String>? {
        val n = text.length
        val best = DoubleArray(n + 1) { NEG_INF }
        val backIdx = IntArray(n + 1) { -1 }
        val backTok = arrayOfNulls<String>(n + 1)
        best[0] = 0.0

        for (i in 0 until n) {
            if (best[i] <= NEG_INF / 2) continue
            val maxEnd = minOf(n, i + 20)
            for (j in i + 1..maxEnd) {
                val sub = text.substring(i, j)
                val score = pieceScores[sub] ?: continue
                val cand = best[i] + score
                if (cand > best[j]) {
                    best[j] = cand
                    backIdx[j] = i
                    backTok[j] = sub
                }
            }
        }
        if (best[n] <= NEG_INF / 2) return null

        val out = ArrayList<String>()
        var k = n
        while (k > 0) {
            val prev = backIdx[k]
            val tok = backTok[k] ?: return null
            out.add(tok)
            k = prev
        }
        out.reverse()
        return out
    }

    companion object {
        private const val NEG_INF = -1e18

        val PRESET_PHRASES = listOf("All presets", "Jarvis", "Wake up Jarvis", "Hey Jarvis", "OK Jarvis")

        val ALL_PRESET_LINES = listOf(
            "▁JA R VI S @JARVIS",
            "▁JA R V IS @JARVIS",
            "▁WA KE ▁UP ▁JA R VI S @WAKE_UP_JARVIS",
            "▁HE Y ▁JA R VI S @HEY_JARVIS",
            "▁O K ▁JA R VI S @OK_JARVIS",
            "▁OKAY ▁JA R VI S @OK_JARVIS",
        )

        const val DEFAULT_PHRASE = "All presets"
        val DEFAULT_ENCODED_SPEC: String = ALL_PRESET_LINES.joinToString("/")

        fun fromTsv(tsv: String): WakePhraseTokenizer {
            val map = HashMap<String, Float>(512)
            for (line in tsv.lineSequence()) {
                val trimmed = line.trimEnd()
                if (trimmed.isEmpty()) continue
                val tab = trimmed.indexOf('\t')
                if (tab <= 0) continue
                val piece = trimmed.substring(0, tab)
                val score = trimmed.substring(tab + 1).toFloatOrNull() ?: continue
                map[piece] = score
            }
            return WakePhraseTokenizer(map)
        }
    }
}
