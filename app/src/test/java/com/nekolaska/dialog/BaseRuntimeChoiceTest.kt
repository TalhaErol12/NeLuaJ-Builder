package com.nekolaska.dialog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BaseRuntimeChoiceTest {
    @Test fun absentPreferenceAndLegacyIdeUseTheSameDefault() {
        val ide = "github.znzsofficial.neluaj"
        assertEquals(ide, BaseRuntimeChoice.selected(null))
        assertEquals(BaseRuntimeChoice.IDE, BaseRuntimeChoice.from(ide))
        assertNull(BaseRuntimeChoice.IDE.preference("unused"))
    }

    @Test fun previouslyEnteredStandardKeepsTheExactPackage() {
        val standard = "github.znzsofficial.neluaj.standard"
        assertEquals(BaseRuntimeChoice.STANDARD, BaseRuntimeChoice.from(standard))
        assertEquals(standard, BaseRuntimeChoice.STANDARD.preference("unused"))
        assertEquals(standard, BaseRuntimeChoice.CUSTOM.preference(" $standard "))
    }

    @Test fun customChoiceNeverFallsBackWhenUnavailable() {
        for (name in listOf("org.example.Runtime", "github.znzsofficial.neluaj.standard.dev")) {
            assertEquals(BaseRuntimeChoice.CUSTOM, BaseRuntimeChoice.from(name))
            assertEquals(name, BaseRuntimeChoice.selected(name))
            assertEquals(name, BaseRuntimeChoice.CUSTOM.preference(name))
        }
    }

    @Test fun explicitlyClearingCustomRestoresDefault() {
        for (name in listOf("", "  ")) {
            val preference = BaseRuntimeChoice.CUSTOM.preference(name)
            assertNull(preference)
            assertEquals("github.znzsofficial.neluaj", BaseRuntimeChoice.selected(preference))
        }
    }
}
