package org.valhallaos.launcher

import org.junit.Assert.assertEquals
import org.junit.Test
import org.valhallaos.launcher.ui.letterJump
import org.valhallaos.launcher.ui.letterOf
import org.valhallaos.launcher.ui.searchRank

class LettersTest {
    private val list = "#ABBBDD".toList()

    @Test
    fun accentsAndNumbers() {
        assertEquals('A', letterOf("Ágape"))
        assertEquals('O', letterOf("Ōkami"))
        assertEquals('#', letterOf("007 Nightfire"))
        assertEquals('#', letterOf("!!!"))
    }

    @Test
    fun whatStartsWithTheSearchComesFirst() {
        val found = listOf("metroid fusion gba", "grand theft auto v", "aladdin snes").sortedBy { searchRank(it, listOf("a")) }
        assertEquals(listOf("aladdin snes", "grand theft auto v", "metroid fusion gba"), found)
    }

    @Test
    fun forwardToTheNextLetter() {
        assertEquals(1, letterJump(list, 0, 1))
        assertEquals(5, letterJump(list, 2, 1))
        assertEquals("the last letter stays", 6, letterJump(list, 6, 1))
        assertEquals(-1, letterJump(emptyList(), 0, 1))
    }

    @Test
    fun backToTheStartOfTheLetterFirst() {
        assertEquals(2, letterJump(list, 4, -1))
        assertEquals(1, letterJump(list, 2, -1))
        assertEquals(0, letterJump(list, 0, -1))
    }
}
