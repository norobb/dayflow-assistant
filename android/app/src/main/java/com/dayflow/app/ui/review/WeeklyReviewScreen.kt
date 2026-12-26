package com.dayflow.app.ui.review

import com.dayflow.app.core.util.DateResolver
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dayflow.app.R
import com.dayflow.app.core.util.ReviewHint
import com.dayflow.app.core.util.WeeklyReview
import com.dayflow.app.domain.model.DayflowTask
import com.dayflow.app.ui.components.DayflowCard
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun WeeklyReviewScreen(viewModel: WeeklyReviewViewModel, onBack: () -> Unit) {
    val state by viewModel.review.collectAsState()
    val locale = LocalConfiguration.current.locales[0]
    val dayFormat = DateTimeFormatter.ofPattern("EEE dd.MM.", locale)
    fun day(date: LocalDate) = dayFormat.format(date)
    fun day(millis: Long) = day(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate())

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_back))
            }
            Text(stringResource(R.string.review_title), style = MaterialTheme.typography.headlineMedium)
        }
        val review = state ?: return@Column
        Text(
            "${day(review.weekStart)} – ${day(review.weekEnd)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            stringResource(R.string.review_counts, review.doneCount, review.postponed.size, review.openCount),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(vertical = 12.dp)
        )
        if (review.isEmpty) {
            Text(stringResource(R.string.review_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
            if (review.doneCount > 0 || review.pastEvents > 0) {
                item { Header(stringResource(R.string.review_done)) }
                items(review.doneTasks) { Line(it.title, day(it.completedAt!!)) }
                items(review.doneReminders) { Line(it.title, day(it.completedAt!!)) }
                if (review.pastEvents > 0) {
                    item { Note(stringResource(R.string.review_past_events, review.pastEvents)) }
                }
            }
            if (review.postponed.isNotEmpty()) {
                item { Header(stringResource(R.string.review_postponed)) }
                items(review.postponed, key = { "p-" + it.id }) { task ->
                    TaskLine(task, detail = DateResolver.currentLabel(task.dueMillis, task.dueDate, LocalConfiguration.current.locales[0].language), onToggle = { viewModel.toggleTask(task.id) })
                }
            }
            if (review.openCount > 0) {
                item { Header(stringResource(R.string.review_open)) }
                items(review.open, key = { "o-" + it.id }) { task ->
                    val target = review.targets.getValue(task.id)
                    TaskLine(task, detail = DateResolver.currentLabel(task.dueMillis, task.dueDate, LocalConfiguration.current.locales[0].language), onToggle = { viewModel.toggleTask(task.id) }) {
                        TextButton(onClick = { viewModel.postpone(task.id, target, day(target)) }) {
                            Text(stringResource(R.string.review_move_to, day(target)))
                        }
                    }
                }
                items(review.overdueReminders) { Line(it.title, day(it.scheduledTimeMillis)) }
            }
            nextWeek(review, ::day, ::day)
            item { Spacer(Modifier.height(32.dp)) }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.nextWeek(
    review: WeeklyReview,
    day: (LocalDate) -> String,
    dayOf: (Long) -> String
) {
    if (review.hints.isEmpty() && review.nextEvents.isEmpty() && review.nextTasks.isEmpty() && review.nextReminders.isEmpty()) return
    item { Header(stringResource(R.string.review_next_week)) }
    items(review.hints) { hint ->
        DayflowCard(Modifier.fillMaxWidth(), containerColor = MaterialTheme.colorScheme.primaryContainer) {
            Text(
                when (hint) {
                    is ReviewHint.SplitTask -> stringResource(R.string.review_hint_split, hint.title, hint.times)
                    is ReviewHint.BusyDay -> stringResource(R.string.review_hint_busy, day(hint.date), hint.entries)
                },
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
    items(review.nextEvents) { Line(it.title, dayOf(it.startMillis!!)) }
    items(review.nextTasks) { Line(it.title, dayOf(it.dueMillis!!)) }
    items(review.nextReminders) { Line(it.title, dayOf(it.scheduledTimeMillis)) }
}

@Composable
private fun Header(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp))
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Line(title: String, detail: String) {
    DayflowCard(Modifier.fillMaxWidth()) {
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Note(detail)
        }
    }
}

@Composable
private fun TaskLine(task: DayflowTask, detail: String?, onToggle: () -> Unit, action: @Composable () -> Unit = {}) {
    DayflowCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = task.completed, onCheckedChange = { onToggle() })
            Column(Modifier.weight(1f)) {
                Text(task.title, style = MaterialTheme.typography.bodyLarge)
                detail?.let { Note(it) }
                action()
            }
        }
    }
}
