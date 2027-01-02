package com.fatiguelab.app.domain.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage7NavigationTest {

    @Test
    fun allElevenDrawerScreensAreRealAndNoPlaceholdersRemain() {
        val drawerScreens = FatigueLabScreen.drawerScreens
        assertEquals(11, drawerScreens.size)
        assertTrue(
            "Aşama 7 ile hiçbir Drawer ekranı yer tutucu kalmamalı",
            drawerScreens.none { it.isPlaceholder },
        )
        for (screen in drawerScreens) {
            assertNotNull(FatigueLabScreen.fromRoute(screen.route))
        }
    }

    @Test
    fun racesAndHiitRoutesAreRealModuleScreensWithAutoVisibility() {
        val races = FatigueLabScreen.fromRoute("races")
        val hiit = FatigueLabScreen.fromRoute("hiit")
        assertEquals(FatigueLabScreen.RACES, races)
        assertEquals(FatigueLabScreen.HIIT, hiit)
        assertFalse(races!!.isPlaceholder)
        assertFalse(hiit!!.isPlaceholder)
        assertEquals(ModuleKey.RACES, races.module)
        assertEquals(ModuleKey.HIIT, hiit.module)
        assertEquals(DrawerCategory.TRAINING, races.category)
        assertEquals(DrawerCategory.CONDITIONING, hiit.category)

        val hiddenByDefault = buildDrawerContent(
            preferences = ModuleVisibilityPreferences(),
            records = ModuleRecordFlags.NONE,
        )
        val hiddenRoutes = hiddenByDefault.sections.flatMap { it.screens }.map { it.route }
        assertFalse("races" in hiddenRoutes)
        assertFalse("hiit" in hiddenRoutes)

        val shownWithRecords = buildDrawerContent(
            preferences = ModuleVisibilityPreferences(),
            records = ModuleRecordFlags(hasRaces = true, hasHiit = true),
        )
        val shownRoutes = shownWithRecords.sections.flatMap { it.screens }.map { it.route }
        assertTrue("races" in shownRoutes)
        assertTrue("hiit" in shownRoutes)
    }
}
