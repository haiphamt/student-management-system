package com.example.smsbe.workflow;

import com.example.smsbe.response.ResponseWrapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/workflow/reports")
public class SchoolResultsController {
    private final SchoolResults results;

    public SchoolResultsController(SchoolResults results) {
        this.results = results;
    }

    @GetMapping("/periods")
    public ResponseWrapper<SchoolResults.Periods> periods() {
        return ok(results.periods());
    }

    @GetMapping("/year")
    public ResponseWrapper<SchoolResults.YearReport> report(@RequestParam int schoolYearId,
            @RequestParam(required = false) Integer gradeId, @RequestParam(required = false) String className,
            @RequestParam(required = false) String subjectId) {
        return ok(results.report(schoolYearId, gradeId, className, subjectId));
    }

    @GetMapping("/year/decisions")
    public ResponseWrapper<SchoolResults.DecisionReport> decisions(@RequestParam int schoolYearId,
            @RequestParam(required = false) Integer gradeId, @RequestParam(required = false) String className) {
        return ok(results.decisions(schoolYearId, gradeId, className));
    }

    @GetMapping("/students")
    public ResponseWrapper<SchoolResults.PupilPage> pupils(@RequestParam int schoolYearId,
            @RequestParam(defaultValue = "") String keyword, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ok(results.pupils(schoolYearId, keyword, page, size));
    }

    @GetMapping("/students/{studentId}/results")
    public ResponseWrapper<SchoolResults.Slip> slip(@PathVariable int studentId, @RequestParam int schoolYearId,
            @RequestParam(required = false) Integer semesterId) {
        return ok(results.studentSlip(studentId, schoolYearId, semesterId));
    }

    @GetMapping("/my-results")
    public ResponseWrapper<SchoolResults.Slip> ownSlip(@RequestParam int schoolYearId,
            @RequestParam(required = false) Integer semesterId) {
        return ok(results.ownSlip(schoolYearId, semesterId));
    }

    private static <T> ResponseWrapper<T> ok(T data) {
        return new ResponseWrapper<T>().setStatusCode(200).setData(data);
    }
}
