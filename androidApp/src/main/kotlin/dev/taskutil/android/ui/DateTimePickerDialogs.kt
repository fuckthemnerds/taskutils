package dev.taskutil.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskDatePickerDialog(
    initialDate: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    onClear: (() -> Unit)? = null
) {
    val parsedInitial = initialDate?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val initialMillis = parsedInitial?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        colors = DatePickerDefaults.colors(containerColor = UiTokens.Layer01),
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = datePickerState.selectedDateMillis
                    if (millis != null) {
                        val dateStr = Instant.ofEpochMilli(millis)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate()
                            .toString()
                        onConfirm(dateStr)
                    } else {
                        onDismiss()
                    }
                }
            ) {
                Text("OK", color = UiTokens.InteractiveOnDark)
            }
        },
        dismissButton = {
            Row {
                if (onClear != null) {
                    TextButton(onClick = onClear) {
                        Text("Clear", color = UiTokens.ErrorText)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = UiTokens.TextSecondary)
                }
            }
        }
    ) {
        DatePicker(
            state = datePickerState,
            colors = DatePickerDefaults.colors(
                containerColor = UiTokens.Layer01,
                titleContentColor = UiTokens.TextSecondary,
                headlineContentColor = UiTokens.TextPrimary,
                weekdayContentColor = UiTokens.TextSecondary,
                subheadContentColor = UiTokens.TextSecondary,
                dayContentColor = UiTokens.TextPrimary,
                selectedDayContainerColor = UiTokens.Interactive,
                selectedDayContentColor = UiTokens.TextOnColor,
                todayContentColor = UiTokens.InteractiveOnDark,
                todayDateBorderColor = UiTokens.Interactive
            )
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskTimePickerDialog(
    initialTime: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    onClear: (() -> Unit)? = null
) {
    val parsed = initialTime?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
    val defaultTime = if (parsed == null) {
        val plus15 = LocalTime.now().plusMinutes(15)
        val roundedMin = ((plus15.minute + 4) / 5) * 5
        if (roundedMin >= 60) {
            plus15.plusHours(1).withMinute(0)
        } else {
            plus15.withMinute(roundedMin)
        }
    } else {
        parsed
    }
    val timePickerState = rememberTimePickerState(
        initialHour = defaultTime.hour,
        initialMinute = defaultTime.minute,
        is24Hour = true
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        containerColor = UiTokens.Layer01,
        titleContentColor = UiTokens.TextPrimary,
        textContentColor = UiTokens.TextPrimary,
        title = { Text("Select Time") },
        text = {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                TimePicker(
                    state = timePickerState,
                    colors = TimePickerDefaults.colors(
                        clockDialColor = UiTokens.Layer02,
                        clockDialSelectedContentColor = UiTokens.TextOnColor,
                        clockDialUnselectedContentColor = UiTokens.TextPrimary,
                        selectorColor = UiTokens.Interactive,
                        containerColor = UiTokens.Layer01,
                        timeSelectorSelectedContainerColor = UiTokens.InfoSurface,
                        timeSelectorUnselectedContainerColor = UiTokens.Layer02,
                        timeSelectorSelectedContentColor = UiTokens.TextPrimary,
                        timeSelectorUnselectedContentColor = UiTokens.TextSecondary
                    )
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm("%02d:%02d".format(timePickerState.hour, timePickerState.minute))
                }
            ) {
                Text("OK", color = UiTokens.InteractiveOnDark)
            }
        },
        dismissButton = {
            Row {
                if (onClear != null) {
                    TextButton(onClick = onClear) {
                        Text("Clear", color = UiTokens.ErrorText)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = UiTokens.TextSecondary)
                }
            }
        }
    )
}
