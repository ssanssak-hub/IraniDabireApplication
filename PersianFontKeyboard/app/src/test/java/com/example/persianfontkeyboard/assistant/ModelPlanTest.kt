package com.example.persianfontkeyboard.assistant

import org.junit.Assert.*
import org.junit.Test

class ModelPlanTest {
    private val gb = 1_000_000_000L
    private fun specs(ram: Long) = DeviceAdvisor.Specs("p", "14", "c", 8, ram, ram / 2, 50 * gb, true)

    @Test fun smallerPhoneGetsSmallerContext() {
        val big = ModelPlan.of(AiModel.MAX.bytes, 15 * gb, 8 * gb, 4)
        val small = ModelPlan.of(AiModel.MAX.bytes, 5_600_000_000L, 2 * gb, 4)
        assertNull(big.liteTokens)
        assertEquals(1536, small.context)
        assertEquals(3, ModelPlan.of(AiModel.MAX.bytes, 15 * gb, 8 * gb, 4, penalty = 9).step)
    }

    @Test fun heavyModelsAllowedOnSixAndEightGb() {
        for (ram in listOf(5_600_000_000L, 7_500_000_000L)) {
            assertNull(DeviceAdvisor.blocker(specs(ram), AiModel.MAX))
            assertTrue(DeviceAdvisor.compact(specs(ram), AiModel.MAX))
        }
        assertNotNull(DeviceAdvisor.blocker(specs(3_800_000_000L), AiModel.MAX))
        assertNotEquals(AiModel.MAX, DeviceAdvisor.recommend(specs(7_500_000_000L), AiModel.ALL))
    }

    @Test fun threadsUseBigCores() {
        assertEquals(4, ModelPlan.threads(listOf(1800L, 1800L, 1800L, 1800L, 2400L, 2400L, 2400L, 3000L), 8))
        assertEquals(4, ModelPlan.threads(emptyList(), 8))
    }
}
