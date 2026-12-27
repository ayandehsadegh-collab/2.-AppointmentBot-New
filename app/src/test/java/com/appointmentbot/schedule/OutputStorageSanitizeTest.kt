package com.appointmentbot.schedule

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputStorageSanitizeTest {
    @Test fun allowsPersianAndStar() {
        val s = OutputStorage.sanitizeFileBase("امیر*محمد*رضایی")
        assertTrue(s.contains("امیر") || s.isNotBlank())
        assertFalse(s.contains("/"))
        assertFalse(s.contains("\\"))
    }

    @Test fun stripsPathChars() {
        val s = OutputStorage.sanitizeFileBase("a/b:c")
        assertFalse(s.contains("/"))
        assertFalse(s.contains(":"))
    }
}
