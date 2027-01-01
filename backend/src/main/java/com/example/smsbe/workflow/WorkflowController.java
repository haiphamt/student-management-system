package com.example.smsbe.workflow;

import com.example.smsbe.response.ResponseWrapper;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/v1/workflow")
public class WorkflowController {
    private final AcademicWorkflow grades;
    private final AcademicReports reports;

    public WorkflowController(AcademicWorkflow grades, AcademicReports reports) {
        this.grades=grades;
        this.reports=reports;
    }

    @PutMapping("/gradebook/rules")
    public ResponseWrapper<?> configureRules(@RequestBody java.util.List<AcademicWorkflow.RuleInput> rules) {
        grades.configureRules(rules);
        return ok(null);
    }

    @GetMapping("/students/{id}/history")
    public ResponseWrapper<?> historyForStudent(@PathVariable int id) { return ok(grades.historyForStudent(id)); }

    @PutMapping("/gradebook/rule")
    public ResponseWrapper<?> configure(@RequestBody AcademicWorkflow.RuleInput rule) {
        grades.configure(rule);
        return ok(null);
    }

    @GetMapping("/context")
    public ResponseWrapper<?> context() {return ok(grades.context());}

    @GetMapping("/gradebook")
    public ResponseWrapper<?> gradebook(@RequestParam int classTermId,@RequestParam int semesterSubjectId) {
        return ok(grades.gradebook(classTermId,semesterSubjectId));
    }

    @GetMapping("/gradebook/history")
    public ResponseWrapper<?> history(@RequestParam int classTermId,@RequestParam int semesterSubjectId) {
        return ok(grades.history(classTermId,semesterSubjectId));
    }

    @PostMapping("/columns")
    public ResponseWrapper<?> create(@RequestBody AcademicWorkflow.NewColumn column) {
        return ok(Map.of("id",grades.create(column)));
    }

    @PutMapping("/columns/{id}/entries")
    public ResponseWrapper<?> draft(@PathVariable int id,@RequestBody AcademicWorkflow.ScoreEdits body) {
        grades.draft(id,body);
        return ok(null);
    }

    @ExceptionHandler(AcademicWorkflow.DraftValidationException.class)
    ResponseEntity<Map<String, Object>> invalidDraft(AcademicWorkflow.DraftValidationException error) {
        return ResponseEntity.badRequest().body(Map.of("statusCode", 400, "message", error.getMessage(), "issues", error.issues()));
    }

    @PostMapping("/columns/{id}/lock")
    public ResponseWrapper<?> lock(@PathVariable int id) {
        grades.lock(id);
        return ok(null);
    }

    @PostMapping("/requests")
    public ResponseWrapper<?> request(@RequestBody AcademicWorkflow.NewRequest body) {
        return ok(Map.of("id",grades.request(body)));
    }

    @GetMapping("/requests")
    public ResponseWrapper<?> requests() {return ok(grades.requests());}

    @PostMapping("/requests/{id}/review")
    public ResponseWrapper<?> review(@PathVariable int id,@RequestBody AcademicWorkflow.Decision body) {
        grades.review(id,body);
        return ok(null);
    }

    @GetMapping("/reports")
    public ResponseWrapper<?> preview(@RequestParam int semesterId,@RequestParam(required=false) Integer semesterSubjectId,
                                       @RequestParam(required=false) Integer classTermId) {
        return ok(reports.preview(new AcademicReports.Scope(semesterId,semesterSubjectId,classTermId)));
    }

    @PostMapping("/reports/rule-preview")
    public ResponseWrapper<?> previewRules(@RequestBody AcademicReports.RuleChange change) {
        return ok(reports.previewRules(change));
    }

    @GetMapping("/reports/subjects")
    public ResponseWrapper<?> subjectOverview(@RequestParam int semesterId,@RequestParam(required=false) Integer classTermId) {
        return ok(reports.overview(semesterId,classTermId));
    }

    @GetMapping("/reports/details")
    public ResponseWrapper<?> reportDetails(@RequestParam int semesterId, @RequestParam(required=false) Integer classTermId,
                                             @RequestParam(required=false) Integer grade,
                                             @RequestParam(required=false) Integer semesterSubjectId) {
        return ok(reports.details(semesterId,semesterSubjectId,classTermId,grade));
    }

    @GetMapping("/students/search")
    public ResponseWrapper<?> searchStudents(@RequestParam int schoolYearId,@RequestParam(defaultValue="") String keyword,
                                             @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="5") int size) {
        return ok(reports.students(schoolYearId,keyword,page,size));
    }

    @PostMapping("/reports/publish")
    public ResponseWrapper<?> publish(@RequestBody AcademicReports.Scope scope) {
        return ok(Map.of("id",reports.publish(scope)));
    }

    @GetMapping("/reports/publications/{id}")
    public ResponseWrapper<?> archive(@PathVariable int id) {return ok(reports.archive(id));}

    @GetMapping("/me/grades")
    public ResponseWrapper<?> own() {return ok(grades.ownGrades());}

    private static <T> ResponseWrapper<T> ok(T data) {
        return new ResponseWrapper<T>().setStatusCode(200).setData(data);
    }
}
