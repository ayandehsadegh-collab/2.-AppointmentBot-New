package com.appointmentbot.schedule

import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ScheduleConfigTest {
    @Test fun targetIsInFuture() {
        val now = System.currentTimeMillis()
        val cfg = ScheduleConfig(hour = 0, minute = 0, second = 1)
        val target = cfg.targetEpochMs(now)
        assertTrue(target > now)
    }

    @Test fun labelFormat() {
        assertTrue(ScheduleConfig(9, 5, 7).label() == "09:05:07")
    }

    @Test fun sameSecondNextDayWhenPast() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 10)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val noon = cal.timeInMillis
        val cfg = ScheduleConfig(9, 0, 0)
        val target = cfg.targetEpochMs(noon)
        assertTrue(target > noon)
    }
}
