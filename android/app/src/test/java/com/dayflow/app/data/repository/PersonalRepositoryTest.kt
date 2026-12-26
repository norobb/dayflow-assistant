package com.dayflow.app.data.repository

import com.dayflow.app.data.local.ContextEntryEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalRepositoryTest {
    private val gym = ContextEntryEntity(kind = ContextEntryEntity.KIND_ROUTINE, term = "Gym", weekdays = "2,4", time = "18:00")

    @Test fun routineIsTheSameByTitleDaysAndTime() {
        assertTrue(PersonalRepository.sameRoutine(gym, gym.copy(id = "other", term = "gym", value = "Park")))
        assertFalse(PersonalRepository.sameRoutine(gym, gym.copy(time = "19:00")))
        assertFalse(PersonalRepository.sameRoutine(gym, gym.copy(weekdays = "2")))
    }
}
