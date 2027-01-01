package com.growfin.scheduledreport.integration;

import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.exception.DeliveryException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Component
@Primary
@ConditionalOnProperty(name = "app.mail.provider", havingValue = "smtp", matchIfMissing = true)
public class MailpitEmailProvider implements EmailProvider {

    private static final Logger log = LoggerFactory.getLogger(MailpitEmailProvider.class);

    private final JavaMailSender mailSender;
    private final AppProperties appProperties;

    public MailpitEmailProvider(JavaMailSender mailSender, AppProperties appProperties) {
        this.mailSender = mailSender;
        this.appProperties = appProperties;
    }

    @Override
    public void sendReportEmail(
            List<String> recipients,
            String subject,
            String htmlBody,
            String attachmentFilename,
            String contentType,
            InputStream attachmentStream
    ) {
        if (recipients == null || recipients.isEmpty()) {
            throw new DeliveryException("Email delivery requested without recipients");
        }
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(appProperties.mail().from());
            helper.setTo(recipients.toArray(String[]::new));
            helper.setSubject(subject);
            helper.setText(htmlBody, true);

            byte[] bytes = attachmentStream.readAllBytes();
            String mime = (contentType == null || contentType.isBlank()) ? "application/octet-stream" : contentType.split(";")[0].trim();
            helper.addAttachment(attachmentFilename, new ByteArrayResource(bytes), mime);

            mailSender.send(message);
            log.info("Sent report email '{}' ({}) to {} recipient(s)", subject, attachmentFilename, recipients.size());
        } catch (Exception ex) {
            throw new DeliveryException("SMTP delivery failed: " + ex.getMessage(), ex);
        }
    }
}
