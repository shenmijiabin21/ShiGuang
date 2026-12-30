package com.shiguang.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Work
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.shiguang.app.data.db.CategoryEntity
import com.shiguang.app.ui.theme.SG

fun colorFromHex(hex: Long): Color = Color(hex.toInt())

fun categoryColor(category: CategoryEntity?): Color =
    category?.let { colorFromHex(it.colorHex) } ?: SG.Inbox

fun categoryIcon(key: String): ImageVector = when (key) {
    "work" -> Icons.Rounded.Work
    "study" -> Icons.Rounded.School
    "life" -> Icons.Rounded.Home
    "meeting" -> Icons.Rounded.Groups
    "favorite" -> Icons.Rounded.Favorite
    "fitness" -> Icons.Rounded.FitnessCenter
    "shopping" -> Icons.Rounded.ShoppingCart
    "reading" -> Icons.Rounded.MenuBook
    "code" -> Icons.Rounded.Code
    "coffee" -> Icons.Rounded.LocalCafe
    "travel" -> Icons.Rounded.FlightTakeoff
    else -> Icons.Rounded.Label
}

val CategoryIconChoices = listOf(
    "label" to "标签", "work" to "工作", "study" to "学习", "life" to "生活",
    "meeting" to "会议", "favorite" to "喜爱", "fitness" to "运动", "shopping" to "购物",
    "reading" to "阅读", "code" to "编程", "coffee" to "咖啡", "travel" to "出行"
)

val CategoryColorChoices = listOf(
    0xFF3478FF, 0xFF1AA875, 0xFFF08B32, 0xFF805AD5,
    0xFFE5484D, 0xFF0EA5C6, 0xFFD6538E, 0xFF7184A2
)
