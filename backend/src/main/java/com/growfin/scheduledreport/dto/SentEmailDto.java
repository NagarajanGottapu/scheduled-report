package com.growfin.scheduledreport.dto;

import java.time.Instant;
import java.util.List;

public record SentEmailDto(
        Long id,
        List<String> recipients,
        String subject,
        String htmlBody,
        String attachmentFilename,
        String contentType,
        int attachmentSizeBytes,
        Instant sentAt
) {}
