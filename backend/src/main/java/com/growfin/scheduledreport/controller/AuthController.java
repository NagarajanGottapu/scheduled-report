package com.growfin.scheduledreport.controller;

import com.growfin.scheduledreport.dto.LoginRequest;
import com.growfin.scheduledreport.dto.LoginResponse;
import com.growfin.scheduledreport.dto.UserProfileResponse;
import com.growfin.scheduledreport.security.AuthUserPrincipal;
import com.growfin.scheduledreport.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> me(@AuthenticationPrincipal AuthUserPrincipal principal) {
        return ResponseEntity.ok(authService.toProfile(principal));
    }
}
