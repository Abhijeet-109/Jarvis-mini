package com.jarvis.assistant.voice.wakeword

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WakePhraseTokenizerTest {

    private val tokenizer: WakePhraseTokenizer by lazy {
        val file = File("src/main/assets/sherpa-kws/bpe_vocab.tsv")
        WakePhraseTokenizer.fromTsv(file.readText(Charsets.UTF_8))
    }

    private val validTokens: Set<String> by lazy {
        File("src/main/assets/sherpa-kws/tokens.txt")
            .readLines(Charsets.UTF_8)
            .filter { it.isNotBlank() }
            .map { it.substringBefore(' ') }
            .toSet()
    }

    @Test
    fun presetsEncodeToVerifiedTokensInTokensTxt() {
        for (preset in WakePhraseTokenizer.PRESET_PHRASES) {
            val result = tokenizer.encodePhrase(preset)
            assertTrue("Preset '$preset' must be valid: ${result.error}", result.isValid)
            for (line in result.encodedLines) {
                val pieces = line.substringBefore(" @").split(' ')
                for (piece in pieces) {
                    assertTrue("Unknown token '$piece' in '$line'", piece in validTokens)
                }
            }
        }
    }

    @Test
    fun customEnglishPhraseEncodesCleanly() {
        val result = tokenizer.encodePhrase("Hello Computer")
        assertTrue(result.isValid)
        assertEquals("Hello Computer", result.displayPhrase)
        assertTrue(result.sherpaStreamSpec.endsWith("@HELLO_COMPUTER"))
    }

    @Test
    fun rejectsEmptyShortAndNonAlphabeticPhrases() {
        assertFalse(tokenizer.encodePhrase("   ").isValid)
        assertFalse(tokenizer.encodePhrase("hi").isValid)
        assertFalse(tokenizer.encodePhrase("Jarvis 123").isValid)
        assertFalse(tokenizer.encodePhrase("Jarvis!").isValid)
    }
}
