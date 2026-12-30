package com.shiguang.app.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shiguang.app.ShiGuangApplication
import com.shiguang.app.data.AppSettings
import com.shiguang.app.data.BlockDraft
import com.shiguang.app.data.BlockExtendOutcome
import com.shiguang.app.data.BlockResumeOutcome
import com.shiguang.app.data.BlockSaveOutcome
import com.shiguang.app.data.CompleteOutcome
import com.shiguang.app.data.CountdownDayDraft
import com.shiguang.app.data.SubtaskDraft
import com.shiguang.app.data.TaskDraft
import com.shiguang.app.data.TaskSaveResult
import com.shiguang.app.data.TemplateApplyOutcome
import com.shiguang.app.data.TemplatePreview
import com.shiguang.app.data.TimerStartResult
import com.shiguang.app.domain.BlockStatus
import com.shiguang.app.domain.TaskFilter
import com.shiguang.app.domain.TimerMode
import com.shiguang.app.domain.TimerStatus
import com.shiguang.app.domain.epochDayOf
import com.shiguang.app.domain.formatMonthDay
import com.shiguang.app.domain.todayEpochDay
import com.shiguang.app.reminder.ReminderContract as Contract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ShiGuangApplication
    private val repo = app.container.repository
    private val dao = repo.dao
    private val notifier = app.container.notifier
    private val scheduler = app.container.scheduler

    // ---------------- 本地数据流 ----------------
    val tasks = dao.observeTasks().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val subtasks = dao.observeSubtasks().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val categories = dao.observeCategories().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val reminders = dao.observeReminders().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val blocks = dao.observeBlocks().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val templates = dao.observeTemplates().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val templateItems = dao.observeTemplateItems().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val timerSessions = dao.observeTimerSessions().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val countdownDays = dao.observeCountdownDays().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val reminderLogs = dao.observeReminderLogs().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val executionLogs = dao.observeExecutionLogs().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val settings: StateFlow<AppSettings> = repo.settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val now = MutableStateFlow(System.currentTimeMillis())

    // ---------------- 界面状态 ----------------
    val selectedTab = MutableStateFlow(Contract.TAB_TODAY)
    val selectedPlanDate = MutableStateFlow(todayEpochDay())
    val planJumpToNowSignal = MutableStateFlow(0)
    val todayScrollTopSignal = MutableStateFlow(0)
    val showAllTasks = MutableStateFlow(false)
    val allTasksFilter = MutableStateFlow(TaskFilter.ALL)
    val activeSheet = MutableStateFlow<ActiveSheet?>(null)
    val notice = MutableStateFlow<UiNotice?>(null)
    val systemStatus = MutableStateFlow(SystemStatus())
    val extendPrompt = MutableStateFlow<ExtendPromptState?>(null)
    val resumePrompt = MutableStateFlow<ResumePromptState?>(null)
    val highlightTaskId = MutableStateFlow<String?>(null)
    val highlightBlockId = MutableStateFlow<String?>(null)
    val highlightCountdownId = MutableStateFlow<String?>(null)
    val profileRequestPage = MutableStateFlow<String?>(null)
    private var noticeJob: Job? = null
    private var highlightJob: Job? = null

    init {
        viewModelScope.launch {
            while (isActive) {
                now.value = System.currentTimeMillis()
                delay(500)
            }
        }
        viewModelScope.launch { refreshSystemStatus() }
    }

    // ---------------- 轻提示 ----------------
    fun showNotice(
        message: String,
        actionLabel: String? = null,
        action: NoticeAction? = null,
        durationMs: Long = if (action is NoticeAction.UndoTask) 5200L else 4600L
    ) {
        val item = UiNotice(System.nanoTime(), message, actionLabel, action, durationMs)
        notice.value = item
        noticeJob?.cancel()
        noticeJob = viewModelScope.launch {
            delay(durationMs)
            if (notice.value?.id == item.id) notice.value = null
        }
    }

    fun dismissNotice() {
        noticeJob?.cancel()
        notice.value = null
    }

    fun handleNoticeAction() {
        val n = notice.value ?: return
        dismissNotice()
        when (val action = n.action) {
            is NoticeAction.UndoTask -> undoTask(action.taskId)
            is NoticeAction.OpenPlanDate -> {
                selectedTab.value = Contract.TAB_PLAN
                selectedPlanDate.value = action.epochDay
            }
            NoticeAction.OpenAllTasksInbox -> {
                selectedTab.value = Contract.TAB_TODAY
                showAllTasks.value = true
                allTasksFilter.value = TaskFilter.INBOX
            }
            NoticeAction.OpenNotificationSettings -> openNotificationSettings()
            NoticeAction.OpenExactAlarmSettings -> openExactAlarmSettings()
            null -> Unit
        }
    }

    private fun openSettingsIntent(intent: Intent) {
        runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            getApplication<Application>().startActivity(intent)
        }.onFailure { showNotice("无法打开系统设置，请手动前往系统设置") }
    }

    fun openNotificationSettings() {
        val pkg = getApplication<Application>().packageName
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
        }
        openSettingsIntent(intent)
    }

    fun openChannelSettings(channelId: String) {
        val pkg = getApplication<Application>().packageName
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
                .putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
        }
        openSettingsIntent(intent)
    }

    fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val pkg = getApplication<Application>().packageName
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$pkg"))
            openSettingsIntent(intent)
        }
    }

    fun openAppDetails() {
        val pkg = getApplication<Application>().packageName
        openSettingsIntent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
    }

    fun openBatterySettings() {
        openSettingsIntent(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    fun openMiuiAutoStart() {
        val intent = Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
        runCatching {
            if (intent.resolveActivity(getApplication<Application>().packageManager) != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                getApplication<Application>().startActivity(intent)
            } else openAppDetails()
        }.onFailure { openAppDetails() }
    }

    private fun highlightTask(id: String) {
        highlightTaskId.value = id
        highlightJob?.cancel()
        highlightJob = viewModelScope.launch {
            delay(1600)
            if (highlightTaskId.value == id) highlightTaskId.value = null
        }
    }

    // ---------------- 系统状态与生命周期 ----------------
    suspend fun refreshSystemStatus() {
        systemStatus.value = SystemStatus(
            notificationsEnabled = notifier.notificationsAllowed(),
            exactAlarmAllowed = scheduler.canScheduleExact(),
            channels = notifier.channelStatuses(),
            checked = true
        )
    }

    fun onNotificationPermissionChanged() {
        viewModelScope.launch {
            refreshSystemStatus()
            repo.rebuildAll("PERMISSION_CHANGED")
            refreshSystemStatus()
        }
    }

    fun onAppResumed() {
        viewModelScope.launch {
            runCatching { notifier.cleanupEmptyGroupSummaries() }
            refreshSystemStatus()
            repo.rebuildAll("APP_RESUME")
            refreshSystemStatus()
            val pendingAdjust = repo.settings.flow.first().pendingAdjustBlockId
            if (pendingAdjust != null) handleAdjustBlock(pendingAdjust)
        }
    }

    fun rebuildRemindersManually() {
        viewModelScope.launch {
            val summary = repo.rebuildAll("MANUAL_REBUILD")
            refreshSystemStatus()
            val suffix = if (summary.missed > 0) "，合并补报 ${summary.missed} 项错过提醒" else ""
            val fail = if (summary.failed > 0) "，${summary.failed} 条登记失败将自动重试" else ""
            showNotice("已重建 ${summary.scheduled} 条未来提醒$suffix$fail", durationMs = 5500)
        }
    }

    fun sendImmediateTest() {
        viewModelScope.launch {
            val outcome = repo.sendImmediateTest()
            if (outcome.posted) showNotice("测试通知已发送，请检查通知栏与锁屏")
            else if (outcome.result == "notifications_disabled") showNotice("系统通知未开启，无法发送测试", "去开启", NoticeAction.OpenNotificationSettings, 6000)
            else if (outcome.result == "channel_disabled") showNotice("「重要日程」渠道已关闭，请在通知设置中开启", "去开启", NoticeAction.OpenNotificationSettings, 6000)
            else showNotice("测试通知发送失败：${outcome.result}")
        }
    }

    fun scheduleOneMinuteTest() {
        viewModelScope.launch {
            val ok = repo.scheduleOneMinuteTest()
            if (ok) {
                val exact = scheduler.canScheduleExact()
                showNotice(if (exact) "已安排 1 分钟后的锁屏测试，请返回桌面并锁屏" else "已安排 1 分钟后的测试；未授权精确闹钟，可能稍有延迟", durationMs = 5500)
                refreshSystemStatus()
            } else showNotice("测试提醒登记失败，请稍后重试")
        }
    }

    // ---------------- 通知页面跳转 ----------------
    fun handleIntent(intent: Intent?) {
        if (intent == null) return
        runCatching { notifier.cleanupEmptyGroupSummaries() }
        val tabExtra = intent.getIntExtra(Contract.EXTRA_OPEN_TAB, -1)
        if (tabExtra != -1) selectedTab.value = tabExtra
        if (intent.hasExtra(Contract.EXTRA_OPEN_DATE)) {
            selectedPlanDate.value = intent.getLongExtra(Contract.EXTRA_OPEN_DATE, todayEpochDay())
        }
        val adjust = intent.getStringExtra(Contract.EXTRA_ADJUST_BLOCK_ID)
        if (adjust != null) {
            handleAdjustBlock(adjust)
            return
        }
        val blockId = intent.getStringExtra(Contract.EXTRA_OPEN_BLOCK_ID)
        if (blockId != null) {
            val block = blocks.value.firstOrNull { it.id == blockId }
            if (block != null) selectedPlanDate.value = epochDayOf(block.startAt)
            activeSheet.value = ActiveSheet.BlockDetail(blockId)
            return
        }
        val taskId = intent.getStringExtra(Contract.EXTRA_OPEN_TASK_ID)
        if (taskId != null) {
            selectedTab.value = Contract.TAB_TODAY
            activeSheet.value = ActiveSheet.TaskDetail(taskId)
        }
    }

    private fun handleAdjustBlock(blockId: String) {
        if (extendPrompt.value?.blockId == blockId) return
        viewModelScope.launch {
            repo.settings.setPendingAdjustBlock(null)
            val block = repo.dao.getBlock(blockId)
            if (block == null || block.status == BlockStatus.FINISHED || block.status == BlockStatus.SKIPPED) {
                showNotice("这项规划已结束，无需调整")
                return@launch
            }
            selectedTab.value = Contract.TAB_PLAN
            selectedPlanDate.value = epochDayOf(block.startAt)
            activeSheet.value = ActiveSheet.BlockDetail(blockId)
            val outcome = repo.blocks.extendBlock(blockId, 5, allowShift = false, fromNow = true)
            when (outcome.status) {
                "APPLIED" -> {
                    activeSheet.value = null
                    showNotice("已延长 5 分钟，结束时间变为 ${com.shiguang.app.domain.formatHm(block.endAt + 5 * 60_000L)}")
                }
                "NEED_CONFIRM", "BLOCKED" -> extendPrompt.value = ExtendPromptState(blockId, true, outcome)
                else -> showNotice(outcome.error ?: "无法延长这项规划")
            }
        }
    }

    // ---------------- 导航与面板 ----------------
    fun onTabSelected(tab: Int) {
        if (tab == Contract.TAB_TODAY) {
            if (selectedTab.value == Contract.TAB_TODAY) {
                if (showAllTasks.value) showAllTasks.value = false else todayScrollTopSignal.value++
            } else {
                selectedTab.value = Contract.TAB_TODAY
            }
        } else if (tab == Contract.TAB_PLAN) {
            if (selectedTab.value == Contract.TAB_PLAN) {
                selectedPlanDate.value = todayEpochDay(now.value)
                planJumpToNowSignal.value++
            } else {
                selectedTab.value = Contract.TAB_PLAN
            }
        } else {
            selectedTab.value = tab
        }
    }

    fun openAllTasks(filter: String = TaskFilter.ALL) {
        allTasksFilter.value = filter
        showAllTasks.value = true
    }

    fun closeAllTasks() {
        showAllTasks.value = false
    }

    fun openProfileSelfCheck() {
        profileRequestPage.value = "SELF_CHECK"
        selectedTab.value = Contract.TAB_PROFILE
    }

    fun openQuickAdd(mode: AddMode, date: Long? = null, startAt: Long? = null, endAt: Long? = null, initialTitle: String? = null, linkedTaskId: String? = null) {
        activeSheet.value = ActiveSheet.QuickAdd(
            initialMode = mode,
            initialDate = date,
            initialStartAt = startAt,
            initialEndAt = endAt,
            initialTimerTitle = initialTitle,
            linkedTaskId = linkedTaskId
        )
    }

    fun openCentralAdd() {
        val mode = if (selectedTab.value == Contract.TAB_TIMER) AddMode.TIMER else AddMode.TODO
        openQuickAdd(mode, todayEpochDay(now.value))
    }

    fun openTaskEditor(taskId: String?, focusReminder: Boolean = false) {
        activeSheet.value = ActiveSheet.TaskEditor(taskId, focusReminder)
    }

    fun openPlanEditor(blockId: String? = null, startAt: Long? = null, endAt: Long? = null, focusReminders: Boolean = false) {
        activeSheet.value = ActiveSheet.PlanEditor(blockId, startAt, endAt, focusReminders)
    }

    fun openBlockDetail(blockId: String) {
        activeSheet.value = ActiveSheet.BlockDetail(blockId)
    }

    fun openTaskDetail(taskId: String) {
        activeSheet.value = ActiveSheet.TaskDetail(taskId)
    }

    fun dismissSheet() {
        activeSheet.value = null
    }

    fun selectPlanDate(day: Long) {
        selectedPlanDate.value = day
    }

    // ---------------- 待办 ----------------
    fun saveTask(draft: TaskDraft, onResult: (TaskSaveResult) -> Unit) {
        viewModelScope.launch {
            val result = repo.tasks.saveTask(draft)
            onResult(result)
            if (result.saved) {
                handleTaskSaved(result)
            }
        }
    }

    private fun handleTaskSaved(result: TaskSaveResult) {
        val today = todayEpochDay(now.value)
        val movedDay = result.movedToDate
        val base = when {
            movedDay != null -> {
                val label = when (movedDay) {
                    today + 1 -> "明天"
                    today - 1 -> "昨天"
                    else -> formatMonthDay(movedDay)
                }
                "已移到$label · 查看"
            }
            result.movedToInbox -> "已移入收集箱 · 查看"
            else -> null
        }
        val warn = when {
            result.notificationsDisabled -> "系统通知未开启"
            result.exactUnavailable -> "提醒可能延迟"
            else -> null
        }
        val message = when {
            base != null && warn != null -> "$base（已保存，$warn）"
            base != null -> base
            warn != null -> "已保存，$warn"
            result.scheduledCount > 0 -> "已保存，已安排 ${result.scheduledCount} 条提醒"
            else -> "已保存"
        }
        val actionLabel: String?
        val action: NoticeAction?
        when {
            movedDay != null -> { actionLabel = "查看"; action = NoticeAction.OpenPlanDate(movedDay) }
            result.movedToInbox -> { actionLabel = "查看"; action = NoticeAction.OpenAllTasksInbox }
            result.notificationsDisabled -> { actionLabel = "去开启"; action = NoticeAction.OpenNotificationSettings }
            result.exactUnavailable -> { actionLabel = "去开启"; action = NoticeAction.OpenExactAlarmSettings }
            else -> { actionLabel = null; action = null }
        }
        showNotice(message, actionLabel, action, durationMs = if (warn != null || base != null) 5800 else 3600)
        result.taskId?.let {
            highlightTask(it)
            viewModelScope.launch { refreshSystemStatus() }
        }
    }

    fun toggleSubtask(taskId: String, subtaskId: String, completed: Boolean) {
        viewModelScope.launch { repo.tasks.setSubtaskCompleted(taskId, subtaskId, completed) }
    }

    fun completeTask(taskId: String, completeSubtasks: Boolean, cancelFutureBlocks: Boolean = false) {
        viewModelScope.launch {
            val outcome = repo.tasks.completeTask(taskId, completeSubtasks, cancelFutureBlocks)
            if (outcome != null) {
                showNotice("已完成「${outcome.title}」", "撤销", NoticeAction.UndoTask(taskId))
                refreshSystemStatus()
            }
        }
    }

    fun undoTask(taskId: String) {
        viewModelScope.launch {
            val ok = repo.tasks.undoComplete(taskId)
            showNotice(if (ok) "已撤销完成，恢复为待完成" else "无法撤销，该项可能已被修改")
            refreshSystemStatus()
        }
    }

    fun skipRecurring(taskId: String) {
        viewModelScope.launch {
            val outcome = repo.tasks.skipRecurring(taskId)
            if (outcome != null) {
                val next = outcome.generatedNextDate?.let { " · 下一次 ${formatMonthDay(it)}" } ?: ""
                showNotice("已跳过本次，不计入完成数$next")
            }
            refreshSystemStatus()
        }
    }

    fun cancelTaskSchedule(taskId: String) {
        viewModelScope.launch {
            val ok = repo.tasks.cancelTaskSchedule(taskId)
            if (ok) {
                showNotice("已取消安排并移入收集箱", "查看", NoticeAction.OpenAllTasksInbox)
                refreshSystemStatus()
            }
        }
    }

    fun archiveTask(taskId: String) {
        viewModelScope.launch {
            if (repo.tasks.archiveTask(taskId)) showNotice("已归档，历史记录仍会保留")
            refreshSystemStatus()
        }
    }

    fun restoreArchived(taskId: String) {
        viewModelScope.launch {
            if (repo.tasks.restoreArchived(taskId)) showNotice("已从归档恢复")
        }
    }

    fun restoreCompleted(taskId: String) {
        viewModelScope.launch {
            if (repo.tasks.restoreCompleted(taskId)) {
                showNotice("已恢复为待完成")
                refreshSystemStatus()
            }
        }
    }

    fun deleteTask(taskId: String, futureInstances: Boolean = false) {
        viewModelScope.launch {
            val n = repo.tasks.deleteTask(taskId, futureInstances)
            if (n > 0) {
                showNotice(if (n == 1) "已删除待办" else "已删除 $n 项待办")
            }
            refreshSystemStatus()
        }
    }

    fun snoozeTask(taskId: String) {
        viewModelScope.launch {
            val minutes = settings.value.snoozeMinutes
            if (repo.tasks.snoozeTask(taskId, minutes)) {
                showNotice("已延后 $minutes 分钟，截止时间不变")
                refreshSystemStatus()
            }
        }
    }

    fun moveInboxToToday() {
        viewModelScope.launch {
            val n = repo.tasks.moveInboxToToday()
            if (n > 0) showNotice("已将 $n 项收集箱待办安排到今天")
        }
    }

    fun batchComplete(ids: Set<String>) {
        viewModelScope.launch {
            val n = repo.tasks.batchComplete(ids)
            showNotice("已批量完成 $n 项待办")
            refreshSystemStatus()
        }
    }

    fun batchSetCategory(ids: Set<String>, categoryId: String?, categoryName: String) {
        viewModelScope.launch {
            val n = repo.tasks.batchSetCategory(ids, categoryId)
            showNotice("已将 $n 项移入「$categoryName」")
        }
    }

    fun batchReschedule(ids: Set<String>, date: Long?) {
        viewModelScope.launch {
            val n = repo.tasks.batchReschedule(ids, date)
            val suffix = if (date == null) "移入收集箱" else "改期到 ${formatMonthDay(date)}"
            showNotice("已批量将 $n 项$suffix")
            refreshSystemStatus()
        }
    }

    fun batchDelete(ids: Set<String>) {
        viewModelScope.launch {
            val n = repo.tasks.batchDelete(ids)
            showNotice("已删除 $n 项待办")
            refreshSystemStatus()
        }
    }

    // ---------------- 时间规划 ----------------
    fun saveBlock(
        draft: BlockDraft,
        allowOverlap: Boolean = false,
        moveToNextGap: Boolean = false,
        onResult: (BlockSaveOutcome) -> Unit
    ) {
        viewModelScope.launch {
            val result = repo.blocks.saveBlock(draft, allowOverlap, moveToNextGap)
            onResult(result)
            if (result.status == "SAVED") {
                val skipped = if (result.skippedConflicts > 0) "，跳过 ${result.skippedConflicts} 个冲突的重复日期" else ""
                val warn = when {
                    result.notificationsDisabled -> "（系统通知未开启）"
                    result.exactUnavailable -> "（提醒可能延迟）"
                    else -> ""
                }
                val moved = result.createdCount > 1
                val msg = if (moved) "已保存 ${result.createdCount} 项重复规划$skipped$warn" else if (warn.isNotEmpty()) "已保存${warn.removePrefix("（").removeSuffix("）")}" else "已保存"
                showNotice(msg, durationMs = 4500)
                result.blockId?.let { id ->
                    highlightBlockId.value = id
                    delay(1600)
                    if (highlightBlockId.value == id) highlightBlockId.value = null
                }
                refreshSystemStatus()
            }
        }
    }

    fun startBlock(blockId: String) {
        viewModelScope.launch {
            val ok = repo.blocks.startBlock(blockId)
            if (!ok) showNotice("该规划已结束或暂不可开始")
        }
    }

    fun pausePlan(blockId: String) {
        viewModelScope.launch { repo.blocks.pausePlanTimer(blockId) }
    }

    fun requestResumeBlock(blockId: String) {
        viewModelScope.launch {
            val out = repo.blocks.resumePlanTimer(blockId, allowShift = false)
            when (out.status) {
                "APPLIED" -> showNotice("已继续执行规划计时")
                "NEED_CONFIRM", "BLOCKED" -> resumePrompt.value = ResumePromptState(blockId, out)
                else -> showNotice(out.error ?: "暂时无法恢复计时")
            }
        }
    }

    fun confirmResumeBlock() {
        val cur = resumePrompt.value ?: return
        resumePrompt.value = null
        viewModelScope.launch {
            val out = repo.blocks.resumePlanTimer(cur.blockId, allowShift = true)
            when (out.status) {
                "APPLIED" -> showNotice("已顺延冲突的弹性安排并恢复计时")
                "BLOCKED" -> showNotice("仍与固定安排冲突，未修改任何时间")
                else -> showNotice(out.error ?: "暂时无法恢复计时")
            }
        }
    }

    fun dismissResumePrompt() {
        resumePrompt.value = null
    }

    fun requestExtendBlock(blockId: String, fromNow: Boolean = false) {
        viewModelScope.launch {
            if (extendPrompt.value?.blockId == blockId) return@launch
            val outcome = repo.blocks.extendBlock(blockId, 5, allowShift = false, fromNow = fromNow)
            when (outcome.status) {
                "APPLIED" -> showNotice("已延长 5 分钟，新结束时间 ${outcome.preview?.let { com.shiguang.app.domain.formatHm(it.newEndAt) } ?: ""}")
                "NEED_CONFIRM", "BLOCKED" -> extendPrompt.value = ExtendPromptState(blockId, fromNow, outcome)
                else -> showNotice(outcome.error ?: "无法延长该项规划")
            }
        }
    }

    fun confirmExtendBlock() {
        val cur = extendPrompt.value ?: return
        extendPrompt.value = null
        viewModelScope.launch {
            val outcome = repo.blocks.extendBlock(cur.blockId, 5, allowShift = true, fromNow = cur.fromNow)
            when (outcome.status) {
                "APPLIED" -> {
                    val shifted = outcome.preview?.shifts?.joinToString("、") { "${it.title} 顺延到 ${com.shiguang.app.domain.formatHm(it.newStartAt)}" }
                    showNotice(if (shifted.isNullOrBlank()) "已延长 5 分钟" else "已延长 5 分钟，并顺延：$shifted", durationMs = 5200)
                    refreshSystemStatus()
                }
                "BLOCKED" -> showNotice("存在固定安排无法自动顺延，原计划保持不变", durationMs = 5200)
                else -> showNotice(outcome.error ?: "无法延长该项规划")
            }
        }
    }

    fun dismissExtendPrompt() {
        extendPrompt.value = null
    }

    fun finishBlock(blockId: String) {
        viewModelScope.launch {
            val ok = repo.blocks.finishBlock(blockId)
            if (ok) showNotice("已结束本段规划")
            refreshSystemStatus()
        }
    }

    fun skipBlock(blockId: String) {
        viewModelScope.launch {
            if (repo.blocks.skipBlock(blockId)) showNotice("已跳过本次规划并取消提醒")
            refreshSystemStatus()
        }
    }

    fun deleteBlock(blockId: String, futureInstances: Boolean = false) {
        viewModelScope.launch {
            val n = repo.blocks.deleteBlock(blockId, futureInstances)
            if (n > 0) showNotice(if (n == 1) "已删除规划并撤销提醒" else "已删除 $n 项规划并撤销提醒")
            refreshSystemStatus()
        }
    }

    fun saveDayAsTemplate(day: Long, name: String, kind: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val id = repo.blocks.saveDayAsTemplate(day, name, kind)
            onResult(id != null)
            if (id != null) showNotice("已保存为模板「${name.trim()}」")
        }
    }

    fun copyYesterday(today: Long) {
        viewModelScope.launch {
            val out = repo.blocks.copyYesterday(today)
            val msg = when {
                out.created == 0 && out.skippedDuplicates > 0 -> "昨天的安排已在今天复制过，未重复创建"
                out.created == 0 && out.skippedConflicts > 0 -> "昨天的安排与今天现有安排冲突，未复制"
                out.created == 0 -> "昨天没有可复制的规划"
                else -> "已从昨天复制 ${out.created} 项" + (if (out.skippedConflicts > 0) "，跳过 ${out.skippedConflicts} 项冲突" else "")
            }
            showNotice(msg, durationMs = 4800)
            refreshSystemStatus()
        }
    }

    fun applyTemplate(templateId: String, date: Long, allowConflicts: Boolean) {
        viewModelScope.launch {
            val out = repo.blocks.applyTemplate(templateId, date, allowConflicts)
            val msg = when {
                out.created == 0 && out.skippedDuplicates > 0 -> "模板已应用过，未重复创建副本"
                out.created == 0 && out.skippedConflicts > 0 -> "模板与现有安排冲突，已跳过冲突项"
                else -> "已应用模板：新建 ${out.created} 项" +
                    (if (out.skippedDuplicates > 0) "，跳过重复 ${out.skippedDuplicates} 项" else "") +
                    (if (out.skippedConflicts > 0) "，跳过冲突 ${out.skippedConflicts} 项" else "")
            }
            showNotice(msg, durationMs = 5200)
            activeSheet.value = null
            refreshSystemStatus()
        }
    }

    fun loadTemplatePreview(templateId: String, date: Long, onLoaded: (TemplatePreview?) -> Unit) {
        viewModelScope.launch {
            onLoaded(repo.blocks.previewApplyTemplate(templateId, date))
        }
    }

    fun deleteTemplate(templateId: String) {
        viewModelScope.launch {
            if (repo.blocks.deleteTemplate(templateId)) showNotice("已删除模板，历史规划不受影响")
        }
    }

    // ---------------- 计时与倒数日 ----------------
    fun startCountdown(title: String, durationSeconds: Long, linkedTaskId: String? = null, onResult: (TimerStartResult) -> Unit = {}) {
        viewModelScope.launch {
            val result = if (durationSeconds <= 0) TimerStartResult(false, error = "时长必须大于零")
            else repo.timers.startCountdown(title, durationSeconds * 1000L, linkedTaskId)
            onResult(result)
            if (result.ok) {
                activeSheet.value = null
                selectedTab.value = Contract.TAB_TIMER
                showNotice("已开始倒计时")
                refreshSystemStatus()
            } else if (durationSeconds > 0) showNotice(result.error ?: "无法开始倒计时")
        }
    }

    fun toggleTimerPause(sessionId: String) {
        viewModelScope.launch {
            if (!repo.timers.toggleTimerPause(sessionId)) showNotice("当前计时状态不可暂停或继续")
        }
    }

    fun stopTimer(sessionId: String) {
        viewModelScope.launch {
            if (repo.timers.stopTimer(sessionId)) {
                showNotice("已停止计时并取消后续提醒")
                refreshSystemStatus()
            }
        }
    }

    fun resetCountdown(sessionId: String) {
        viewModelScope.launch {
            if (repo.timers.resetCountdown(sessionId)) {
                showNotice("已重置计时")
                refreshSystemStatus()
            }
        }
    }

    fun extendCountdown(sessionId: String, minutes: Int = 5) {
        viewModelScope.launch {
            if (repo.timers.extendCountdown(sessionId, minutes)) {
                showNotice("已延长 $minutes 分钟")
                refreshSystemStatus()
            } else showNotice("当前计时不可延长")
        }
    }

    fun startPomodoro(autoContinue: Boolean) {
        viewModelScope.launch {
            val result = repo.timers.startPomodoro(autoContinue)
            if (result.ok) {
                showNotice(if (autoContinue) "番茄钟已开始，将自动进入下一阶段" else "番茄钟已开始，阶段结束后由你手动继续")
                refreshSystemStatus()
            } else showNotice(result.error ?: "无法开始番茄钟")
        }
    }

    fun setPomodoroAutoContinue(sessionId: String?, enabled: Boolean) {
        viewModelScope.launch { repo.timers.setPomodoroAutoContinue(sessionId, enabled) }
    }

    fun startNextPomodoro(sessionId: String) {
        viewModelScope.launch {
            if (!repo.timers.startNextPomodoroPhase(sessionId, expectedUpdatedAt = null)) {
                showNotice("下一阶段可能已经开始，未重复切换")
            }
            refreshSystemStatus()
        }
    }

    fun updatePomodoroDurations(focus: Int, shortBreak: Int, longBreak: Int) {
        viewModelScope.launch { repo.timers.updatePomodoroDurations(focus, shortBreak, longBreak) }
    }

    fun saveCountdownDay(draft: CountdownDayDraft, onResult: (TimerStartResult) -> Unit) {
        viewModelScope.launch {
            val result = repo.timers.saveCountdownDay(draft)
            onResult(result)
            if (result.ok) {
                activeSheet.value = null
                showNotice("已保存倒数日")
                result.sessionId?.let { highlightCountdownId.value = it; delay(1500); if (highlightCountdownId.value == it) highlightCountdownId.value = null }
                refreshSystemStatus()
            }
        }
    }

    fun archiveCountdownDay(id: String) {
        viewModelScope.launch {
            if (repo.timers.archiveCountdownDay(id)) showNotice("已归档倒数日并取消提醒")
            refreshSystemStatus()
        }
    }

    fun deleteCountdownDay(id: String) {
        viewModelScope.launch {
            if (repo.timers.deleteCountdownDay(id)) showNotice("已删除倒数日")
            refreshSystemStatus()
        }
    }

    fun openCountdownDayEditor(dayId: String? = null) {
        activeSheet.value = ActiveSheet.CountdownDayEditor(dayId)
    }

    fun countdownDayInfo(day: com.shiguang.app.data.db.CountdownDayEntity, today: Long, currentNow: Long) =
        repo.timers.infoFor(day, today, currentNow)

    fun removeTimerSession(sessionId: String) {
        viewModelScope.launch {
            if (repo.timers.removeSession(sessionId)) showNotice("已从计时列表移除")
        }
    }

    // ---------------- 我的 ----------------
    fun updateDefaultReminderMinute(minute: Int) {
        viewModelScope.launch { repo.settings.setDefaultReminderMinute(minute) }
    }

    fun updateSnoozeMinutes(minutes: Int) {
        viewModelScope.launch {
            repo.settings.setSnoozeMinutes(minutes)
            showNotice("稍后时长已设为 $minutes 分钟")
        }
    }

    fun setLockScreenPrivate(private: Boolean) {
        viewModelScope.launch {
            repo.settings.setLockScreenPrivate(private)
            showNotice(if (private) "锁屏将只显示「有一项提醒」" else "锁屏可显示提醒内容，仍受系统锁屏设置控制")
        }
    }

    fun saveCategory(id: String?, name: String, colorHex: Long, iconKey: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = repo.saveCategory(id, name, colorHex, iconKey)
            onResult(ok)
            if (ok) showNotice(if (id == null) "已新增分类「${name.trim()}」" else "已更新分类「${name.trim()}」")
        }
    }

    fun deleteCategory(id: String) {
        viewModelScope.launch {
            val moved = repo.deleteCategory(id)
            showNotice(if (moved > 0) "已删除分类，$moved 项待办移入未分类" else "已删除分类")
        }
    }

    fun resolvePendingPrompt(complete: Boolean) {
        val taskId = settings.value.pendingPromptTaskId ?: return
        viewModelScope.launch {
            repo.settings.setPendingPromptTask(null)
            if (complete) {
                val outcome = repo.tasks.completeTask(taskId, completeSubtasks = true, cancelFutureBlocks = false)
                if (outcome != null) {
                    showNotice("已完成「${outcome.title}」", "撤销", NoticeAction.UndoTask(taskId))
                }
                refreshSystemStatus()
            }
        }
    }

    // ---------------- 数据派生辅助 ----------------
    fun futureLinkedBlocks(taskId: String): List<com.shiguang.app.data.db.TimeBlockEntity> =
        blocks.value.filter {
            it.linkedTaskId == taskId && it.endAt > now.value &&
                it.status != BlockStatus.FINISHED && it.status != BlockStatus.SKIPPED
        }

    fun subtasksFor(taskId: String) = subtasks.value.filter { it.taskId == taskId }
}
