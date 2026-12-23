package com.dayflow.app.ui.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dayflow.app.DayflowApplication
import com.dayflow.app.core.util.DateResolver
import com.dayflow.app.core.util.DayInsights
import com.dayflow.app.core.util.WeeklyReview
import com.dayflow.app.domain.repository.PrefKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class WeeklyReviewViewModel(private val app: DayflowApplication) : ViewModel() {

    private val repository = app.repository

    private fun millis(date: LocalDate) = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Device-calendar events of the plan week, when calendar sync is on. */
    private val calendarEvents = app.preferencesRepository.boolPref(PrefKeys.CALENDAR_SYNC, true).flatMapLatest { on ->
        if (!on) flowOf(emptyList())
        else combine(app.calendarService.changes(), repository.observeEvents()) { _, stored ->
            val start = WeeklyReview.planStart(LocalDate.now())
            app.calendarService.readEvents(millis(start), millis(start.plusDays(7)), stored.mapNotNull { it.calendarEventId }.toSet())
        }.flowOn(Dispatchers.IO)
    }

    /** Null while loading. */
    val review: StateFlow<WeeklyReview?> = combine(
        repository.observeTaskHistory(),
        repository.observeReminderHistory(),
        repository.observeEvents(),
        calendarEvents,
        app.personalRepository.observeContext()
    ) { tasks, reminders, stored, calendar, context ->
        val start = WeeklyReview.planStart(LocalDate.now())
        // Noon, so a DST change never shifts the routine onto the neighbouring day.
        val routines = (0L..6L).flatMap { DayInsights.routinesToday(context, millis(start.plusDays(it)) + 12 * 3_600_000L) }
        WeeklyReview.build(tasks, reminders, stored + calendar + routines, System.currentTimeMillis())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun toggleTask(taskId: String) {
        viewModelScope.launch {
            app.soundAndHaptics.playToggle()
            repository.toggleTask(taskId)
        }
    }

    fun postpone(taskId: String, date: LocalDate, label: String) {
        viewModelScope.launch {
            app.soundAndHaptics.playClick()
            repository.postponeTask(taskId, DateResolver.toMillis(date, null), label)
        }
    }

    class Factory(private val app: DayflowApplication) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = WeeklyReviewViewModel(app) as T
    }
}
