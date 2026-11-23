package com.example.smsbe.core;

import com.example.smsbe.response.ResponseWrapper;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.Statement;
import java.util.List;

final class Api {
    private Api() {}

    static <T> ResponseWrapper<T> data(T value) {
        return new ResponseWrapper<T>().setStatusCode(200).setData(value);
    }

    static <T> T one(JdbcTemplate db, String sql, RowMapper<T> mapper, String label, Object... parameters) {
        return db.query(sql, mapper, parameters).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy " + label + "."));
    }

    static int insert(JdbcTemplate db, String sql, Object... payload) {
        var key = new GeneratedKeyHolder();
        db.update(connection -> {
            var ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < payload.length; i++) ps.setObject(i + 1, payload[i]);
            return ps;
        }, key);
        return key.getKey().intValue();
    }

    static List<Integer> integers(JdbcTemplate db, String sql, Object... args) {
        return db.queryForList(sql, Integer.class, args);
    }

    static String required(String value, int length, String field) {
        if (value == null || value.isBlank() || value.trim().length() > length) {
            throw bad(field + " phải có từ 1 đến " + length + " ký tự.");
        }
        return value.trim();
    }

    static BigDecimal weight(BigDecimal value) {
        if (value == null || value.compareTo(BigDecimal.ZERO) <= 0 || value.compareTo(new BigDecimal("99999.999")) > 0
                || value.stripTrailingZeros().scale() > 3) {
            throw bad("Hệ số phải lớn hơn 0 và có tối đa ba chữ số thập phân.");
        }
        return value;
    }

    static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
