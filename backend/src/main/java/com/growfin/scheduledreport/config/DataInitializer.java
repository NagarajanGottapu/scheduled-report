package com.growfin.scheduledreport.config;

import com.growfin.scheduledreport.entity.AppUser;
import com.growfin.scheduledreport.entity.UserRole;
import com.growfin.scheduledreport.repository.AppUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final AppProperties appProperties;
    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public DataInitializer(
            AppProperties appProperties,
            AppUserRepository userRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.appProperties = appProperties;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!appProperties.seed().demoUsers()) {
            return;
        }
        seedUser("admin", "Admin Operator", UserRole.ADMIN, "Asia/Kolkata", appProperties.seed().adminPassword());
        seedUser("manager", "Report Manager", UserRole.MANAGER, "Europe/London", appProperties.seed().managerPassword());
        seedUser("viewer", "Read-Only Viewer", UserRole.VIEWER, "America/New_York", appProperties.seed().viewerPassword());
    }

    private void seedUser(String username, String displayName, UserRole role, String timezone, String rawPassword) {
        if (rawPassword == null || rawPassword.isBlank()) {
            log.warn("Skipping demo user '{}' because password env var is not configured", username);
            return;
        }
        if (userRepository.findByUsername(username).isPresent()) {
            return;
        }
        AppUser user = new AppUser();
        user.setUsername(username);
        user.setDisplayName(displayName);
        user.setRole(role);
        user.setTimezone(timezone);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        userRepository.save(user);
        log.info("Seeded demo user '{}' with role {}", username, role);
    }
}
