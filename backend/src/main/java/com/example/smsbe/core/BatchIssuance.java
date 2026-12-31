package com.example.smsbe.core;

import com.example.smsbe.access.Access;
import jakarta.annotation.PreDestroy;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.stereotype.Component;

@Component
class BatchIssuance {
    private static final MediaType XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    private static final SecureRandom RANDOM = new SecureRandom();

    record TemporaryPassword(String value, String hash) {
        @Override public String toString() { return "[redacted]"; }
    }

    private final Access access;
    private final PasswordEncoder encoder;
    private final TransactionTemplate issuanceTransaction;
    private final ExecutorService passwordWorkers = Executors.newFixedThreadPool(4);

    BatchIssuance(Access access, PasswordEncoder encoder, PlatformTransactionManager transactionManager) {
        this.access = access;
        this.encoder = encoder;
        this.issuanceTransaction = new TransactionTemplate(transactionManager);
        issuanceTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @PreDestroy
    void stopPasswordWorkers() {
        passwordWorkers.shutdown();
    }

    <T> T save(java.util.function.Supplier<T> work) {
        return issuanceTransaction.execute(status -> work.get());
    }

    <K> Map<K, TemporaryPassword> preparePasswords(List<K> eligible) {
        List<Callable<TemporaryPassword>> tasks = new ArrayList<>(eligible.size());
        for (int i = 0; i < eligible.size(); i++) {
            tasks.add(() -> {
                String password = temporaryPassword();
                return new TemporaryPassword(password, encoder.encode(password));
            });
        }
        try {
            var hashes = passwordWorkers.invokeAll(tasks);
            Map<K, TemporaryPassword> passwords = new HashMap<>();
            for (int i = 0; i < eligible.size(); i++) passwords.put(eligible.get(i), hashes.get(i).get());
            return passwords;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Việc cấp tài khoản bị gián đoạn. Hãy thử lại.", interrupted);
        } catch (ExecutionException failed) {
            throw new IllegalStateException("Không thể chuẩn bị mật khẩu tạm.", failed.getCause());
        }
    }

    void requireAdmin() {
        if (!Access.ADMIN.equals(access.require("USER_MANAGE").role())) throw Access.forbidden();
    }

    static ResponseEntity.BodyBuilder workbook(String filename) {
        return ResponseEntity.ok().contentType(XLSX).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString());
    }

    private static String temporaryPassword() {
        byte[] bytes = new byte[18];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
