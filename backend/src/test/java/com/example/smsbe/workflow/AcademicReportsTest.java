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
    void rulePreviewUsesSeparateThresholdsAndRecalculatesRounding() {
        var subjects = List.of(new AcademicReports.Subject(1,BigDecimal.ONE,"Toán"));
        var current = new AcademicWorkflow.Semester(1,null,null,"OPEN",1,
                new BigDecimal("5"),new BigDecimal("6"),"WEIGHTED_PER_SCORE",null);
        var change = new AcademicReports.RuleChange(1,new BigDecimal("5"),new BigDecimal("4.95"),2,40,15,20);
        var subject = new AcademicReports.ImpactCounter("Toán",subjects,true);
        var term = new AcademicReports.ImpactCounter("HK",subjects,false);
        var marks = Map.of(1,List.of(score("1","4.9",true),score("1","5",true)));
        subject.compare(marks,current,change,true);
        term.compare(marks,current,change,true);
        assertEquals(new AcademicReports.Comparison("Toán",1,0,1),subject.result());
        assertEquals(new AcademicReports.Comparison("HK",0,1,1),term.result());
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

    @Test
    void missingAndPassingOverlapAtThresholdButAnEnteredZeroIsNotMissing() {
        var subjects = List.of(new AcademicReports.Subject(1, BigDecimal.ONE, "Toán"));
        var marks = Map.of(1, List.of(score("1","10",true),
                new AcademicReports.Mark(1,1,BigDecimal.ONE,null,true,"Thường xuyên 2")));
        var result = AcademicReports.studentScore(subjects,marks,1,true,true);
        assertEquals(new AcademicReports.StudentDetail(1,"10A1","HS000001","An",new BigDecimal("5.0"),true,true,
                        List.of("Toán — Thường xuyên 2"),List.of()),
                AcademicReports.detail(1,"10A1","An",result,new BigDecimal("5"),subjects,marks,List.of()));
        var zero = Map.of(1, List.of(score("1","0",true)));
        var scored = AcademicReports.studentScore(subjects,zero,1,true,true);
        assertEquals(new AcademicReports.StudentDetail(1,"10A1","HS000001","An",new BigDecimal("0.0"),false,false,List.of(),List.of()),
                AcademicReports.detail(1,"10A1","An",scored,new BigDecimal("5"),subjects,zero,List.of()));
    }

    @Test
    void exemptionsPreserveRosterButSkipThresholdMissingAndWeight() {
        var term = new AcademicWorkflow.Semester(1,null,null,"OPEN",1,
                new BigDecimal("5"),new BigDecimal("6"),"WEIGHTED_PER_SCORE",null);
        var room = new AcademicReports.Room(1,"12A1");
        var subjects = List.of(new AcademicReports.Subject(1,BigDecimal.ONE,"Toán"),
                new AcademicReports.Subject(2,BigDecimal.ONE,"Văn"));
        var roster = new AcademicReports.ClassMarks(Map.of(1,"An",2,"Bình"),
                Map.of(1,Map.of(1,List.of(score("1","8",true)))),
                Map.of(1,java.util.Set.of(2),2,java.util.Set.of(1,2)));
        assertEquals(new AcademicReports.ResultRow(1,"12A1",2,1,new BigDecimal("100.00"),0,1),
                AcademicReports.summarize(room,subjects,term,roster,false,false).row());
        assertEquals(new AcademicReports.ResultRow(1,"12A1",2,0,null,0,2),
                AcademicReports.summarize(room,List.of(subjects.get(1)),term,roster,true,false).row());
    }

    @Test
    void termDetailIdentifiesTheSubjectWithoutApplicableColumns() {
        var subjects = List.of(new AcademicReports.Subject(1,BigDecimal.ONE,"Toán"),
                new AcademicReports.Subject(2,BigDecimal.ONE,"Văn"));
        var marks = Map.of(1,List.of(score("1","8",true)));
        var result = AcademicReports.studentScore(subjects,marks,1,false,true);
        assertEquals(new AcademicReports.StudentDetail(1,"10A1","HS000001","An",new BigDecimal("4.0"),false,true,
                        List.of("Văn — chưa có cột áp dụng"),List.of()),
                AcademicReports.detail(1,"10A1","An",result,new BigDecimal("5"),subjects,marks,List.of()));
    }
}
