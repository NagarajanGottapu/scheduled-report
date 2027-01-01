package com.growfin.scheduledreport.integration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

@Component
@ConditionalOnProperty(name = "app.mail.provider", havingValue = "mock")
public class MockEmailProvider implements EmailProvider {

    private static final Logger log = LoggerFactory.getLogger(MockEmailProvider.class);

    public record SentEmail(List<String> recipients, String subject, String htmlBody, String filename, byte[] attachment) {
        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SentEmail other)) return false;
            return java.util.Objects.equals(recipients, other.recipients)
                    && java.util.Objects.equals(subject, other.subject)
                    && java.util.Objects.equals(htmlBody, other.htmlBody)
                    && java.util.Objects.equals(filename, other.filename)
                    && java.util.Arrays.equals(attachment, other.attachment);
        }

        @Override
        public int hashCode() {
            int result = java.util.Objects.hash(recipients, subject, htmlBody, filename);
            return 31 * result + java.util.Arrays.hashCode(attachment);
        }

        @Override
        public String toString() {
            return "SentEmail[recipients=" + recipients
                    + ", subject=" + subject
                    + ", filename=" + filename
                    + ", attachmentBytes=" + (attachment == null ? 0 : attachment.length) + "]";
        }
    }

    private final List<SentEmail> sent = new CopyOnWriteArrayList<>();

    @Override
    public void sendReportEmail(
            List<String> recipients,
            String subject,
            String htmlBody,
            String attachmentFilename,
            InputStream attachmentStream
    ) {
        try {
            byte[] bytes = attachmentStream.readAllBytes();
            sent.add(new SentEmail(List.copyOf(recipients), subject, htmlBody, attachmentFilename, bytes));
            log.info("[MOCK MAIL] Recorded '{}' for {} recipient(s)", subject, recipients.size());
        } catch (IOException e) {
            throw new IllegalStateException("Failed reading mock email attachment", e);
        }
    }

    public List<SentEmail> getSentEmails() {
        return List.copyOf(sent);
    }

    public void clear() {
        sent.clear();
    }
}
