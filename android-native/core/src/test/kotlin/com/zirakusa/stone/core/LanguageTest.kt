package com.zirakusa.stone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LanguageTest {
    @Test fun isoCodesNamesAndSpanishNamesMapToOneCode() {
        assertEquals("en", Language.code("eng")); assertEquals("en", Language.code("EN")); assertEquals("en", Language.code("English"))
        assertEquals("es", Language.code("spa")); assertEquals("es", Language.code(" Español ")); assertEquals("es", Language.code("castellano"))
    }

    @Test fun emptyAndUnknownTagsHaveNoCode() {
        assertNull(Language.code("")); assertNull(Language.code("  "))
        assertNull(Language.code("xx")); assertNull(Language.code("Klingon"))
    }
}
