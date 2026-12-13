package dev.taskforge.android.ui

import androidx.compose.foundation.layout.Arrangement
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
        colors = DatePickerDefaults.colors(containerColor = CarbonTokens.Layer01),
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
                Text("OK", color = CarbonTokens.InteractiveOnDark)
            }
        },
        dismissButton = {
            Row {
                if (onClear != null) {
                    TextButton(onClick = onClear) {
                        Text("Clear", color = CarbonTokens.ErrorText)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = CarbonTokens.TextSecondary)
                }
            }
        }
    ) {
        DatePicker(
            state = datePickerState,
            colors = DatePickerDefaults.colors(
                containerColor = CarbonTokens.Layer01,
                titleContentColor = CarbonTokens.TextSecondary,
                headlineContentColor = CarbonTokens.TextPrimary,
                weekdayContentColor = CarbonTokens.TextSecondary,
                subheadContentColor = CarbonTokens.TextSecondary,
                dayContentColor = CarbonTokens.TextPrimary,
                selectedDayContainerColor = CarbonTokens.Interactive,
                selectedDayContentColor = CarbonTokens.TextOnColor,
                todayContentColor = CarbonTokens.InteractiveOnDark,
                todayDateBorderColor = CarbonTokens.Interactive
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
        containerColor = CarbonTokens.Layer01,
        titleContentColor = CarbonTokens.TextPrimary,
        textContentColor = CarbonTokens.TextPrimary,
        title = { Text("Select Time") },
        text = {
            TimePicker(
                state = timePickerState,
                colors = TimePickerDefaults.colors(
                    clockDialColor = CarbonTokens.Layer02,
                    clockDialSelectedContentColor = CarbonTokens.TextOnColor,
                    clockDialUnselectedContentColor = CarbonTokens.TextPrimary,
                    selectorColor = CarbonTokens.Interactive,
                    containerColor = CarbonTokens.Layer01,
                    timeSelectorSelectedContainerColor = CarbonTokens.InfoSurface,
                    timeSelectorUnselectedContainerColor = CarbonTokens.Layer02,
                    timeSelectorSelectedContentColor = CarbonTokens.TextPrimary,
                    timeSelectorUnselectedContentColor = CarbonTokens.TextSecondary
                )
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm("%02d:%02d".format(timePickerState.hour, timePickerState.minute))
                }
            ) {
                Text("OK", color = CarbonTokens.InteractiveOnDark)
            }
        },
        dismissButton = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (onClear != null) {
                    TextButton(onClick = onClear) {
                        Text("Clear", color = CarbonTokens.ErrorText)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = CarbonTokens.TextSecondary)
                }
            }
        }
    )
}
