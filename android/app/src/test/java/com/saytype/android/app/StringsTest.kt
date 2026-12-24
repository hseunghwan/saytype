package com.saytype.android.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class StringsTest {
    private val korean = File("src/main/res/values-ko").listFiles { file -> file.extension == "xml" }.orEmpty().toList()

    @Test
    fun koreanParticlesAfterTheAppNameFitItsFinalConsonant() {
        val wrong = Regex("SayType(는|를|가|와|로(?!서))")
        val found = korean.flatMap { file -> file.readLines().filter(wrong::containsMatchIn).map { "${file.name}: ${it.trim()}" } }
        assertEquals(listOf<String>(), found)
        assertEquals(true, korean.isNotEmpty())
    }
}
