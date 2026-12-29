package com.example.smsbe.core;

import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.dao.DataAccessException;

@RestController
public class HealthController {
    private final JdbcTemplate db;

    public HealthController(JdbcTemplate db) {
        this.db = db;
    }

    @GetMapping("/health")
    public ResponseEntity<String> health() {
        try {
            db.queryForObject("SELECT 1", Integer.class);
            return ResponseEntity.ok("ok");
        } catch (DataAccessException unavailable) {
            return ResponseEntity.status(503).body("unavailable");
        }
    }
}
