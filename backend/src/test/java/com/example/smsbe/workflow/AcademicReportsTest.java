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
    void groupWeightAppliesOnceAfterChoosingAttempts() {
        var tx = List.of(score("1","9",true),score("1","8",true),score("3","8",true));
        for (boolean grouped : List.of(true,false)) {
            var all = new java.util.ArrayList<>(tx);
            for (int n : new int[]{7,5,0}) {
                all.add(new AcademicReports.Mark(1,1,BigDecimal.valueOf(2),BigDecimal.valueOf(n),
                        true,"GK",false,4,2,n,grouped));
            }
            var marks = AcademicReports.counted(all);
            assertEquals(5, marks.size());
            var result = AcademicReports.studentScore(List.of(new AcademicReports.Subject(1,BigDecimal.ONE)),
                    Map.of(1,marks),1,true,false);
            assertEquals(new BigDecimal(grouped ? "7.6" : "7.2"), result.score());
        }
    }

    @Test
    void ranksRoundedPublishedAveragesWithTiesOnly() {
        var eight = new AcademicReports.StudentScore(new BigDecimal("8.0"),false,true);
        var result = AcademicReports.rank(Map.of(1,eight,2,eight,
                3,new AcademicReports.StudentScore(BigDecimal.ZERO,false,true),
                4,new AcademicReports.StudentScore(BigDecimal.TEN,false,false),
                5,new AcademicReports.StudentScore(null,true,false)));
        assertEquals(3,result.size());
        assertEquals(1,result.get(1).rank());
        assertEquals(1,result.get(2).rank());
        assertEquals(3,result.get(3).rank());
    }

    @Test
    void missingStudentsDoNotDecreasePassRateButZerosDo() {
        var term = new AcademicWorkflow.Semester(1,null,null,"CLOSED",1,
                new BigDecimal("5"),new BigDecimal("6"),"WEIGHTED_PER_SCORE",null);
        var roster = new AcademicReports.ClassMarks(Map.of(1,"An",2,"Bình",3,"Chi"),
                Map.of(1,Map.of(1,List.of(score("1","8",true))),
                       2,Map.of(1,List.of(score("1","0",true)))), Map.of());
        var result = AcademicReports.summarize(new AcademicReports.Room(1,"10A1"),
                List.of(new AcademicReports.Subject(1,BigDecimal.ONE,"Toán")),term,roster,true,true);
        assertEquals(new AcademicReports.ResultRow(1,"10A1",3,1,new BigDecimal("50.00"),1,0), result.row());
        assertEquals(false,result.finalized());
    }

    @Test
    void highestAttemptsArePerTypeWithStableTiesAndZeroIsARealScore() {
        var a = new AcademicReports.Mark(1,1,BigDecimal.ONE,BigDecimal.ZERO,true,"TX1",false,1,2,1);
        var b = new AcademicReports.Mark(1,1,BigDecimal.ONE,BigDecimal.TEN,true,"TX2",false,1,2,2);
        var c = new AcademicReports.Mark(1,1,BigDecimal.ONE,BigDecimal.TEN,true,"TX3",false,1,2,3);
        var d = new AcademicReports.Mark(1,1,BigDecimal.ONE,null,false,"TX4",false,1,2,4);
        var exam = new AcademicReports.Mark(1,1,BigDecimal.ONE,BigDecimal.ONE,true,"GK");
        assertEquals(List.of(b,c,exam), AcademicReports.counted(List.of(a,c,b,d,exam)));
        assertEquals(List.of(b,a), AcademicReports.counted(List.of(a,b,d)));
        assertEquals(null, AcademicReports.subjectAverage(AcademicReports.counted(List.of(a,d))));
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
    void totalsWaitForMissingAssessmentsAndSubjects() {
        var subjects = List.of(new AcademicReports.Subject(1, new BigDecimal("2")), new AcademicReports.Subject(2, BigDecimal.ONE));
        var columns = Map.of(1, List.of(score("1",null,false),score("2","9",false)));
        assertEquals(new AcademicReports.StudentScore(null,true,false),
                AcademicReports.studentScore(subjects,columns,1,false,false));
        assertEquals(new AcademicReports.StudentScore(null,true,false),
                AcademicReports.studentScore(subjects.subList(0,1),columns,1,true,true));
    }

    @Test
    void missingCannotPassButAnEnteredZeroIsNotMissing() {
        var subjects = List.of(new AcademicReports.Subject(1, BigDecimal.ONE, "Toán"));
        var marks = Map.of(1, List.of(score("1","10",true),
                new AcademicReports.Mark(1,1,BigDecimal.ONE,null,true,"Thường xuyên 2")));
        var result = AcademicReports.studentScore(subjects,marks,1,true,true);
        assertEquals(new AcademicReports.StudentDetail(1,"10A1","HS000001","An",null,false,true,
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
        assertEquals(new AcademicReports.StudentDetail(1,"10A1","HS000001","An",null,false,true,
                        List.of("Văn — chưa có cột áp dụng"),List.of()),
                AcademicReports.detail(1,"10A1","An",result,new BigDecimal("5"),subjects,marks,List.of()));
    }
}
