package com.growfin.scheduledreport.dto;

import com.growfin.scheduledreport.entity.UserRole;

public record UserProfileResponse(
        Long id,
        String username,
        String displayName,
        UserRole role,
        String timezone
) {}
