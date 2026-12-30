package com.shiguang.app

import com.shiguang.app.domain.BlockStatus
import com.shiguang.app.domain.MINUTE_MS
import com.shiguang.app.domain.PlanSlot
import com.shiguang.app.domain.clipSlotToDay
import com.shiguang.app.domain.dayStartMillis
import com.shiguang.app.domain.dayStartMillis as dayStart
import com.shiguang.app.domain.findNextFreeGap
import com.shiguang.app.domain.findPlanConflicts
import com.shiguang.app.domain.layoutOverlappingSlots
import com.shiguang.app.domain.planFlexibleShift
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class PlanSchedulerTest {
    private val day = LocalDate.of(2026, 12, 30).toEpochDay()
    private val start = dayStart(day, ZoneId.of("Asia/Shanghai"))
    private fun at(minute: Int): Long = start + minute * MINUTE_MS

    private fun slot(id: String, from: Int, to: Int, fixed: Boolean = false) =
        PlanSlot(id, id, at(from), at(to), fixed)

    @Test
    fun adjacentIntervals_doNotConflict_halfOpen() {
        val slots = listOf(slot("a", 9 * 60, 10 * 60))
        assertTrue(findPlanConflicts(slots, at(10 * 60), at(11 * 60)).isEmpty())
        assertEquals(1, findPlanConflicts(slots, at(10 * 60 - 1), at(11 * 60)).size)
    }

    @Test
    fun extendExample_shiftsFlexibleNextBlockByFiveMinutes() {
        // 15:30–17:30 延长到 17:35；17:30–18:00 的弹性事项顺延到 17:35–18:05，18:10 的事项不动。
        val current = slot("dev", 15 * 60 + 30, 17 * 60 + 30)
        val work = slot("timesheet", 17 * 60 + 30, 18 * 60)
        val later = slot("later", 18 * 60 + 10, 19 * 60)
        val result = planFlexibleShift(listOf(current, work, later), "dev", current.startAt, at(17 * 60 + 35))
        assertTrue(result.success)
        assertEquals(at(17 * 60 + 35) to at(18 * 60 + 5), result.moved["timesheet"])
        assertFalse(result.moved.containsKey("later"))
    }

    @Test
    fun fixedBlock_isNeverMoved_andFailsWholeShift() {
        val current = slot("dev", 15 * 60 + 30, 17 * 60 + 30)
        val fixed = slot("meeting", 17 * 60 + 30, 18 * 60, fixed = true)
        val result = planFlexibleShift(listOf(current, fixed), "dev", current.startAt, at(17 * 60 + 35))
        assertFalse(result.success)
        assertEquals(listOf("meeting"), result.fixedConflicts.map { it.id })
        assertTrue(result.moved.isEmpty())
    }

    @Test
    fun cascade_pushesMultipleFlexibleBlocksWithoutOverlap() {
        val current = slot("dev", 15 * 60 + 30, 17 * 60 + 30)
        val a = slot("a", 17 * 60 + 30, 18 * 60) // 30m
        val b = slot("b", 18 * 60, 18 * 60 + 20) // 20m
        val result = planFlexibleShift(listOf(current, a, b), "dev", current.startAt, at(17 * 60 + 40))
        assertTrue(result.success)
        assertEquals(at(17 * 60 + 40) to at(18 * 60 + 10), result.moved["a"])
        assertEquals(at(18 * 60 + 10) to at(18 * 60 + 30), result.moved["b"])
    }

    @Test
    fun nextFreeGap_findsFirstFitAfterConflicts() {
        val slots = listOf(slot("a", 9 * 60, 10 * 60), slot("b", 10 * 60 + 15, 11 * 60))
        val gap = findNextFreeGap(slots, at(9 * 60 + 30), 45 * MINUTE_MS)
        assertEquals(at(11 * 60), gap)
    }

    @Test
    fun overlappingLayout_assignsColumnsAndSharesWidth() {
        val slots = listOf(
            slot("a", 9 * 60, 10 * 60 + 30),
            slot("b", 9 * 60 + 30, 10 * 60),
            slot("c", 11 * 60, 12 * 60)
        )
        val layout = layoutOverlappingSlots(slots)
        assertEquals(2, layout["a"]!!.columnCount)
        assertEquals(2, layout["b"]!!.columnCount)
        assertTrue(layout["a"]!!.column != layout["b"]!!.column)
        assertEquals(1, layout["c"]!!.columnCount)
    }

    @Test
    fun overnightBlock_isClippedIntoSeparateDaySegments() {
        val slots = listOf(PlanSlot("night", "night", at(23 * 60), start + 24 * 60 * MINUTE_MS + 60 * MINUTE_MS))
        val first = clipSlotToDay(slots[0], day)!!
        val second = clipSlotToDay(slots[0], day + 1)!!
        assertEquals(at(23 * 60), first.first)
        assertEquals(dayStart(day + 1, ZoneId.of("Asia/Shanghai")), first.second)
        assertEquals(dayStart(day + 1, ZoneId.of("Asia/Shanghai")), second.first)
        assertEquals(start + 25 * 60 * MINUTE_MS, second.second)
    }
}
