package com.fatiguelab.app.domain.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage6NavigationTest {

    @Test
    fun strengthScreens_areImplementedAndNoLongerPlaceholders() {
        val implemented = FatigueLabScreen.progressHubStrengthScreens
        assertEquals(4, implemented.size)
        assertEquals(
            listOf(
                FatigueLabScreen.VOLUME_FREQUENCY,
                FatigueLabScreen.PERSONAL_RECORDS,
                FatigueLabScreen.STRENGTH_PROGRESS,
                FatigueLabScreen.STRENGTH_STANDARDS,
            ),
            implemented,
        )
        for (screen in implemented) {
            assertFalse("${screen.route} artık yer tutucu olmamalı", screen.isPlaceholder)
            assertEquals(DrawerCategory.STRENGTH, screen.category)
            assertNotNull(FatigueLabScreen.fromRoute(screen.route))
        }
        assertFalse(FatigueLabScreen.RACES.isPlaceholder)
        assertFalse(FatigueLabScreen.HIIT.isPlaceholder)
    }

    @Test
    fun progressTabAndAnalysisShortcuts_areConnectedToValidScreens() {
        val progress = FatigueLabScreen.fromRoute(BottomTab.PROGRESS.route)
        assertEquals(FatigueLabScreen.PROGRESS, progress)
        assertEquals(BottomTab.PROGRESS, progress!!.bottomTab)
        assertFalse(progress.isPlaceholder)
        assertNotNull(FatigueLabScreen.fromRoute(FatigueLabScreen.PERIOD_COMPARE.route))
        assertNotNull(FatigueLabScreen.fromRoute(FatigueLabScreen.TRAINING_LOAD.route))
        assertEquals(
            FatigueLabScreen.PROGRESS,
            BottomTab.PROGRESS.screen,
        )

        val drawerRoutes = FatigueLabScreen.drawerScreens.map { it.route }.toSet()
        for (screen in FatigueLabScreen.progressHubStrengthScreens + listOf(
            *FatigueLabScreen.progressHubAnalysisScreens.toTypedArray(),
        )) {
            assertTrue("${screen.route} Drawer'dan erişilebilir olmalı", screen.route in drawerRoutes)
        }
        assertEquals(
            listOf(FatigueLabScreen.PERIOD_COMPARE, FatigueLabScreen.TRAINING_LOAD),
            FatigueLabScreen.progressHubAnalysisScreens,
        )
    }
}
