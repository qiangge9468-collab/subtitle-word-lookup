package com.codex.subtitlewordlookup.data

import org.junit.Assert.assertEquals
import org.junit.Test

class EnglishLemmatizerTest {
    @Test fun handlesRegularAndIrregularVerbForms() {
        assertEquals("head", EnglishLemmatizer.lemma("headed"))
        assertEquals("go", EnglishLemmatizer.lemma("went"))
        assertEquals("take", EnglishLemmatizer.lemma("taken"))
        assertEquals("make", EnglishLemmatizer.lemma("making"))
        assertEquals("run", EnglishLemmatizer.lemma("running"))
    }
}
