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
    private final Access access;
    private final PasswordEncoder passwords;
    private final JwtUtil jwt;

    public IdentityController(Access access, PasswordEncoder passwords, JwtUtil jwt) {
        this.access = access;
        this.passwords = passwords;
        this.jwt = jwt;
    }

    record Login(String username, String password) {}
    record Session(String token, String accessToken, int expiresIn, Access.Actor user) {}

    @PostMapping("/login")
    ResponseWrapper<Session> login(@RequestBody Login body) {
        if (body.username() == null || body.password() == null || body.username().length() > 100
                || body.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw invalid();
        }
        var account = access.credentials(body.username().trim()).orElseThrow(IdentityController::invalid);
        if (!passwords.matches(body.password(), account.passwordHash())) {
            throw invalid();
        }
        var actor = access.permissions(account);
        var user = User.withUsername(actor.username()).password(account.passwordHash()).authorities(actor.role()).build();
        String token = jwt.generateToken(Map.of("uid", actor.id()), user);
        return new ResponseWrapper<Session>().setStatusCode(200).setData(new Session(token, token, jwt.getExpirationTime(), actor));
    }

    @GetMapping("/me")
    ResponseWrapper<Access.Actor> me() {
        return new ResponseWrapper<Access.Actor>().setStatusCode(200).setData(access.current());
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Tên đăng nhập hoặc mật khẩu không đúng.");
    }
}
