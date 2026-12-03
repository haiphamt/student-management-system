package com.example.smsbe.access;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountUsernameTest {
    @Test
    void allocatesVietnameseNamesAndReservesEachResultWithinTheBatch() {
        var occupied = new HashSet<>(Set.of("haiphamt@qlhs.com"));
        assertEquals("haiphamt2@qlhs.com", AccountUsername.allocate("Phạm Tuấn Hải", 10, occupied));
        assertEquals("haiphamt3@qlhs.com", AccountUsername.allocate("Phạm Tuấn Hải", 11, occupied));
        assertEquals("datdang@qlhs.com", AccountUsername.allocate("Đặng Đạt", 12, occupied));
    }

    @Test
    void keepsTheDomainAndCollisionSuffixWithinTheLimit() {
        var occupied = new HashSet<String>();
        String name = "Nguyễn " + "A".repeat(110);
        assertEquals(100, AccountUsername.allocate(name, 10, occupied).length());
        String second = AccountUsername.allocate(name, 11, occupied);
        assertEquals(100, second.length());
        assertTrue(second.endsWith("2@qlhs.com"));
        assertTrue(AccountUsername.isValid(second));
        assertEquals("hs12@qlhs.com", AccountUsername.allocate("王芳", 12, occupied));
    }
}
