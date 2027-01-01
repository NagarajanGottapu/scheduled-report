package com.growfin.scheduledreport.service;

import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.dto.LoginRequest;
import com.growfin.scheduledreport.entity.AppUser;
import com.growfin.scheduledreport.entity.UserRole;
import com.growfin.scheduledreport.repository.AppUserRepository;
import com.growfin.scheduledreport.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock AppUserRepository userRepository;

    @Test
    void loginReturnsSignedJwtForValidCredentialsAndRejectsInvalid() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        AppProperties props = new AppProperties(
                new AppProperties.Jwt("unit-test-jwt-secret-must-be-at-least-32-chars", 30),
                new AppProperties.Cors(List.of("*")),
                new AppProperties.Scheduler(false, 10000, 10),
                new AppProperties.Outbox(false, 1000, 10),
                new AppProperties.Runs(3, 1000),
                new AppProperties.Mail("mock", "from@example.com"),
                new AppProperties.Storage("memory", "./tmp", new AppProperties.Storage.Minio("http://x", "a", "b", "c", 5242880)),
                new AppProperties.Seed(false, "", "", "")
        );
        JwtService jwtService = new JwtService(props);
        AuthService authService = new AuthService(userRepository, encoder, jwtService);

        AppUser user = new AppUser();
        user.setId(1L);
        user.setUsername("admin");
        user.setDisplayName("Admin");
        user.setRole(UserRole.ADMIN);
        user.setTimezone("Asia/Kolkata");
        user.setPasswordHash(encoder.encode("s3cret!"));

        when(userRepository.findByUsername("admin")).thenReturn(Optional.of(user));
        when(userRepository.findByUsername("nobody")).thenReturn(Optional.empty());

        var res = authService.login(new LoginRequest("admin", "s3cret!"));
        assertThat(res.token()).isNotBlank();
        var principal = jwtService.parseToken(res.token());
        assertThat(principal.username()).isEqualTo("admin");
        assertThat(principal.role()).isEqualTo(UserRole.ADMIN);

        assertThatThrownBy(() -> authService.login(new LoginRequest("admin", "wrong")))
                .isInstanceOf(BadCredentialsException.class);
        assertThatThrownBy(() -> authService.login(new LoginRequest("nobody", "s3cret!")))
                .isInstanceOf(BadCredentialsException.class);
    }
}
