package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimSoundPlanTest {
    @Test
    fun fourChoicesMapToPlans() {
        assertEquals(AnimSoundPlan.Plan(true, false, false), AnimSoundPlan.plan(0))
        assertEquals(AnimSoundPlan.Plan(false, false, false), AnimSoundPlan.plan(1))
        assertEquals(AnimSoundPlan.Plan(false, false, true), AnimSoundPlan.plan(2))
        assertEquals(AnimSoundPlan.Plan(true, true, true), AnimSoundPlan.plan(3))
    }

    @Test
    fun unknownChoiceFallsBackToSilentMp4WithSoundFile() {
        assertEquals(AnimSoundPlan.plan(3), AnimSoundPlan.plan(9))
    }

    @Test
    fun rememberedChoiceRange() {
        assertFalse(AnimSoundPlan.isRemembered(AnimSoundPlan.ASK_EVERY_TIME))
        for (i in 0..3) assertTrue(AnimSoundPlan.isRemembered(i))
        assertFalse(AnimSoundPlan.isRemembered(4))
    }

    @Test
    fun askOnlyWhenFormatHasNoSoundAndContentDoes() {
        assertTrue(AnimSoundPlan.needsAsk(silentOnlyFormat = false, hasSound = true))
        assertFalse(AnimSoundPlan.needsAsk(silentOnlyFormat = false, hasSound = false))
        assertFalse(AnimSoundPlan.needsAsk(silentOnlyFormat = true, hasSound = true))
    }
}
