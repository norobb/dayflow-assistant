package com.dayflow.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PluralResourceUsageTest {
    // A plurals ID passed to a string lookup compiles but throws Resources.NotFoundException at runtime.
    @Test
    fun pluralIdsAreNotReadAsStrings() {
        val sources = File("src/main/java").walk().filter { it.extension == "kt" }.toList()
        assertTrue("no sources found", sources.isNotEmpty())
        val misuse = Regex("""\b(stringResource|getString|getText)\(\s*(id\s*=\s*)?R\.plurals\.""")
        assertEquals(emptyList<String>(), sources.filter { misuse.containsMatchIn(it.readText()) }.map { it.name })
    }
}
