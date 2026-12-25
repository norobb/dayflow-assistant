package com.dayflow.app.ai

import com.dayflow.app.ai.DayflowAnalyzer.Companion.CLAUDE
import com.dayflow.app.ai.DayflowAnalyzer.Companion.LOCAL
import com.dayflow.app.ai.DayflowAnalyzer.Companion.OPENAI
import org.junit.Assert.assertEquals
import org.junit.Test

class DayflowAnalyzerTest {

    @Test
    fun cloudProviderGetsNoEmptyRequest() {
        // Unreadable PDF or failed transcript: nothing to send.
        assertEquals(LOCAL, DayflowAnalyzer.route(OPENAI, "", hasMedia = true, sendsMedia = false))
        assertEquals(LOCAL, DayflowAnalyzer.route(CLAUDE, " ", hasMedia = true, sendsMedia = false))
        // Anything with content still goes to the chosen provider.
        assertEquals(OPENAI, DayflowAnalyzer.route(OPENAI, "text", hasMedia = true, sendsMedia = false))
        assertEquals(OPENAI, DayflowAnalyzer.route(OPENAI, "", hasMedia = true, sendsMedia = true))
        assertEquals(CLAUDE, DayflowAnalyzer.route(CLAUDE, "text", hasMedia = false, sendsMedia = false))
    }
}
