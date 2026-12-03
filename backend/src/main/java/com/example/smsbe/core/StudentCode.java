package com.example.smsbe.core;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Locale;
import java.util.regex.Pattern;

public final class StudentCode {
    private static final String PREFIX = "HS";
    private static final Pattern GENERATED = Pattern.compile("HS-?([0-9]{6,10})", Pattern.CASE_INSENSITIVE);

    private StudentCode() {}

    public static String display(int id) {
        return PREFIX + String.format(Locale.ROOT, "%06d", id);
    }

    public static Integer generatedId(String code) {
        var match = GENERATED.matcher(code);
        if (!match.matches()) return null;
        String digits = match.group(1);
        Integer id = numericId(digits);
        return id != null && display(id).substring(PREFIX.length()).equals(digits) ? id : null;
    }

    static Integer resolve(JdbcTemplate db, String code) {
        Integer generated = generatedId(code);
        // Official codes always refer to the system ID, even when an old source code has the same text.
        String findById = "SELECT id FROM student WHERE deleted_at IS NULL AND id=?";
        if (generated != null) return db.queryForList(findById, Integer.class, generated).stream().findFirst().orElse(null);

        var bySource = db.queryForList("SELECT id FROM student WHERE deleted_at IS NULL AND source_code=?", Integer.class, code);
        if (!bySource.isEmpty()) return bySource.get(0);
        Integer id = numericId(code);
        return id == null ? null : db.queryForList(findById, Integer.class, id).stream().findFirst().orElse(null);
    }

    private static Integer numericId(String code) {
        try {
            int id = Integer.parseInt(code);
            return id > 0 ? id : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }
}
