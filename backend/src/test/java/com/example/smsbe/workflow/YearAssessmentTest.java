package com.example.smsbe.workflow;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

import static com.example.smsbe.workflow.YearAssessmentController.Level.*;
import static org.junit.jupiter.api.Assertions.*;

class YearAssessmentTest {
    @Test
    void secondSemesterConductCanRaiseOrLowerTheAnnualLevel() {
        assertEquals(GOOD, YearAssessmentController.conduct(FAIR, GOOD));
        assertEquals(FAIR, YearAssessmentController.conduct(GOOD, PASS));
        assertEquals(FAIR, YearAssessmentController.conduct(FAIL, GOOD));
        assertEquals(PASS, YearAssessmentController.conduct(FAIL, FAIR));
        assertEquals(FAIL, YearAssessmentController.conduct(GOOD, FAIL));
        assertNull(YearAssessmentController.conduct(null, GOOD));
    }

    @Test
    void learningUsesBothKindsOfSubjectAndCorrectsOnlyASingleOutlier() {
        assertEquals(GOOD, YearAssessmentController.learning(scores("8 8 8 8 8 8 6.5"), List.of("PASS")));
        assertEquals(FAIR, YearAssessmentController.learning(scores("8 8 8 8 8 8 3.5"), List.of("PASS")));
        assertEquals(PASS, YearAssessmentController.learning(scores("8 8 8 8 8 8 3.4"), List.of("PASS")));
        assertEquals(FAIL, YearAssessmentController.learning(scores("8 8 8 8 8 8 3.4 3.4"), List.of("PASS")));
        assertEquals(FAIR, YearAssessmentController.learning(scores("8 8 8 8 8 8"), List.of("FAIL")));
        assertTrue(YearAssessmentController.commentSubject("Hoạt động trải nghiệm, hướng nghiệp"));
        assertFalse(YearAssessmentController.commentSubject("Toán"));
    }

    @Test
    void academicAwardUsesTheLearningLevelAndSixHighScores() {
        var highScores = scores("9 9 9 9 9 9 6.5");
        assertEquals("EXCELLENT", YearAssessmentController.academicAward(GOOD, highScores));
        assertEquals("GOOD", YearAssessmentController.academicAward(GOOD, scores("9 9 9 9 9 8.9 6.5")));
        assertNull(YearAssessmentController.academicAward(FAIR, highScores));
        assertNull(YearAssessmentController.academicAward(null, highScores));
    }

    private static List<BigDecimal> scores(String values) {
        return Stream.of(values.split(" ")).map(BigDecimal::new).toList();
    }
}
