package com.fatiguelab.app.domain.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerNavigationTest {

    @Test
    fun drawerScreens_haveThreeCategoriesAndElevenScreens() {
        val screens = FatigueLabScreen.drawerScreens
        assertEquals("Yan menüde 11 ekran olmalı", 11, screens.size)
        assertEquals(
            "Antrenmanın kategorisi 5 ekran içermeli",
            5,
            screens.count { it.category == DrawerCategory.TRAINING },
        )
        assertEquals(
            "Kuvvet kategorisi 5 ekran içermeli",
            5,
            screens.count { it.category == DrawerCategory.STRENGTH },
        )
        assertEquals(
            "Kondisyon kategorisi 1 ekran içermeli",
            1,
            screens.count { it.category == DrawerCategory.CONDITIONING },
        )
        assertEquals(
            "Kategori başlıkları sırası ve adları sabit olmalı",
            listOf("Antrenmanın", "Kuvvet", "Kondisyon"),
            DrawerCategory.entries.map { it.titleTr },
        )
        assertEquals(listOf("Genel Bakış", "Antrenman Yükü", "Tüm Antrenmanlar", "Yarışlar & Müsabakalar", "Dönem vs Dönem"),
            screens.filter { it.category == DrawerCategory.TRAINING }.map { it.titleTr })
        assertEquals(listOf("Hacim & Frekans", "Kas Haritası", "Kişisel Rekorlar", "Kuvvet Gelişimi", "Kuvvet Standartları"),
            screens.filter { it.category == DrawerCategory.STRENGTH }.map { it.titleTr })
        assertEquals(listOf("HIIT"),
            screens.filter { it.category == DrawerCategory.CONDITIONING }.map { it.titleTr })
        assertEquals(listOf(FatigueLabScreen.SETTINGS, FatigueLabScreen.ABOUT), FatigueLabScreen.drawerFooterScreens)
    }

    @Test
    fun resolveModuleVisibility_rulesMatchLockedOwnerDecision() {
        assertFalse("Otomatik + kayıt yok → gizli", resolveModuleVisibility(ModuleVisibility.AUTO, hasRecords = false))
        assertTrue("Otomatik + kayıt var → görünür", resolveModuleVisibility(ModuleVisibility.AUTO, hasRecords = true))
        assertTrue("Göster her zaman görünür", resolveModuleVisibility(ModuleVisibility.SHOW, hasRecords = false))
        assertFalse("Gizle her zaman gizli", resolveModuleVisibility(ModuleVisibility.HIDE, hasRecords = true))
    }

    @Test
    fun buildDrawerContent_autoWithoutRecords_hidesRacesHiitAndEmptyConditioningSection() {
        val content = buildDrawerContent(
            preferences = ModuleVisibilityPreferences(),
            records = ModuleRecordFlags.NONE,
        )
        assertFalse(content.sections.any { it.category == DrawerCategory.CONDITIONING })
        val visible = content.sections.flatMap { it.screens }
        assertEquals(9, visible.size)
        assertFalse(FatigueLabScreen.RACES in visible)
        assertFalse(FatigueLabScreen.HIIT in visible)
        assertEquals(listOf(FatigueLabScreen.SETTINGS, FatigueLabScreen.ABOUT), content.footer)
        assertEquals(11, content.visibleCount)
    }

    @Test
    fun buildDrawerContent_autoShowsModulesOnlyWhenRecordsExist() {
        val content = buildDrawerContent(
            preferences = ModuleVisibilityPreferences(),
            records = ModuleRecordFlags(hasRaces = true, hasHiit = true),
        )
        assertEquals(3, content.sections.size)
        val visible = content.sections.flatMap { it.screens }
        assertEquals(11, visible.size)
        assertTrue(FatigueLabScreen.RACES in visible)
        assertTrue(FatigueLabScreen.HIIT in visible)
        assertEquals(13, content.visibleCount)

        val racesOnly = buildDrawerContent(
            preferences = ModuleVisibilityPreferences(),
            records = ModuleRecordFlags(hasRaces = true, hasHiit = false),
        )
        val racesOnlyVisible = racesOnly.sections.flatMap { it.screens }
        assertTrue(FatigueLabScreen.RACES in racesOnlyVisible)
        assertFalse(FatigueLabScreen.HIIT in racesOnlyVisible)
        assertFalse(racesOnly.sections.any { it.category == DrawerCategory.CONDITIONING })
    }

    @Test
    fun buildDrawerContent_showAndHidePreferencesOverrideRecordPresence() {
        val forcedShow = buildDrawerContent(
            preferences = ModuleVisibilityPreferences(
                races = ModuleVisibility.SHOW,
                hiit = ModuleVisibility.SHOW,
            ),
            records = ModuleRecordFlags.NONE,
        )
        val shown = forcedShow.sections.flatMap { it.screens }
        assertTrue(FatigueLabScreen.RACES in shown)
        assertTrue(FatigueLabScreen.HIIT in shown)
        assertEquals(3, forcedShow.sections.size)

        val forcedHide = buildDrawerContent(
            preferences = ModuleVisibilityPreferences(
                races = ModuleVisibility.HIDE,
                hiit = ModuleVisibility.HIDE,
            ),
            records = ModuleRecordFlags(hasRaces = true, hasHiit = true),
        )
        val hidden = forcedHide.sections.flatMap { it.screens }
        assertFalse(FatigueLabScreen.RACES in hidden)
        assertFalse(FatigueLabScreen.HIIT in hidden)
        assertEquals(2, forcedHide.sections.size)

        val mixed = buildDrawerContent(
            preferences = ModuleVisibilityPreferences(
                races = ModuleVisibility.AUTO,
                hiit = ModuleVisibility.HIDE,
            ),
            records = ModuleRecordFlags(hasRaces = true, hasHiit = true),
        )
        val mixedVisible = mixed.sections.flatMap { it.screens }
        assertTrue(FatigueLabScreen.RACES in mixedVisible)
        assertFalse(FatigueLabScreen.HIIT in mixedVisible)
    }

    @Test
    fun bottomTabs_matchRequiredFourTabs() {
        assertEquals(
            listOf("Genel Bakış", "Antrenmanlar", "Kas Haritası", "Gelişim"),
            BottomTab.entries.map { it.titleTr },
        )
        assertEquals(
            listOf("overview", "workouts", "muscle_map", "progress"),
            BottomTab.entries.map { it.route },
        )
        for (tab in BottomTab.entries) {
            assertEquals(tab, tab.screen.bottomTab)
        }
        assertEquals(4, BottomTab.entries.size)
        assertEquals(FatigueLabScreen.PROGRESS, FatigueLabScreen.fromRoute("progress"))
    }

    @Test
    fun moduleVisibilityFromStorage_corruptValueFallsBackToAuto() {
        assertEquals(ModuleVisibility.AUTO, ModuleVisibility.fromStorage(null))
        assertEquals(ModuleVisibility.AUTO, ModuleVisibility.fromStorage("bozuk"))
        assertEquals(ModuleVisibility.SHOW, ModuleVisibility.fromStorage("SHOW"))
        assertEquals(ModuleVisibility.HIDE, ModuleVisibility.fromStorage(" HIDE "))
    }

    @Test
    fun stagePlaceholders_areAssignedToStage6AndStage7() {
        for (screen in listOf(
            FatigueLabScreen.VOLUME_FREQUENCY,
            FatigueLabScreen.PERSONAL_RECORDS,
            FatigueLabScreen.STRENGTH_PROGRESS,
            FatigueLabScreen.STRENGTH_STANDARDS,
        )) {
            assertEquals(ScreenStage.STAGE_6, screen.stage)
        }
        assertEquals(ScreenStage.STAGE_7, FatigueLabScreen.RACES.stage)
        assertEquals(ScreenStage.STAGE_7, FatigueLabScreen.HIIT.stage)
        assertEquals(ModuleKey.RACES, FatigueLabScreen.RACES.module)
        assertEquals(ModuleKey.HIIT, FatigueLabScreen.HIIT.module)
    }
}
