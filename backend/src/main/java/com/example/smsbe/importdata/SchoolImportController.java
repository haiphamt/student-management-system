package com.example.smsbe.importdata;

import com.example.smsbe.access.Access;
import com.example.smsbe.response.ResponseWrapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/v1/import-data")
public class SchoolImportController {
    private final SchoolImport importer;
    private final Access access;

    public SchoolImportController(SchoolImport importer, Access access) {
        this.importer = importer;
        this.access = access;
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseWrapper<SchoolImport.Result> preview(@RequestPart MultipartFile file) {
        return perform(file, false);
    }

    @PostMapping(value = "/commit", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseWrapper<SchoolImport.Result> commit(@RequestPart MultipartFile file) {
        return perform(file, true);
    }

    private ResponseWrapper<SchoolImport.Result> perform(MultipartFile file, boolean commit) {
        if (!Access.ADMIN.equals(access.require("USER_MANAGE").role())) throw Access.forbidden();
        try {
            var result = importer.plan(WorkbookInput.read(file), commit);
            return new ResponseWrapper<SchoolImport.Result>().setStatusCode(200).setData(result);
        } catch (DataIntegrityViolationException | PessimisticLockingFailureException conflict) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Dữ liệu có thay đổi trong lúc nhập. Hãy kiểm tra lại tệp trước khi xác nhận.");
        }
    }
}
