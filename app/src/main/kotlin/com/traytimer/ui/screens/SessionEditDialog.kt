package com.traytimer.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.traytimer.data.db.OutSession
import java.time.Instant
import java.time.ZoneId

/**
 * Edits the out/in times of a trays-out entry. Shared by the Timer tab's edit mode
 * and the calendar day-detail page so prior days can be corrected from either place.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditSessionDialog(
    session: OutSession,
    zone: ZoneId,
    onSave: (OutSession) -> Unit,
    onCancel: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val now = System.currentTimeMillis()
    val startDate = Instant.ofEpochMilli(session.startEpoch).atZone(zone).toLocalDate()
    val endDate = Instant.ofEpochMilli(session.endEpoch ?: now).atZone(zone).toLocalDate()
    val startTime = Instant.ofEpochMilli(session.startEpoch).atZone(zone).toLocalTime()
    val endTime = Instant.ofEpochMilli(session.endEpoch ?: now).atZone(zone).toLocalTime()

    val startState = rememberTimePickerState(startTime.hour, startTime.minute, is24Hour = true)
    val endState = rememberTimePickerState(endTime.hour, endTime.minute, is24Hour = true)

    var editStart by remember { mutableStateOf(false) }
    var editEnd by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Adjust time entry") },
        text = {
            Column {
                Text(
                    "Adjust the out and in times for this entry.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { editStart = true; editEnd = false }) {
                    Text("Out time: %02d:%02d".format(startState.hour, startState.minute))
                }
                if (editStart) TimePicker(state = startState)
                TextButton(onClick = { editEnd = true; editStart = false }) {
                    Text("In time: %02d:%02d".format(endState.hour, endState.minute))
                }
                if (editEnd) TimePicker(state = endState)
                error?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val newStart = startDate.atTime(startState.hour, startState.minute)
                    .atZone(zone).toInstant().toEpochMilli()
                val newEnd = endDate.atTime(endState.hour, endState.minute)
                    .atZone(zone).toInstant().toEpochMilli()
                when {
                    newEnd <= newStart -> error = "In time must be after out time"
                    newEnd > now -> error = "In time can't be in the future"
                    else -> onSave(session.copy(startEpoch = newStart, endEpoch = newEnd))
                }
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onCancel) { Text("Cancel") }
            }
        }
    )
}
