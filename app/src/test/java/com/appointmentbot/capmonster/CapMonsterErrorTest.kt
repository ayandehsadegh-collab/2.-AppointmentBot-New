package com.appointmentbot.capmonster

import com.appointmentbot.capmonster.model.CapMonsterError
import org.junit.Assert.assertEquals
import org.junit.Test

class CapMonsterErrorTest {
    @Test fun mapsDocumentedCodes() {
        assertEquals(CapMonsterError.ZERO_BALANCE, CapMonsterError.fromApiCode("ERROR_ZERO_BALANCE"))
        assertEquals(CapMonsterError.NO_SUCH_CAPTCHA_ID, CapMonsterError.fromApiCode("ERROR_NO_SUCH_CAPCHA_ID"))
        assertEquals(CapMonsterError.NO_SUCH_CAPTCHA_ID, CapMonsterError.fromApiCode("WRONG_CAPTCHA_ID"))
        assertEquals(CapMonsterError.TOO_MUCH_REQUESTS, CapMonsterError.fromApiCode("ERROR_TOO_MUCH_REQUESTS"))
        assertEquals(CapMonsterError.INVALID_TASK, CapMonsterError.fromApiCode("ERROR_INVALID_TASK"))
    }

    @Test fun unknownOrMissingCodeIsUnknown() {
        assertEquals(CapMonsterError.UNKNOWN_API_ERROR, CapMonsterError.fromApiCode("SOMETHING_NEW"))
        assertEquals(CapMonsterError.UNKNOWN_API_ERROR, CapMonsterError.fromApiCode(null))
    }
}
