package com.hero.ledger

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupReminderTest {

    private val day = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L

    @Test
    fun `never backed up with entries shows reminder`() {
        assertTrue(BackupReminder.shouldShow(now, 0L, 0L, hasEntries = true))
    }

    @Test
    fun `no entries never shows reminder`() {
        assertFalse(BackupReminder.shouldShow(now, 0L, 0L, hasEntries = false))
    }

    @Test
    fun `recent backup hides reminder until 30 days`() {
        assertFalse(BackupReminder.shouldShow(now, now - 29 * day, 0L, true))
        assertTrue(BackupReminder.shouldShow(now, now - 30 * day, 0L, true))
        assertTrue(BackupReminder.shouldShow(now, now - 90 * day, 0L, true))
    }

    @Test
    fun `snooze hides reminder for 7 days`() {
        val snoozeUntil = now + BackupReminder.SNOOZE_MS
        assertFalse(BackupReminder.shouldShow(now + 6 * day, 0L, snoozeUntil, true))
        assertTrue(BackupReminder.shouldShow(now + 7 * day, 0L, snoozeUntil, true))
    }
}
