package com.dayflow.app

import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickAddTest {
    @Test
    fun onlyAFreshQuickAddCounts() {
        assertTrue(MainActivity.isQuickAdd(MainActivity.ACTION_QUICK_ADD, Intent.FLAG_ACTIVITY_NEW_TASK))
        assertFalse(MainActivity.isQuickAdd(MainActivity.ACTION_QUICK_ADD, Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
        assertFalse(MainActivity.isQuickAdd(Intent.ACTION_MAIN, 0))
        assertFalse(MainActivity.isQuickAdd(null, 0))
    }
}
