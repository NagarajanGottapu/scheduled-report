package com.growfin.scheduledreport.integration;

import java.io.InputStream;
import java.util.List;

public interface EmailProvider {
    default void sendReportEmail(
            List<String> recipients,
            String subject,
            String htmlBody,
            String attachmentFilename,
            InputStream attachmentStream
    ) {
        sendReportEmail(recipients, subject, htmlBody, attachmentFilename, "text/csv", attachmentStream);
    }

    void sendReportEmail(
            List<String> recipients,
            String subject,
            String htmlBody,
            String attachmentFilename,
            String contentType,
            InputStream attachmentStream
    );
}
