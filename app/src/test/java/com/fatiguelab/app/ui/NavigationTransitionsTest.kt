package com.fatiguelab.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationTransitionsTest {

    @Test
    fun screenTransitions_stayWithinThreeHundredMilliseconds() {
        assertTrue(NavigationTransitions.DURATION_MS in 1..300)
        assertTrue(NavigationTransitions.EXIT_MS in 1..300)
        assertTrue(NavigationTransitions.DURATION_MS <= NavigationTransitions.MAX_ALLOWED_MS)
        assertEquals(300, NavigationTransitions.MAX_ALLOWED_MS)
    }
}
