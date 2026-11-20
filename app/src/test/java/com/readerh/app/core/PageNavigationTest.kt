package com.readerh.app.core

import org.junit.Assert.*
import org.junit.Test

class PageNavigationTest {
    @Test fun explicitRightTurnDoesNotDependOnSavedReadingDirection() {
        val value = ReaderPreferences(direction = ReadingDirection.LEFT_TO_RIGHT, turnMotion = PageTurnMotion.RIGHT)
        assertTrue(value.forwardTurnsRight)
        assertEquals(ReadingDirection.LEFT_TO_RIGHT, value.direction)
        assertEquals(1, PageNavigation.move(0, 5, false, true))
    }

    @Test fun motionCanFollowReadingDirectionOrOverrideIt() {
        assertFalse(ReaderPreferences().forwardTurnsRight)
        assertTrue(ReaderPreferences(direction = ReadingDirection.RIGHT_TO_LEFT).forwardTurnsRight)
        assertFalse(ReaderPreferences(direction = ReadingDirection.RIGHT_TO_LEFT, turnMotion = PageTurnMotion.LEFT).forwardTurnsRight)
    }

    @Test fun coverAndSpreadsAdvanceWithoutDroppingPages() {
        var page = 0
        val seen = mutableListOf<Int>()
        for (i in 0..2) {
            seen += PageNavigation.visiblePages(page, 5, true)
            page = PageNavigation.move(page, 5, true, true)
        }
        assertEquals(listOf(0, 1, 2, 3, 4), seen)
        assertEquals(1, PageNavigation.move(3, 5, true, false))
        assertEquals(0, PageNavigation.move(1, 5, true, false))
    }

    @Test fun evenPageCountKeepsTheLastUnpairedPage() {
        assertEquals(listOf(3), PageNavigation.visiblePages(3, 4, true))
        assertEquals(3, PageNavigation.move(1, 4, true, true))
        assertEquals(1, PageNavigation.move(3, 4, true, false))
    }

    @Test fun jumpAndBoundaryPositionsStayValid() {
        assertEquals(3, PageNavigation.normalizeForSpread(4, true))
        assertEquals(4, PageNavigation.normalizeForSpread(4, false))
        assertEquals(0, PageNavigation.move(0, 1, false, false))
        assertEquals(emptyList<Int>(), PageNavigation.visiblePages(0, 0, true))
    }

    @Test fun naturalOrderingHandlesLargeNumbersAndNestedChapters() {
        val names = listOf("chapter10/1.png", "chapter2/10.png", "chapter2/2.png", "chapter1/999999999999999999999.png")
        assertEquals(listOf(names[3], names[2], names[1], names[0]), names.sortedWith(NaturalOrder))
    }
}
