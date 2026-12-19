package com.stackapp.stack.offbalance

import org.junit.Assert.assertEquals
import org.junit.Test

class RunSessionTest {
    @Test fun acceptedRunsHaveIndependentTimers() {
        var now = 100L
        val session = RunSession { now }
        session.start(Difficulty.STEADY, -1, true, false)
        now += 3200
        assertEquals(1, session.fields(2)["run_number"])
        assertEquals(3L, session.fields(2)["elapsed_seconds"])
        assertEquals(0, session.fields(2)["trial_number"])
        session.start(Difficulty.CHAOS, 2, false, true)
        val fields = session.fields(0)
        assertEquals(2, fields["run_number"])
        assertEquals(0L, fields["elapsed_seconds"])
        assertEquals("tilt", fields["controls"])
        assertEquals(3, fields["trial_number"])
        assertEquals(1, fields["style_preview"])
    }

    @Test fun closestGoalMovesAfterRecord() {
        assertEquals(5, nextTarget(0, 0))
        assertEquals(4, nextTarget(2, 3))
        assertEquals(5, nextTarget(4, 3))
        assertEquals(10, nextTarget(5, 12))
    }

    @Test fun strainFollowsLoadAndMotion() {
        fun block(x: Float) = PiecePose(x, 0f, 0f, 2f, .5f, PieceKind.SLAB, 0)
        val centered = listOf(block(0f), block(0f))
        val slipping = listOf(block(0f), block(-.7f))
        assertEquals(Strain(), towerStrain(centered, emptyList(), 0f))
        assertEquals(Strain(1, -.7f), towerStrain(slipping, emptyList(), 0f))
        assertEquals(-.94f, towerStrain(slipping, centered, .1f).amount, .001f)
        assertEquals(2, towerStrain(centered + block(.9f), centered, .1f).layer)
    }
}
