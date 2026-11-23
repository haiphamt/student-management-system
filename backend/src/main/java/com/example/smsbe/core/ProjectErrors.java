package com.example.smsbe.core;

import com.example.smsbe.response.ResponseWrapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class ProjectErrors {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ResponseWrapper<Void>> http(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(new ResponseWrapper<Void>()
                .setStatusCode(error.getStatusCode().value()).setMessage(error.getReason()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ResponseWrapper<Void>> database(DataIntegrityViolationException error) {
        return ResponseEntity.status(409).body(new ResponseWrapper<Void>().setStatusCode(409)
                .setMessage("Dữ liệu đã tồn tại hoặc đang được nghiệp vụ khác sử dụng."));
    }
}
