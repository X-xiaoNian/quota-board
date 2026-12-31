package com.glmquota.widget

import com.glmquota.widget.data.FocusMath
import com.glmquota.widget.data.FocusPhase
import com.glmquota.widget.data.FocusState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusEngineTest {

    @Test
    fun formatClock_roundsUpPartialSeconds() {
        assertEquals("00:00", FocusMath.formatClock(0L))
        assertEquals("00:01", FocusMath.formatClock(1L))
        assertEquals("00:01", FocusMath.formatClock(1000L))
        assertEquals("01:00", FocusMath.formatClock(60_000L))
        assertEquals("25:00", FocusMath.formatClock(25 * 60_000L))
    }

    @Test
    fun remainingAndLiquidLevel_tracksWallClockWhenRunning() {
        val now = 1_767_225_600_000L
        val state = FocusState(
            phase = FocusPhase.FOCUS,
            running = true,
            focusMinutes = 25,
            totalMs = 25 * FocusMath.MIN_MS,
            endAtMs = now + 10 * FocusMath.MIN_MS,
        )
        assertEquals(10 * FocusMath.MIN_MS, FocusMath.remainingMs(state, now))
        assertEquals(0.4f, FocusMath.liquidLevel(state, now), 0.001f)
    }

    @Test
    fun advanceIfFinished_completesFocusAndTransitionsToBreak() {
        val now = 1_767_225_600_000L
        val today = FocusMath.dayKeyOf(now)
        val runningFocus = FocusState(
            phase = FocusPhase.FOCUS,
            running = true,
            focusMinutes = 25,
            breakMinutes = 5,
            totalMs = 25 * FocusMath.MIN_MS,
            endAtMs = now - 500L,
            todayKey = today,
            todaySessions = 1,
            todayMinutes = 25,
        )

        val (next, completedFocus) = FocusMath.advanceIfFinished(runningFocus, now)
        assertTrue(completedFocus)
        assertEquals(FocusPhase.BREAK, next.phase)
        assertFalse(next.running)
        assertEquals(2, next.todaySessions)
        assertEquals(50, next.todayMinutes)
        assertEquals(5 * FocusMath.MIN_MS, next.pausedRemainingMs)
        assertEquals(25, next.lastCompletedFocusMinutes)
    }

    @Test
    fun advanceIfFinished_finishesBreakBackToIdleWithoutAddingFocusMinutes() {
        val now = 1_767_225_600_000L
        val runningBreak = FocusState(
            phase = FocusPhase.BREAK,
            running = true,
            focusMinutes = 45,
            breakMinutes = 10,
            totalMs = 10 * FocusMath.MIN_MS,
            endAtMs = now,
            todaySessions = 1,
            todayMinutes = 45,
        )

        val (next, completedFocus) = FocusMath.advanceIfFinished(runningBreak, now)
        assertFalse(completedFocus)
        assertEquals(FocusPhase.IDLE, next.phase)
        assertEquals(45 * FocusMath.MIN_MS, next.totalMs)
        assertEquals(1, next.todaySessions)
        assertEquals(45, next.todayMinutes)
    }

    @Test
    fun extend_addsMinutesAndCapsAt120Min() {
        val now = 1_767_225_600_000L
        val state = FocusState(
            phase = FocusPhase.FOCUS,
            running = true,
            totalMs = 25 * FocusMath.MIN_MS,
            endAtMs = now + 5 * FocusMath.MIN_MS,
        )
        val extended = FocusMath.extend(state, 5, now)
        assertEquals(30 * FocusMath.MIN_MS, extended.totalMs)
        assertEquals(10 * FocusMath.MIN_MS, FocusMath.remainingMs(extended, now))
    }

    @Test
    fun computeStreak_supportsTodayAndYesterdayGrace() {
        val now = 1_767_225_600_000L
        val d0 = FocusMath.dayKeyOf(now)
        val d1 = FocusMath.dayKeyOf(now - FocusMath.DAY_MS)
        val d2 = FocusMath.dayKeyOf(now - 2 * FocusMath.DAY_MS)

        assertEquals(3, FocusMath.computeStreak(mapOf(d0 to 25, d1 to 50, d2 to 15), now))
        assertEquals(2, FocusMath.computeStreak(mapOf(d1 to 30, d2 to 20), now))
        assertEquals(0, FocusMath.computeStreak(mapOf(d2 to 45), now))
    }

    @Test
    fun buildHistory7d_alwaysProducesSevenDaysEndingToday() {
        val now = 1_767_225_600_000L
        val today = FocusMath.dayKeyOf(now)
        val history = FocusMath.buildHistory7d(mapOf(today to 60), now)
        assertEquals(7, history.size)
        assertEquals(today, history.last().dayKey)
        assertEquals("今", history.last().label)
        assertEquals(60, history.last().minutes)
    }
}
