package com.appointmentbot.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BirthDateFormatTest {
    @Test fun alreadySiteFormat() {
        assertEquals("85/04/12", BirthDateFormat.toSiteFormat("85/04/12"))
    }

    @Test fun fromIso() {
        assertEquals("85/04/12", BirthDateFormat.toSiteFormat("1385-04-12"))
        // gregorian year last two digits
        assertEquals("05/04/12", BirthDateFormat.toSiteFormat("2005-04-12"))
    }

    @Test fun invalid() {
        assertNull(BirthDateFormat.toSiteFormat(""))
        assertNull(BirthDateFormat.toSiteFormat("99/13/40"))
    }
}
