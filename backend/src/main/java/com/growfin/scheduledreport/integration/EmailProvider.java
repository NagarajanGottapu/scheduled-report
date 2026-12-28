package com.growfin.scheduledreport.integration;

import java.io.InputStream;
import java.util.List;

public interface EmailProvider {
    void sendReportEmail(
            List<String> recipients,
            String subject,
            String htmlBody,
            String attachmentFilename,
            InputStream attachmentStream
    );
}
