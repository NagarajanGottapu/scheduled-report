package com.growfin.scheduledreport.dto;

public record LoginResponse(
        String token,
        String tokenType,
        long expiresInSeconds,
        UserProfileResponse user
) {}
