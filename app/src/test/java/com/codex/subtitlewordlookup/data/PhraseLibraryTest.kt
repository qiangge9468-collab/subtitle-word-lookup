package com.codex.subtitlewordlookup.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhraseLibraryTest {
    @Test fun recognizesInflectedDirectionalLearningChunk() {
        val matches = PhraseLibrary.findMatches("we are headed down to camp".split(" "))
        val match = matches.single { it.definition.canonical == "head down to" }
        assertEquals("headed down to", match.text)
        assertEquals("learning_chunk", match.definition.type)
    }

    @Test fun recognizesIrregularPhrasalVerbForm() {
        val matches = PhraseLibrary.findMatches("we went through a lot".split(" "))
        assertTrue(matches.any { it.definition.canonical == "go through" && it.text == "went through" })
    }

    @Test fun recognizesSeparablePhrasalVerb() {
        val matches = PhraseLibrary.findMatches("check that beautiful lake out".split(" "))
        val match = matches.single { it.definition.canonical == "check out" }
        assertEquals("check that beautiful lake out", match.text)
    }

    @Test fun prefersCompleteContiguousExpression() {
        val matches = PhraseLibrary.findMatches("you should check it out".split(" "))
        val match = matches.single { it.startIndex == 2 }
        assertEquals("check it out", match.definition.canonical)
    }

    @Test fun keepsAdjacentIndependentPhrases() {
        val matches = PhraseLibrary.findMatches("we have to check out".split(" "))
        assertEquals(listOf("have to", "check out"), matches.map { it.definition.canonical })
    }
}
