package com.example.smsbe.importdata;

import com.example.smsbe.access.Access;
import com.example.smsbe.response.ResponseWrapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;

@RestController
@RequestMapping("/v1")
public class SchoolImportController {
    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    private final SchoolImport importer;
    private final Access access;

    public SchoolImportController(SchoolImport importer, Access access) {
        this.importer = importer;
        this.access = access;
    }

    @PostMapping(value = "/import-data/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseWrapper<SchoolImport.Result> preview(@RequestPart MultipartFile file) {
        requireAcademicStaff();
        return perform(file, false, false);
    }

    @PostMapping(value = "/import-data/commit", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseWrapper<SchoolImport.Result> commit(@RequestPart MultipartFile file) {
        requireAcademicStaff();
        return perform(file, true, false);
    }

    @GetMapping(value = "/student/import/template")
    ResponseEntity<byte[]> studentTemplate() throws IOException {
        requireAdmissionStaff();
        return ResponseEntity.ok().contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("Mau_tiep_nhan_hoc_sinh.xlsx").build().toString())
                .body(WorkbookInput.admissionTemplate());
    }

    @PostMapping(value = "/student/import/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseWrapper<SchoolImport.Result> previewStudents(@RequestPart MultipartFile file) {
        requireAdmissionStaff();
        return perform(file, false, true);
    }

    @PostMapping(value = "/student/import/commit", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseWrapper<SchoolImport.Result> commitStudents(@RequestPart MultipartFile file) {
        requireAdmissionStaff();
        return perform(file, true, true);
    }

    private void requireAcademicStaff() {
        if (!Access.ACADEMIC_STAFF.equals(access.require("SCHOOL_WRITE").role())) throw Access.forbidden();
    }

    private void requireAdmissionStaff() {
        if (Access.ADMIN.equals(access.requireStaff("STUDENT_WRITE").role())) throw Access.forbidden();
    }

    private ResponseWrapper<SchoolImport.Result> perform(MultipartFile file, boolean commit, boolean admissionsOnly) {
        try {
            var result = admissionsOnly ? importer.planAdmissions(WorkbookInput.readAdmissions(file), commit)
                    : importer.plan(WorkbookInput.read(file), commit);
            return new ResponseWrapper<SchoolImport.Result>().setStatusCode(200).setData(result);
        } catch (DataIntegrityViolationException | PessimisticLockingFailureException conflict) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Dữ liệu có thay đổi trong lúc nhập. Hãy kiểm tra lại tệp trước khi xác nhận.");
        }
    }
}
