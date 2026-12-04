package com.example.smsbe.workflow;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SchoolResultsTest {
    @Test
    void annualAverageWeightsSecondSemesterAndKeepsMissingDistinctFromZero() {
        assertEquals(new BigDecimal("8.7"), SchoolResults.annualAverage(new BigDecimal("6"), new BigDecimal("10")));
        assertEquals(new BigDecimal("6.0"), SchoolResults.annualAverage(BigDecimal.ZERO, new BigDecimal("9")));
        assertNull(SchoolResults.annualAverage(new BigDecimal("10"), null));
        assertNull(SchoolResults.annualAverage(null, new BigDecimal("10")));
    }

    @Test
    void onlyLatestClassCountsAfterStudentChangesClasses() {
        var first = new SchoolResults.Classroom(1, 10, "10A1");
        var second = new SchoolResults.Classroom(1, 10, "10A2");
        var term1 = new SchoolResults.Term(new SchoolResults.Period(11, 1, 1),
                Map.of(10, new SchoolResults.Placement(1, first), 11, new SchoolResults.Placement(1, first)), List.of(), Map.of());
        var term2 = new SchoolResults.Term(new SchoolResults.Period(12, 1, 2),
                Map.of(10, new SchoolResults.Placement(2, second)), List.of(), Map.of());
        assertEquals(Map.of(10, second, 11, first), SchoolResults.latestPlacement(List.of(term2, term1)));
    }

    @Test
    void completionUsesWholeRosterAndAverageUsesOnlyConfirmedScores() {
        var counts = new SchoolResults.Counts();
        assertNull(counts.rate());
        assertNull(counts.average());
        counts.add(true, new BigDecimal("8.0"));
        counts.add(false, null);
        counts.add(true, new BigDecimal("0.0"));
        var row = counts.row(new SchoolResults.Classroom(1, 10, "10A1"));
        assertEquals(3, row.total());
        assertEquals(2, row.complete());
        assertEquals(1, row.missing());
        assertEquals(new BigDecimal("66.67"), row.completionRate());
        assertEquals(new BigDecimal("4.0"), row.average());
    }

}
