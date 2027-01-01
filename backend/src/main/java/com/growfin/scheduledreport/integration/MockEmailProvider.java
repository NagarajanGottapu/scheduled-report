package com.growfin.scheduledreport.integration;

import com.growfin.scheduledreport.dto.SentEmailDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

@Component
@ConditionalOnProperty(name = "app.mail.provider", havingValue = "mock")
public class MockEmailProvider implements EmailProvider {

    private static final Logger log = LoggerFactory.getLogger(MockEmailProvider.class);

    public record SentEmail(
            Long id,
            List<String> recipients,
            String subject,
            String htmlBody,
            String filename,
            String contentType,
            byte[] attachment,
            Instant sentAt
    ) {
        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SentEmail other)) return false;
            return Objects.equals(id, other.id)
                    && Objects.equals(recipients, other.recipients)
                    && Objects.equals(subject, other.subject)
                    && Objects.equals(htmlBody, other.htmlBody)
                    && Objects.equals(filename, other.filename)
                    && Objects.equals(contentType, other.contentType)
                    && Arrays.equals(attachment, other.attachment)
                    && Objects.equals(sentAt, other.sentAt);
        }

        @Override
        public int hashCode() {
            int result = Objects.hash(id, recipients, subject, htmlBody, filename, contentType, sentAt);
            return 31 * result + Arrays.hashCode(attachment);
        }

        @Override
        public String toString() {
            return "SentEmail[id=" + id
                    + ", recipients=" + recipients
                    + ", subject=" + subject
                    + ", filename=" + filename
                    + ", contentType=" + contentType
                    + ", attachmentBytes=" + (attachment == null ? 0 : attachment.length)
                    + ", sentAt=" + sentAt + "]";
        }
    }

    private final AtomicLong seq = new AtomicLong(1);
    private final List<SentEmail> sent = new CopyOnWriteArrayList<>();

    @Override
    public void sendReportEmail(
            List<String> recipients,
            String subject,
            String htmlBody,
            String attachmentFilename,
            String contentType,
            InputStream attachmentStream
    ) {
        try {
            byte[] bytes = attachmentStream.readAllBytes();
            long id = seq.getAndIncrement();
            sent.add(new SentEmail(
                    id,
                    List.copyOf(recipients),
                    subject,
                    htmlBody,
                    attachmentFilename,
                    contentType == null ? "text/csv; charset=UTF-8" : contentType,
                    bytes,
                    Instant.now()
            ));
            log.info("[LOCAL INBOX] Stored email #{} '{}' ({}) for {} recipient(s)", id, subject, attachmentFilename, recipients.size());
        } catch (IOException e) {
            throw new IllegalStateException("Failed reading mock email attachment", e);
        }
    }

    public List<SentEmail> getSentEmails() {
        return List.copyOf(sent);
    }

    public List<SentEmailDto> listNewestFirst() {
        return sent.stream()
                .sorted(Comparator.comparing(SentEmail::id).reversed())
                .map(e -> new SentEmailDto(
                        e.id(),
                        e.recipients(),
                        e.subject(),
                        e.htmlBody(),
                        e.filename(),
                        e.contentType(),
                        e.attachment().length,
                        e.sentAt()
                ))
                .toList();
    }

    public Optional<SentEmail> findById(Long id) {
        return sent.stream().filter(e -> e.id().equals(id)).findFirst();
    }

    public void clear() {
        sent.clear();
    }
}
