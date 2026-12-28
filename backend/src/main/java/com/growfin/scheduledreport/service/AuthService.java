package com.growfin.scheduledreport.service;

import com.growfin.scheduledreport.dto.LoginRequest;
import com.growfin.scheduledreport.dto.LoginResponse;
import com.growfin.scheduledreport.dto.UserProfileResponse;
import com.growfin.scheduledreport.entity.AppUser;
import com.growfin.scheduledreport.repository.AppUserRepository;
import com.growfin.scheduledreport.security.AuthUserPrincipal;
import com.growfin.scheduledreport.security.JwtService;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(AppUserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    public LoginResponse login(LoginRequest request) {
        AppUser user = userRepository.findByUsername(request.username().trim())
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new BadCredentialsException("Invalid credentials");
        }

        String token = jwtService.generateToken(user);
        return new LoginResponse(
                token,
                "Bearer",
                jwtService.getExpirationSeconds(),
                toProfile(user)
        );
    }

    public UserProfileResponse toProfile(AuthUserPrincipal principal) {
        return new UserProfileResponse(
                principal.userId(),
                principal.username(),
                principal.displayName(),
                principal.role(),
                principal.timezone()
        );
    }

    private UserProfileResponse toProfile(AppUser user) {
        return new UserProfileResponse(
                user.getId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getRole(),
                user.getTimezone()
        );
    }
}
