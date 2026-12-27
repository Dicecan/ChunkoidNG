package com.noches.chunkoidng.core.io

import org.junit.Assert.assertEquals
import org.junit.Test

class JavaWorldImportTest {

    @Test
    fun resolveUniqueName_keepsBaseWhenUnused() {
        assertEquals("MyWorld", JavaWorldImport.resolveUniqueName("MyWorld", setOf("OtherWorld")))
    }

    @Test
    fun resolveUniqueName_appendsIncrementingSuffixOnCollision() {
        val existing = setOf("MyWorld", "MyWorld (2)", "MyWorld (3)")
        assertEquals("MyWorld (4)", JavaWorldImport.resolveUniqueName("MyWorld", existing))
    }

    @Test
    fun resolveUniqueName_fillsFirstGap() {
        val existing = setOf("MyWorld", "MyWorld (3)")
        assertEquals("MyWorld (2)", JavaWorldImport.resolveUniqueName("MyWorld", existing))
    }
}
