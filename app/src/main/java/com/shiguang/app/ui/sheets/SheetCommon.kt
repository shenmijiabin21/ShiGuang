package com.shiguang.app.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.shiguang.app.ui.components.ConfirmDialog
import com.shiguang.app.ui.theme.SG
import kotlinx.coroutines.launch

/**
 * 统一底部面板：下滑或点遮罩时，如内容已修改先确认是否放弃。
 * 保存成功后由调用方直接移除面板。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscardableSheet(
    onClose: () -> Unit,
    dirty: Boolean,
    content: @Composable () -> Unit
) {
    var showDiscard by remember { mutableStateOf(false) }
    var allowDismiss by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            if (target == androidx.compose.material3.SheetValue.Hidden && dirty && !allowDismiss) {
                showDiscard = true
                false
            } else true
        }
    )
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = {
            if (dirty && !allowDismiss) showDiscard = true else onClose()
        },
        sheetState = sheetState,
        containerColor = SG.Sheet,
        contentColor = SG.TextPrimary,
        scrimColor = Color(0xFF17355F).copy(alpha = 0.34f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(SG.TextTertiary.copy(alpha = 0.36f))
            )
        }
    ) {
        content()
    }
    if (showDiscard) {
        ConfirmDialog(
            title = "放弃未保存的修改？",
            message = "当前面板里有尚未保存的内容，关闭后本次修改将丢失。",
            confirmLabel = "放弃修改",
            dismissLabel = "继续编辑",
            danger = true,
            onConfirm = {
                showDiscard = false
                allowDismiss = true
                scope.launch {
                    runCatching { sheetState.hide() }
                    onClose()
                }
            },
            onDismiss = { showDiscard = false }
        )
    }
}
