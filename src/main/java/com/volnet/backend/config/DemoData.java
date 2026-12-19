package com.volnet.backend.config;

import com.volnet.backend.auth.AuthService;
import com.volnet.backend.common.Db;
import com.volnet.backend.membership.Access;
import com.volnet.backend.user.Accounts;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("dev")
@RequiredArgsConstructor
public class DemoData implements ApplicationRunner {
    private final AuthService auth;
    private final Db db;
    private final Accounts accounts;
    private final Access access;

    @Value("${VOLNET_SEED_PASSWORD:}")
    String password;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (password.isBlank()) return;
        if (password.length() < 12)
            throw new IllegalArgumentException("Seed password requires at least 12 characters");
        db.lock();
        if (accounts.findByEmail("organizer@example.invalid").isPresent()) return;
        long org = db.insert("insert into organizations(name) values(?)", "VOLNET Demo");
        for (String role : java.util.List.of("ORGANIZER", "COORDINATOR", "VOLUNTEER")) {
            String email = role.toLowerCase(java.util.Locale.ROOT) + "@example.invalid";
            long uid =
                    auth.register(
                            new AuthService.Registration(email, "Demo " + role, password), false);
            access.enroll(org, uid, role);
        }
    }
}
