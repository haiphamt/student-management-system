package com.example.smsbe.access;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

@Component
public class InitialAdministrator implements ApplicationRunner {
    private final JdbcTemplate db;
    private final PasswordEncoder passwords;
    private final String username;
    private final String displayName;
    private final String password;

    public InitialAdministrator(JdbcTemplate db, PasswordEncoder passwords,
                                @Value("${BOOTSTRAP_ADMIN_USERNAME:}") String username,
                                @Value("${BOOTSTRAP_ADMIN_NAME:}") String displayName,
                                @Value("${BOOTSTRAP_ADMIN_PASSWORD:}") String password) {
        this.db = db;
        this.passwords = passwords;
        this.username = AccountUsername.normalize(username);
        this.displayName = displayName.strip();
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        if (username.isEmpty() && displayName.isEmpty() && password.isEmpty()) return;

        Integer adminRole = db.queryForObject("SELECT id FROM app_role WHERE code='ADMIN' FOR UPDATE", Integer.class);
        Integer activeAdministrators = db.queryForObject(
                "SELECT COUNT(*) FROM app_user WHERE role_id=? AND is_active=TRUE", Integer.class, adminRole);
        if (activeAdministrators != null && activeAdministrators > 0) return;

        if (!AccountUsername.isValid(username) || displayName.isEmpty() || displayName.length() > 255
                || password.isBlank() || password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException("Cần tên đăng nhập, họ tên và mật khẩu hợp lệ để tạo quản trị viên đầu tiên.");
        }
        db.update("""
                INSERT INTO app_user(role_id, display_name, username, password_hash, is_active)
                VALUES (?, ?, ?, ?, TRUE)
                """, adminRole, displayName, username, passwords.encode(password));
    }
}
