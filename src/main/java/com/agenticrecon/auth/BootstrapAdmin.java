package com.agenticrecon.auth;

import com.agenticrecon.audit.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * Creates the first person at the very first start, when there are no users:
 * the platform admin, in the DEFAULT company (which owns any data recorded
 * before companies existed).
 *
 * Username: ADMIN_USERNAME (default "admin"). Password: ADMIN_PASSWORD. Without
 * ADMIN_PASSWORD a random password is generated and written to the log once;
 * sign in with it and change it straight away.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class BootstrapAdmin implements ApplicationRunner {

    private final AppUserRepository userRepository;
    private final CompanyRepository companyRepository;
    private final UserService userService;
    private final AuditService auditService;

    @Value("${security.bootstrap-admin.username:admin}")
    private String username;

    @Value("${security.bootstrap-admin.password:}")
    private String password;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.count() > 0) {
            return;
        }
        Company company = companyRepository.findByCode(Company.DEFAULT_CODE)
                .orElseThrow(() -> new IllegalStateException("The DEFAULT company is missing; the V3 migration creates it"));

        boolean generated = password == null || password.isBlank();
        String initialPassword = password;
        if (generated) {
            byte[] bytes = new byte[12];
            new SecureRandom().nextBytes(bytes);
            initialPassword = HexFormat.of().formatHex(bytes);
        }
        AppUser admin = userService.createUser(company.getId(), username, "Platform admin", null, initialPassword,
                Role.ADMIN, true);
        auditService.record(company.getId(), AuditService.ENTITY_USER, admin.getUsername(), "CREATED",
                AuditService.SYSTEM_ACTOR, "first platform admin, created at first start");

        if (generated) {
            log.warn("""

                    ===================================================================
                    No users existed, so a platform admin was created:
                      username: {}
                      password: {}
                    Sign in and change this password (Account page). It is shown once.
                    Set ADMIN_PASSWORD before the first start to choose it yourself.
                    ===================================================================""",
                    admin.getUsername(), initialPassword);
        } else {
            log.info("No users existed: created platform admin '{}' with the password from ADMIN_PASSWORD",
                    admin.getUsername());
        }
    }

}
