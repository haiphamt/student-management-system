package com.example.smsbe.workflow;

import com.example.smsbe.response.ResponseWrapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import static com.example.smsbe.workflow.AcademicWorkflow.conflict;

@RestController
@RequestMapping("/v1/workflow/gradebook/excel")
public class GradeWorkbookController {
    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    private final GradeWorkbook excel;

    public GradeWorkbookController(GradeWorkbook excel) {
        this.excel = excel;
    }

    @GetMapping
    public ResponseEntity<byte[]> export(@RequestParam int classTermId, @RequestParam int semesterSubjectId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("Bang_diem_mon_hoc.xlsx").build().toString())
                .body(excel.export(classTermId, semesterSubjectId));
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseWrapper<GradeWorkbook.Result> preview(@RequestParam int classTermId, @RequestParam int semesterSubjectId,
                                                        @RequestPart MultipartFile file) {
        return ok(excel.importFile(classTermId, semesterSubjectId, file, null));
    }

    @PostMapping(value = "/commit", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseWrapper<GradeWorkbook.Result> commit(@RequestParam int classTermId, @RequestParam int semesterSubjectId,
                                                       @RequestPart MultipartFile file, @RequestParam String previewKey) {
        if (!previewKey.matches("[0-9a-f]{64}")) throw conflict("Hãy xem trước tệp trước khi xác nhận.");
        try {
            return ok(excel.importFile(classTermId, semesterSubjectId, file, previewKey));
        } catch (AcademicWorkflow.DraftValidationException | DataIntegrityViolationException | PessimisticLockingFailureException failure) {
            throw conflict("Dữ liệu đã thay đổi trong lúc nhập. Hãy xem trước tệp lại.");
        }
    }

    private static ResponseWrapper<GradeWorkbook.Result> ok(GradeWorkbook.Result data) {
        return new ResponseWrapper<GradeWorkbook.Result>().setStatusCode(200).setData(data);
    }
}
