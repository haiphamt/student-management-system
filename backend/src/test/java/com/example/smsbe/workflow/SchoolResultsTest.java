package com.example.smsbe.workflow;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SchoolResultsTest {
    @Test void manualReleaseRequiresEveryNumericSubjectForThePupil() {
        var subjects = List.of(new SchoolResults.SubjectOption("TOAN","Toán"),
                new SchoolResults.SubjectOption("VAN","Văn"),new SchoolResults.SubjectOption("GDTC","Giáo dục thể chất"));
        var term = new SchoolResults.Term(new SchoolResults.Period(1,1,1,"OPEN"),Map.of(),subjects,
                Map.of(1,Map.of("TOAN",BigDecimal.TEN,"VAN",BigDecimal.ONE),2,Map.of("TOAN",BigDecimal.TEN)));
        assertEquals(true, SchoolResults.allNumericResultsReady(term,1));
        assertEquals(false, SchoolResults.allNumericResultsReady(term,2));
        assertEquals(false, SchoolResults.allNumericResultsReady(term,3));
    }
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
        var term1 = new SchoolResults.Term(new SchoolResults.Period(11, 1, 1, "CLOSED"),
                Map.of(10, new SchoolResults.Placement(1, first,"An"), 11, new SchoolResults.Placement(1, first,"An")), List.of(), Map.of());
        var term2 = new SchoolResults.Term(new SchoolResults.Period(12, 1, 2, "CLOSED"),
                Map.of(10, new SchoolResults.Placement(2, second,"An")), List.of(), Map.of());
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

    @Test
    void confirmedLearningIsSeparateFromAwardsAndOutcomes() {
        var rows = List.of(
            new SchoolResults.DecisionPupil(1,"HS000001","An",10,"10A1","GOOD","GOOD","EXCELLENT","PROMOTED",0,0),
            new SchoolResults.DecisionPupil(2,"HS000002","Bình",10,"10A1","GOOD","FAIR",null,"PROMOTED",0,0),
            new SchoolResults.DecisionPupil(3,"HS000003","Chi",10,"10A1",null,null,null,"NOT_PROMOTED",null,null));
        assertEquals(new SchoolResults.DecisionTotals(3,0,1,2,0,1,2,0,0,0,1),
                SchoolResults.DecisionTotals.count(rows));
    }

    @Test
    void provisionalLearningRequiresAllResultsAndNeverInfersAnExemption() {
        var scores = new java.util.ArrayList<SchoolResults.SubjectResult>();
        for (int i=0;i<6;i++) scores.add(new SchoolResults.SubjectResult("M"+i,"Môn "+i,
                BigDecimal.TEN,null,null,null,null,null));
        assertEquals("GOOD",SchoolResults.projectedLearning(scores,1));
        assertNull(SchoolResults.projectedLearning(scores,0));
        scores.add(new SchoolResults.SubjectResult("GDTC","Giáo dục thể chất",null,null,null,"EXEMPT",null,null));
        assertNull(SchoolResults.projectedLearning(scores,1));
    }

    @Test
    void missingSubjectsDistinguishUnenteredScoresFromZeroByTerm() {
        var subjects = List.of(new SchoolResults.SubjectOption("TOAN","Toán"),new SchoolResults.SubjectOption("VAN","Văn"));
        var terms = List.of(new SchoolResults.Term(new SchoolResults.Period(1,1,1,"OPEN"),Map.of(),subjects,
                Map.of(1,Map.of("TOAN",BigDecimal.ZERO))));
        assertEquals(List.of("Văn"),SchoolResults.missingSubjects(terms,1,1,subjects));
        assertEquals(List.of("Toán","Văn"),SchoolResults.missingSubjects(terms,1,2,subjects));
    }
}
