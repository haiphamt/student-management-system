package com.example.smsbe;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.context.annotation.Import;
import com.example.smsbe.util.JwtUtil;

@SpringBootApplication(
        scanBasePackages = {"com.example.smsbe.access", "com.example.smsbe.core",
                "com.example.smsbe.workflow", "com.example.smsbe.importdata"},
        exclude = {HibernateJpaAutoConfiguration.class, JpaRepositoriesAutoConfiguration.class, UserDetailsServiceAutoConfiguration.class})
@Import(JwtUtil.class)
public class SmsBeApplication {

    public static void main(String[] args) {
        SpringApplication.run(SmsBeApplication.class, args);
    }

}
