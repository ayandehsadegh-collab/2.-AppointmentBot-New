package com.appointmentbot.browser

import com.appointmentbot.profiles.FieldMapping
import com.appointmentbot.profiles.Profile
import com.appointmentbot.profiles.defaultIvsfGsiaMappings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormFillPlannerTest {
    private val profile = Profile(
        id = "p1",
        displayName = "Test",
        name = "Ahmad",
        surname = "Karimi",
        dateOfBirth = "90/01/01",
        gender = "Male",
        phoneNumber = "+989121234567",
        emailAddress = "a@k.com",
        team = "team3",
    )

    @Test fun planMasksSensitiveAndMarksOk() {
        val values = mapOf(
            "name" to "Ahmad",
            "surname" to "Karimi",
            "dateOfBirth" to "90/01/01",
            "gender" to "Male",
            "phoneNumber" to "+989121234567",
            "emailAddress" to "a@k.com",
            "team" to "team3",
        )
        val plan = FormFillPlanner.plan(
            profile = profile,
            mappings = defaultIvsfGsiaMappings(),
            fieldValues = values,
            hasTazkiraDocument = true,
        )
        assertTrue(plan.okCount > 0)
        val phone = plan.rows.first { it.profileField == "phoneNumber" }
        assertTrue(phone.displayValue.contains("****"))
        assertEquals(FillStatus.OK, phone.status)
        val file = plan.rows.first { it.profileField == "document_tazkira" }
        assertEquals(FillStatus.FILE, file.status)
        val dob = plan.rows.first { it.profileField == "dateOfBirth" }
        assertEquals("90/01/01", dob.displayValue)
        assertEquals(FillStatus.OK, dob.status)
    }

    @Test fun jsContainsMappedValues() {
        val mappings = listOf(
            FieldMapping(profileField = "name", htmlName = "name", htmlId = "fullName", inputType = "text"),
            FieldMapping(profileField = "team", htmlName = "team", htmlId = "appointmentPlace", inputType = "select"),
        )
        val plan = FormFillPlanner.plan(
            profile, mappings,
            fieldValues = mapOf("name" to "Ahmad", "team" to "team3"),
            hasTazkiraDocument = false,
        )
        val js = FormFillPlanner.buildFillJavaScript(plan)
        assertTrue(js.contains("Ahmad"))
        assertTrue(js.contains("team3"))
        assertTrue(js.contains("getElementById"))
    }
}
