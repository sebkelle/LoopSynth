package com.example.loopsynth.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.loopsynth.ui.theme.Palette

/** Mindestgröße für alles, was man antippt. */
internal val TouchSize = 48.dp

/** Beschreibt ein Element für TalkBack; leere Zustände entfallen. */
internal fun Modifier.describe(description: String, vararg states: String?): Modifier = semantics {
    contentDescription = description
    role = Role.Button
    states.filterNotNull().takeIf { it.isNotEmpty() }?.let { stateDescription = it.joinToString(", ") }
}

/** Antippen mit spürbarer Rückmeldung. */
@Composable
internal fun Modifier.tappable(
    enabled: Boolean = true,
    longClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier {
    val haptic = LocalHapticFeedback.current
    return combinedClickable(
        enabled = enabled,
        onLongClickLabel = longClickLabel,
        onLongClick = onLongClick,
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onClick()
        }
    )
}

/** Fläche mit Rahmen, wie sie alle Knöpfe und Kacheln der App nutzen. */
internal fun Modifier.tile(shape: Shape, fill: Color, border: Color, borderWidth: Dp = 1.5.dp): Modifier =
    clip(shape).background(fill).border(borderWidth, border, shape)

@Composable
internal fun Label(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Palette.Text,
    size: TextUnit = 12.sp,
    weight: FontWeight = FontWeight.Bold
) = Text(
    text = text,
    modifier = modifier,
    color = color,
    fontSize = size,
    lineHeight = size * 1.2f,
    fontWeight = weight,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis
)

/** Quadratischer Knopf mit Symbol in der oberen Leiste. */
@Composable
internal fun IconTile(
    symbol: String,
    description: String,
    modifier: Modifier = Modifier,
    color: Color = Palette.Neutral,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .defaultMinSize(TouchSize, TouchSize)
            .tile(
                RoundedCornerShape(12.dp),
                fill = if (enabled) color.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.05f),
                border = if (enabled) color else Color.White.copy(alpha = 0.15f)
            )
            .tappable(enabled = enabled, onClick = onClick)
            .describe(description)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Label(
            symbol,
            color = if (enabled) color else Color.White.copy(alpha = 0.3f),
            size = if (symbol.length > 3) 11.sp else 16.sp
        )
    }
}

/** Auswahl genau einer von mehreren Möglichkeiten. */
@Composable
internal fun <T> Segments(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    accent: Color = Palette.Accent,
    onSelect: (T) -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Row(modifier.fillMaxWidth().tile(shape, Color.Transparent, accent.copy(alpha = 0.5f))) {
        for (option in options) {
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (isSelected) accent.copy(alpha = 0.35f) else Color.Transparent)
                    .tappable { onSelect(option) }
                    .describe("$title ${label(option)}", if (isSelected) "ausgewählt" else null),
                contentAlignment = Alignment.Center
            ) {
                Label(
                    label(option),
                    color = if (isSelected) Color.White else Color.White.copy(alpha = 0.7f),
                    weight = FontWeight.ExtraBold
                )
            }
        }
    }
}

/** Auswahl aus vielen Möglichkeiten: zeigt die aktuelle und öffnet beim Antippen eine Liste. */
@Composable
internal fun <T> Picker(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    accent: Color = Palette.Accent,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .tile(RoundedCornerShape(12.dp), accent.copy(alpha = 0.2f), accent.copy(alpha = 0.5f))
            .tappable { expanded = true }
            .describe("$title ${label(selected)}, ändern"),
        contentAlignment = Alignment.Center
    ) {
        Label("${label(selected)} ▾", weight = FontWeight.ExtraBold)
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (option in options) {
                DropdownMenuItem(
                    text = {
                        Label(label(option), color = if (option == selected) accent else Color.White, size = 14.sp)
                    },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    }
                )
            }
        }
    }
}

/** Abgedunkelter Hintergrund mit einem Fenster, das alle Dialoge der App teilen. */
@Composable
internal fun Sheet(
    title: String,
    accent: Color,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    BackHandler(onBack = onDismiss)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .pointerInput(onDismiss) { detectTapGestures { onDismiss() } }
            .imePadding()
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 960.dp)
                .heightIn(max = 720.dp)
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { } },
            color = Palette.Sheet,
            shape = RoundedCornerShape(20.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.35f))
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Label(title, Modifier.weight(1f), size = 18.sp)
                    actions()
                    RoundButton("✕", "Schließen", onDismiss)
                }
                content()
            }
        }
    }
}

@Composable
internal fun RoundButton(symbol: String, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(TouchSize)
            .tile(CircleShape, Palette.Raised, Palette.Outline, 1.dp)
            .tappable(onClick = onClick)
            .describe(description),
        contentAlignment = Alignment.Center
    ) { Label(symbol, size = 16.sp) }
}

@Composable
internal fun FilledButton(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Palette.Accent,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = TouchSize),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = Color.Black,
            disabledContainerColor = color.copy(alpha = 0.2f),
            disabledContentColor = Color.White.copy(alpha = 0.4f)
        )
    ) { Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
internal fun NameField(
    value: String,
    placeholder: String,
    description: String,
    modifier: Modifier = Modifier,
    accent: Color = Palette.Accent,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(MAX_NAME_LENGTH)) },
        singleLine = true,
        placeholder = { Label(placeholder, color = Palette.TextMuted) },
        modifier = modifier.semantics { contentDescription = description },
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Palette.Raised,
            unfocusedContainerColor = Palette.Raised,
            focusedBorderColor = accent,
            unfocusedBorderColor = Palette.Outline
        ),
        shape = RoundedCornerShape(10.dp)
    )
}

private const val MAX_NAME_LENGTH = 40
