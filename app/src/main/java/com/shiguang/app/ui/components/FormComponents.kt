package com.shiguang.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiguang.app.ui.theme.SG

@Composable
fun shFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color.White.copy(alpha = 0.64f),
    unfocusedContainerColor = Color.White.copy(alpha = 0.46f),
    disabledContainerColor = Color.White.copy(alpha = 0.28f),
    focusedBorderColor = SG.Primary.copy(alpha = 0.70f),
    unfocusedBorderColor = Color.White.copy(alpha = 0.82f),
    disabledBorderColor = Color.White.copy(alpha = 0.42f),
    focusedTextColor = SG.TextPrimary,
    unfocusedTextColor = SG.TextPrimary,
    disabledTextColor = SG.TextSecondary,
    cursorColor = SG.Primary,
    focusedPlaceholderColor = SG.TextTertiary,
    unfocusedPlaceholderColor = SG.TextTertiary,
    focusedLabelColor = SG.Primary,
    unfocusedLabelColor = SG.TextSecondary
)

@Composable
fun SelectChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    dotColor: Color? = null,
    selectedColor: Color = SG.Primary
) {
    val shape = RoundedCornerShape(14.dp)
    val background = when {
        selected -> selectedColor.copy(alpha = 0.16f)
        else -> Color.White.copy(alpha = 0.40f)
    }
    val border = when {
        selected -> selectedColor.copy(alpha = 0.72f)
        else -> Color.White.copy(alpha = 0.68f)
    }
    val content = when {
        !enabled -> SG.TextTertiary.copy(alpha = 0.55f)
        selected -> selectedColor
        else -> SG.TextSecondary
    }
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(shape)
            .background(background)
            .border(if (selected) 1.4.dp else 1.dp, border, shape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interaction,
                indication = ripple(bounded = true, color = selectedColor)
            ) { onClick() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (dotColor != null) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(dotColor))
            Spacer(Modifier.width(6.dp))
        }
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = content,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun FormSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    hint: String? = null
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = SG.TextPrimary, fontWeight = FontWeight.SemiBold)
        if (hint != null) {
            Spacer(Modifier.width(8.dp))
            Text(hint, style = MaterialTheme.typography.bodySmall, color = SG.TextTertiary, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun FormDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(SG.TextPrimary.copy(alpha = 0.07f))
    )
}

@Composable
fun NumberStepper(
    value: Int,
    onChange: (Int) -> Unit,
    range: IntRange,
    step: Int = 1,
    label: (Int) -> String,
    modifier: Modifier = Modifier,
    valueDescription: String = "数值"
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.34f))
            .border(1.dp, Color.White.copy(alpha = 0.68f), RoundedCornerShape(16.dp))
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = { onChange((value - step).coerceIn(range.first, range.last)) },
            enabled = value > range.first,
            modifier = Modifier.size(40.dp).semantics { contentDescription = "减少$valueDescription" }
        ) { Icon(Icons.Rounded.Remove, contentDescription = null, tint = if (value > range.first) SG.Primary else SG.TextTertiary) }
        Text(
            label(value),
            style = MaterialTheme.typography.labelMedium,
            color = SG.TextPrimary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        IconButton(
            onClick = { onChange((value + step).coerceIn(range.first, range.last)) },
            enabled = value < range.last,
            modifier = Modifier.size(40.dp).semantics { contentDescription = "增加$valueDescription" }
        ) { Icon(Icons.Rounded.Add, contentDescription = null, tint = if (value < range.last) SG.Primary else SG.TextTertiary) }
    }
}
