package com.shiguang.app.domain

import kotlin.math.max
import kotlin.math.min

/** 时间规划冲突计算使用的纯数据模型。 */
data class PlanSlot(
    val id: String,
    val title: String,
    val startAt: Long,
    val endAt: Long,
    val fixed: Boolean = false,
    val status: String = BlockStatus.PLANNED
)

data class PlanShiftResult(
    val moved: Map<String, Pair<Long, Long>>,
    val fixedConflicts: List<PlanSlot>,
    val currentStartAt: Long,
    val currentEndAt: Long
) {
    val success: Boolean get() = fixedConflicts.isEmpty()
}

private fun PlanSlot.isActiveForConflict(): Boolean =
    status != BlockStatus.FINISHED && status != BlockStatus.SKIPPED

/** 时间区间左闭右开：相邻不算冲突。 */
fun findPlanConflicts(
    slots: List<PlanSlot>,
    startAt: Long,
    endAt: Long,
    excludeId: String? = null
): List<PlanSlot> {
    if (endAt <= startAt) return emptyList()
    return slots.filter {
        it.id != excludeId && it.isActiveForConflict() &&
            it.startAt < endAt && it.endAt > startAt
    }.sortedWith(compareBy<PlanSlot> { it.startAt }.thenBy { it.endAt })
}

/**
 * 尝试把当前事项调整到 [newStartAt]–[newEndAt]。
 * 与新区间重叠的弹性事项依次紧贴前一项顺延；一旦遇到固定事项则整次调整失败、不修改任何数据。
 */
fun planFlexibleShift(
    slots: List<PlanSlot>,
    currentId: String,
    newStartAt: Long,
    newEndAt: Long
): PlanShiftResult {
    if (newEndAt <= newStartAt) {
        return PlanShiftResult(emptyMap(), emptyList(), newStartAt, newEndAt)
    }
    val others = slots.filter { it.id != currentId && it.isActiveForConflict() }
        .sortedWith(compareBy<PlanSlot> { it.startAt }.thenBy { it.endAt })
    val moved = linkedMapOf<String, Pair<Long, Long>>()
    val fixed = mutableListOf<PlanSlot>()
    val handled = mutableSetOf<String>()
    var cursorEnd = newEndAt

    while (true) {
        val next = others.firstOrNull {
            it.id !in handled && it.startAt < cursorEnd && it.endAt > newStartAt
        } ?: break
        handled.add(next.id)
        if (next.fixed) {
            fixed.add(next)
        } else {
            val duration = next.endAt - next.startAt
            val shiftedStart = cursorEnd
            val shiftedEnd = shiftedStart + duration
            moved[next.id] = shiftedStart to shiftedEnd
            cursorEnd = shiftedEnd
        }
    }
    return PlanShiftResult(moved, fixed, newStartAt, newEndAt)
}

/** 找到 [afterStart] 之后第一个能容纳 [durationMs] 的空档，按 15 分钟吸附。 */
fun findNextFreeGap(
    slots: List<PlanSlot>,
    afterStart: Long,
    durationMs: Long,
    excludeId: String? = null,
    searchDays: Int = 14
): Long {
    val duration = durationMs.coerceAtLeast(MINUTE_MS)
    var candidate = roundUpToQuarter(afterStart)
    val limit = afterStart + searchDays * DAY_MS
    while (candidate + duration <= limit) {
        if (findPlanConflicts(slots, candidate, candidate + duration, excludeId).isEmpty()) {
            return candidate
        }
        candidate += 15 * MINUTE_MS
    }
    return candidate
}

data class SlotLayout(val column: Int, val columnCount: Int)

/** 为重叠卡片计算并排布局：同一连通重叠簇内贪心分列，共享总列数。 */
fun layoutOverlappingSlots(slots: List<PlanSlot>): Map<String, SlotLayout> {
    val active = slots.filter { it.status != BlockStatus.SKIPPED && it.endAt > it.startAt }
        .sortedWith(compareBy<PlanSlot> { it.startAt }.thenBy { it.endAt })
    if (active.isEmpty()) return emptyMap()
    val result = mutableMapOf<String, SlotLayout>()
    var index = 0
    while (index < active.size) {
        val cluster = mutableListOf<PlanSlot>()
        var clusterEnd = active[index].endAt
        cluster.add(active[index])
        var j = index + 1
        while (j < active.size && active[j].startAt < clusterEnd) {
            cluster.add(active[j])
            clusterEnd = max(clusterEnd, active[j].endAt)
            j++
        }
        val columnEnds = mutableListOf<Long>()
        val assignment = mutableListOf<Triple<String, Int, Long>>()
        for (slot in cluster) {
            var column = columnEnds.indexOfFirst { it <= slot.startAt }
            if (column == -1) {
                columnEnds.add(slot.endAt)
                column = columnEnds.lastIndex
            } else {
                columnEnds[column] = slot.endAt
            }
            assignment.add(Triple(slot.id, column, slot.endAt))
        }
        val total = max(1, columnEnds.size)
        assignment.forEach { result[it.first] = SlotLayout(it.second, total) }
        index = j
    }
    return result
}

/** 规划在某个日期区间内被裁剪后的显示片段（跨午夜天然拆成两段）。 */
fun clipSlotToDay(slot: PlanSlot, epochDay: Long): Pair<Long, Long>? {
    val dayStart = dayStartMillis(epochDay)
    val dayEnd = nextDayStartMillis(epochDay)
    val start = max(slot.startAt, dayStart)
    val end = min(slot.endAt, dayEnd)
    return if (end > start) start to end else null
}
