package com.mahaveer.examination.config;

import com.mahaveer.examination.entity.RoleType;
import com.mahaveer.examination.entity.UserEntity;
import com.mahaveer.examination.repository.UserRepository;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SeedAdminRunner implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.admin.email:}")
    private String adminEmail;

    @Value("${app.admin.password:}")
    private String adminPassword;

    @Value("${app.admin.full-name:Mahaveer Platform Super Admin}")
    private String adminFullName;

    @Override
    public void run(String... args) {
        if (adminEmail.isBlank() && adminPassword.isEmpty()) {
            return;
        }
        if (adminEmail.isBlank() || adminPassword.isBlank()) {
            throw new IllegalStateException("Configure both APP_ADMIN_EMAIL and APP_ADMIN_PASSWORD to bootstrap the platform admin");
        }

        String email = adminEmail.trim().toLowerCase(Locale.ROOT);
        userRepository.findByEmailIgnoreCase(email)
                .orElseGet(() -> userRepository.save(UserEntity.builder()
                        .email(email)
                        .fullName(adminFullName.trim())
                        .passwordHash(passwordEncoder.encode(adminPassword))
                        .primaryRole(RoleType.PLATFORM_ADMIN)
                        .status("ACTIVE")
                        .build()));
    }
}
