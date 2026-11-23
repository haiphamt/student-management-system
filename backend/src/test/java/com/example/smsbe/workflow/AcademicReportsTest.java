package com.example.smsbe.workflow;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AcademicReportsTest {
    private AcademicReports.Mark score(int type, String weight, String mark) {
        return new AcademicReports.Mark(1, 1, type, new BigDecimal(weight), new BigDecimal(mark), true);
    }

    @Test
    void eachAssessmentContributesUsingItsStoredWeightIncludingZero() {
        var marks = List.of(score(1,"1","0"),score(1,"1","9"),score(2,"2","9"));
        assertEquals(new BigDecimal("6.75"), AcademicReports.subjectAverage(marks,"WEIGHTED_PER_SCORE"));
        assertEquals(new BigDecimal("7.5"), AcademicReports.subjectAverage(marks,"WEIGHTED_PER_TYPE"));
    }

    @Test
    void weightingByTypeUsesTheStoredWeightsWhenTheCatalogChanges() {
        var marks = List.of(score(1,"1","6"),score(1,"3","8"),score(2,"1","10"));
        var actual = AcademicReports.subjectAverage(marks,"WEIGHTED_PER_TYPE").setScale(2,RoundingMode.HALF_UP);
        assertEquals(new BigDecimal("8.00"),actual);
    }
}
