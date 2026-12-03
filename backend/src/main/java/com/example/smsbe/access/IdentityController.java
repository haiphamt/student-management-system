package com.example.smsbe.access;

import com.example.smsbe.response.ResponseWrapper;
import com.example.smsbe.util.JwtUtil;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Map;

@RestController
@RequestMapping("/v1/auth")
public class IdentityController {
    static final String INITIAL_PASSWORD_PATH = "/change-initial-password";
    private final Access access;
    private final PasswordEncoder passwords;
    private final JwtUtil jwt;

    public IdentityController(Access access, PasswordEncoder passwords, JwtUtil jwt) {
        this.access = access;
        this.passwords = passwords;
        this.jwt = jwt;
    }

    record Login(String username, String password) {}
    record InitialPasswordChange(String username, String password, String newPassword) {}
    record Session(String token, String accessToken, int expiresIn, Access.Actor user, boolean mustChangePassword) {}

    @PostMapping("/login")
    ResponseWrapper<Session> login(@RequestBody Login body) {
        var account = authenticate(body.username(), body.password());
        if (account.mustChangePassword()) {
            return new ResponseWrapper<Session>().setStatusCode(200).setData(new Session(null, null, 0, null, true));
        }
        return session(account);
    }

    @PostMapping(INITIAL_PASSWORD_PATH)
    ResponseWrapper<Session> changeInitialPassword(@RequestBody InitialPasswordChange body) {
        var account = authenticate(body.username(), body.password());
        if (!account.mustChangePassword()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Tài khoản không còn cần đổi mật khẩu lần đầu.");
        }
        String newPassword = body.newPassword();
        if (newPassword == null || newPassword.isBlank() || newPassword.length() < 8
                || newPassword.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mật khẩu mới phải có ít nhất 8 ký tự và tối đa 72 byte.");
        }
        if (passwords.matches(newPassword, account.passwordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mật khẩu mới phải khác mật khẩu ban đầu.");
        }
        if (!access.replaceInitialPassword(account, passwords.encode(newPassword))) {
            throw invalid();
        }
        return session(account);
    }

    private Access.Credentials authenticate(String username, String password) {
        if (username == null || password == null || username.length() > 100
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw invalid();
        }
        var account = access.credentials(username.trim()).orElseThrow(IdentityController::invalid);
        if (!passwords.matches(password, account.passwordHash())) {
            throw invalid();
        }
        return account;
    }

    private ResponseWrapper<Session> session(Access.Credentials account) {
        var actor = access.permissions(account);
        var user = User.withUsername(actor.username()).password(account.passwordHash()).authorities(actor.role()).build();
        String token = jwt.generateToken(Map.of("uid", actor.id()), user);
        return new ResponseWrapper<Session>().setStatusCode(200)
                .setData(new Session(token, token, jwt.getExpirationTime(), actor, false));
    }

    @GetMapping("/me")
    ResponseWrapper<Access.Actor> me() {
        return new ResponseWrapper<Access.Actor>().setStatusCode(200).setData(access.current());
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Tên đăng nhập hoặc mật khẩu không đúng.");
    }
}
