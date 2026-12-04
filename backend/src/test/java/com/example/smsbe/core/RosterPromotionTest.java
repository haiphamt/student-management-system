package com.example.smsbe.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RosterPromotionTest {
    @Test
    void advancesOnlyTheGradePrefixAndPreservesTheClassSuffix() {
        assertEquals("11A1", RosterController.promotedClassName("10A1",10));
        assertEquals("12A12", RosterController.promotedClassName("11A12",11));
        assertNull(RosterController.promotedClassName("12A1",12));
        assertNull(RosterController.promotedClassName("10A1",11));
        assertNull(RosterController.promotedClassName("1012",10));
    }
}
