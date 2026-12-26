package org.valhallaos.launcher

import org.valhallaos.launcher.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UxModelsTest {
    @Test fun sealNeedsEvidence() {
        assertEquals(CompatibilitySeal.VERIFIED, compatibilitySeal(PresetStatus.VERIFIED, true, 0))
        assertEquals(CompatibilitySeal.CANDIDATE, compatibilitySeal(PresetStatus.VERIFIED, false, 0))
        assertEquals(CompatibilitySeal.BROKEN, compatibilitySeal(PresetStatus.CANDIDATE, false, 3))
    }
    @Test fun fallbackIsSafe() { assertFalse(FALLBACK_CHAIN.any { it.contains("delete") }) }
    @Test fun suspendNeverSilentKill() {
        assertTrue(suspendAction(SuspendState.SUSPENDED, false).contains("warn"))
    }
    @Test fun macroLimits() {
        assertTrue(macroAllowed(4, 500, false)); assertFalse(macroAllowed(99, 500, false))
        assertFalse(macroAllowed(2, 500, true))
    }
    @Test fun helpPlain() { assertEquals("Tudo certo", diagnose(60, 0, 50).first().title) }
}
