package com.habitztrackz.app.core.apps

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * The bar at the top of each app's main tabs: shows which app is open; tap it to switch to another of the three.
 */
@Composable
fun AppSwitcherBar(current: AppSpace, onSwitch: (AppSpace) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.surface, modifier = modifier.fillMaxWidth()) {
        Box(Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { open = true }
                    .semantics {
                        role = Role.Button
                        contentDescription = "Switch app. Current app: ${current.title}"
                    }
                    .padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 6.dp)
            ) {
                AppBadge(current, size = 28)
                Spacer(Modifier.width(8.dp))
                Text(current.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                AppSpace.entries.forEach { app ->
                    DropdownMenuItem(
                        leadingIcon = { AppBadge(app, size = 32) },
                        text = {
                            Column(Modifier.padding(vertical = 4.dp)) {
                                Text(app.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    app.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        trailingIcon = { if (app == current) Icon(Icons.Rounded.Check, contentDescription = "Open now") },
                        onClick = {
                            open = false
                            if (app != current) onSwitch(app)
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun AppBadge(app: AppSpace, size: Int) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(app.accent.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(app.icon, contentDescription = null, tint = app.accent, modifier = Modifier.size((size * 0.6f).dp))
    }
}

/** A text field for numbers that keeps what the user typed while it is not a valid number yet. */
@Composable
fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    decimal: Boolean = true,
    suffix: String? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            val cleaned = raw.replace(',', '.').filter { it.isDigit() || (decimal && it == '.') }
            if (cleaned.count { it == '.' } <= 1 && cleaned.length <= 7) onValueChange(cleaned)
        },
        label = { Text(label) },
        singleLine = true,
        suffix = suffix?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        modifier = modifier
    )
}

fun formatMinutes(minutes: Int, is24Hour: Boolean): String =
    LocalTime.of(minutes / 60, minutes % 60).format(DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a"))

@Composable
fun rememberIs24Hour(): Boolean {
    val context = LocalContext.current
    return remember { DateFormat.is24HourFormat(context) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeOfDayDialog(minutes: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val state = rememberTimePickerState(initialHour = minutes / 60, initialMinute = minutes % 60, is24Hour = rememberIs24Hour())
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = { TimePicker(state = state) }
    )
}

@Composable
fun SmallGap() = Spacer(Modifier.height(8.dp))
