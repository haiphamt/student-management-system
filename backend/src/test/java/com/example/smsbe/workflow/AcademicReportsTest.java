package com.example.smsbe.workflow;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AcademicReportsTest {
    private AcademicReports.Mark score(String weight, String mark, boolean locked) {
        return new AcademicReports.Mark(1, 1, new BigDecimal(weight), mark == null ? null : new BigDecimal(mark), locked);
    }

    @Test
    void eachAssessmentContributesUsingItsStoredWeightIncludingZero() {
        var marks = List.of(score("1","0",true),score("1","9",true),score("2","9",true));
        assertEquals(new BigDecimal("6.75"), AcademicReports.subjectAverage(marks));
    }

    @Test
    void totalsUseZeroForMissingAssessmentAndForAMissingSubject() {
        var subjects = List.of(new AcademicReports.Subject(1, new BigDecimal("2")), new AcademicReports.Subject(2, BigDecimal.ONE));
        var columns = Map.of(1, List.of(score("1",null,false),score("2","9",false)));
        assertEquals(new AcademicReports.StudentScore(new BigDecimal("4.0"),true,false),
                AcademicReports.studentScore(subjects,columns,1,false,false));
        assertEquals(new AcademicReports.StudentScore(new BigDecimal("6.0"),true,true),
                AcademicReports.studentScore(subjects.subList(0,1),columns,1,true,true));
    }
}
