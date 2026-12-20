package com.appointmentbot.profiles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExcelCsvSupportTest {
    @Test fun roundTrip() {
        val p = Profile(
            id = "id1",
            displayName = "علی",
            name = "Ali",
            surname = "Reza",
            dateOfBirth = "1995-05-20",
            gender = "Male",
            team = "team2",
            phoneNumber = "+98912",
        )
        val csv = ExcelCsvSupport.exportCsv(listOf(p))
        assertTrue(csv.startsWith("profile_id,"))
        val drafts = ExcelCsvSupport.parseCsv(csv)
        assertEquals(1, drafts.size)
        assertEquals("Ali", drafts[0].name)
        assertEquals("Reza", drafts[0].surname)
        assertEquals("team2", drafts[0].team)
    }

    @Test fun templateHasHeaders() {
        val t = ExcelCsvSupport.templateCsv()
        assertTrue(t.contains("fathers_name"))
        assertTrue(t.contains("foreign_document_number"))
    }
}
