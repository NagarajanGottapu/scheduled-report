package com.growfin.scheduledreport.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.exception.DeliveryException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HTTPS email delivery adapter for Brevo (https://api.brevo.com/v3/smtp/email).
 * Uses port 443, so it works on cloud hosts such as Render Free Tier that block outbound SMTP (25/465/587).
 */
@Component
@ConditionalOnProperty(name = "app.mail.provider", havingValue = "brevo")
public class BrevoEmailProvider implements EmailProvider {

    private static final Logger log = LoggerFactory.getLogger(BrevoEmailProvider.class);
    private static final String DEFAULT_ENDPOINT = "https://api.brevo.com/v3/smtp/email";

    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String apiKey;
    private final String endpoint;

    @Autowired
    public BrevoEmailProvider(
            AppProperties appProperties,
            ObjectMapper objectMapper,
            @Value("${BREVO_API_KEY:${app.mail.brevo.api-key:}}") String apiKey,
            @Value("${app.mail.brevo.endpoint:" + DEFAULT_ENDPOINT + "}") String endpoint
    ) {
        this(
                appProperties,
                objectMapper,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(),
                apiKey,
                endpoint
        );
    }

    BrevoEmailProvider(
            AppProperties appProperties,
            ObjectMapper objectMapper,
            HttpClient httpClient,
            String apiKey,
            String endpoint
    ) {
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.endpoint = (endpoint == null || endpoint.isBlank()) ? DEFAULT_ENDPOINT : endpoint.trim();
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
        if (apiKey.isBlank()) {
            throw new DeliveryException("Brevo API key is not configured (set BREVO_API_KEY)");
        }
        String from = appProperties.mail().from();
        if (from == null || from.isBlank()) {
            throw new DeliveryException("Sender address is not configured (set MAIL_FROM)");
        }

        try {
            byte[] attachmentBytes = attachmentStream.readAllBytes();
            String encodedAttachment = Base64.getEncoder().encodeToString(attachmentBytes);

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("sender", Map.of("email", from.trim()));
            payload.put("to", recipients.stream().map(email -> Map.of("email", email.trim())).toList());
            payload.put("subject", subject);
            payload.put("htmlContent", htmlBody);
            payload.put("attachment", List.of(Map.of(
                    "name", attachmentFilename,
                    "content", encodedAttachment
            )));

            String json = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(20))
                    .header("api-key", apiKey)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new DeliveryException(
                        "Brevo delivery failed (HTTP " + response.statusCode() + "): " + response.body()
                );
            }
            log.info("Sent report email '{}' ({}) via Brevo to {} recipient(s)", subject, attachmentFilename, recipients.size());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new DeliveryException("Brevo delivery interrupted: " + ex.getMessage(), ex);
        } catch (DeliveryException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new DeliveryException("Brevo delivery failed: " + ex.getMessage(), ex);
        }
    }
}
