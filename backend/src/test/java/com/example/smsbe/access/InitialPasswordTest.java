package com.example.smsbe.access;

import com.example.smsbe.util.JwtUtil;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IdentityController.class)
@Import(ProjectSecurity.class)
class InitialPasswordTest {
    private static final String USERNAME = "student@qlhs.com";
    private static final String INITIAL_PASSWORD = "initial-example";
    private static final String NEW_PASSWORD = "changed-example";
    private static final String CHANGE_PATH = "/v1/auth" + IdentityController.INITIAL_PASSWORD_PATH;

    @Autowired MockMvc mvc;
    @Autowired PasswordEncoder passwords;
    @MockBean Access access;
    @MockBean JwtUtil jwt;

    @Test
    void pendingAccountCanOnlyObtainSessionAfterReplacingInitialPassword() throws Exception {
        var actor = new Access.Actor(1, USERNAME, "Học sinh", Access.STUDENT, 7, Set.of("SELF_VIEW"));
        var pending = new Access.Credentials(actor, 4, passwords.encode(INITIAL_PASSWORD), true);
        var credentials = new AtomicReference<>(pending);
        when(access.credentials(USERNAME)).thenAnswer(call -> Optional.of(credentials.get()));
        when(access.permissions(any())).thenReturn(actor);
        when(access.replaceInitialPassword(eq(pending), anyString())).thenAnswer(call ->
                credentials.compareAndSet(pending, new Access.Credentials(actor, 4, call.getArgument(1), false)));
        when(jwt.generateToken(eq(Map.of("uid", 1)), any())).thenReturn("active-token");
        Claims claims = Jwts.claims().setSubject(USERNAME);
        claims.put("uid", 1);
        when(jwt.<Claims>extractClaim(eq("active-token"), any())).thenReturn(claims);

        mvc.perform(post("/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(INITIAL_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mustChangePassword").value(true))
                .andExpect(jsonPath("$.data.token").doesNotExist());
        mvc.perform(get("/v1/auth/me").header("Authorization", "Bearer active-token"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(CHANGE_PATH).contentType(MediaType.APPLICATION_JSON)
                        .content(changeBody("incorrect", NEW_PASSWORD)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(CHANGE_PATH).contentType(MediaType.APPLICATION_JSON)
                        .content(changeBody(INITIAL_PASSWORD, INITIAL_PASSWORD)))
                .andExpect(status().isBadRequest());
        mvc.perform(post(CHANGE_PATH).contentType(MediaType.APPLICATION_JSON)
                        .content(changeBody(INITIAL_PASSWORD, "ế".repeat(25))))
                .andExpect(status().isBadRequest());
        mvc.perform(post(CHANGE_PATH).contentType(MediaType.APPLICATION_JSON)
                        .content(changeBody(INITIAL_PASSWORD, NEW_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mustChangePassword").value(false))
                .andExpect(jsonPath("$.data.token").value("active-token"));
        mvc.perform(post(CHANGE_PATH).contentType(MediaType.APPLICATION_JSON)
                        .content(changeBody(INITIAL_PASSWORD, NEW_PASSWORD)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(CHANGE_PATH).contentType(MediaType.APPLICATION_JSON)
                        .content(changeBody(NEW_PASSWORD, INITIAL_PASSWORD)))
                .andExpect(status().isConflict());
        mvc.perform(post("/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(INITIAL_PASSWORD)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(NEW_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mustChangePassword").value(false))
                .andExpect(jsonPath("$.data.token").value("active-token"));
    }

    private static String loginBody(String password) {
        return """
                {"username":"%s","password":"%s"}
                """.formatted(USERNAME, password);
    }

    private static String changeBody(String password, String replacement) {
        return """
                {"username":"%s","password":"%s","newPassword":"%s"}
                """.formatted(USERNAME, password, replacement);
    }
}
