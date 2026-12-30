package com.example.smsbe.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class RoleNameTest {
    @Test
    void composedAndDecomposedVietnameseNamesMatchWithExtraWhitespace() {
        String expected=AccountsController.normalizeRoleName("Giáo vụ");
        String entered=AccountsController.normalizeRoleName("  GIA\u0301O\u00a0 \tVU\u0323 ");
        assertEquals("Giáo vụ", expected);
        assertEquals(expected.toLowerCase(java.util.Locale.ROOT),entered.toLowerCase(java.util.Locale.ROOT));
    }
}
