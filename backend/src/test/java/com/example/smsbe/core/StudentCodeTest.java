package com.example.smsbe.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class StudentCodeTest {
    @Test
    void formatsOfficialCodesAndReadsOldDashedCodesWithoutTruncatingIds() {
        assertEquals("HS000001", StudentCode.display(1));
        assertEquals("HS1234567", StudentCode.display(1234567));
        assertEquals(1, StudentCode.generatedId("HS000001"));
        assertEquals(1, StudentCode.generatedId("hs-000001"));
        assertEquals(1234567, StudentCode.generatedId("HS-1234567"));
        assertEquals(260001, StudentCode.generatedId("HS260001"));
        assertNull(StudentCode.generatedId("HS000000"));
        assertNull(StudentCode.generatedId("HS-0000001"));
        assertNull(StudentCode.generatedId("HS-2147483648"));
    }
}
