package com.growfin.scheduledreport.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.exception.DeliveryException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BrevoEmailProviderTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private AppProperties props(String from) {
        return new AppProperties(
                new AppProperties.Jwt("test-secret-key-must-be-at-least-32-chars", 30),
                new AppProperties.Cors(List.of("*")),
                new AppProperties.Scheduler(false, 10000, 10),
                new AppProperties.Outbox(false, 1000, 10),
                new AppProperties.Runs(3, 1000),
                new AppProperties.Mail("brevo", from),
                new AppProperties.Storage("local", "./tmp",
                        new AppProperties.Storage.Minio("http://localhost:9000", "key", "secret", "bucket", 5242880)),
                new AppProperties.Seed(false, "", "", "")
        );
    }

    @Test
    void sendsJsonPayloadWithApiKeyAndBase64Attachment() throws IOException {
        AtomicReference<String> receivedApiKey = new AtomicReference<>();
        AtomicReference<String> receivedBody = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v3/smtp/email", exchange -> {
            receivedApiKey.set(exchange.getRequestHeaders().getFirst("api-key"));
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] resp = "{\"messageId\":\"<msg-1>\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(201, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();

        try {
            String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/v3/smtp/email";
            BrevoEmailProvider provider = new BrevoEmailProvider(
                    props("sender@example.com"),
                    objectMapper,
                    "xkeysib-test-key",
                    endpoint
            );

            byte[] csv = "region,total\nAPAC,100\n".getBytes(StandardCharsets.UTF_8);
            provider.sendReportEmail(
                    List.of("one@example.com", "two@example.com"),
                    "Daily Report",
                    "<h1>Report Ready</h1>",
                    "report.csv",
                    "text/csv",
                    new ByteArrayInputStream(csv)
            );

            assertThat(receivedApiKey.get()).isEqualTo("xkeysib-test-key");
            JsonNode json = objectMapper.readTree(receivedBody.get());
            assertThat(json.path("sender").path("email").asText()).isEqualTo("sender@example.com");
            assertThat(json.path("to")).hasSize(2);
            assertThat(json.path("to").get(0).path("email").asText()).isEqualTo("one@example.com");
            assertThat(json.path("subject").asText()).isEqualTo("Daily Report");
            assertThat(json.path("htmlContent").asText()).isEqualTo("<h1>Report Ready</h1>");
            assertThat(json.path("attachment").get(0).path("name").asText()).isEqualTo("report.csv");
            assertThat(json.path("attachment").get(0).path("content").asText())
                    .isEqualTo(Base64.getEncoder().encodeToString(csv));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void throwsDeliveryExceptionOnNon2xxResponse() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v3/smtp/email", exchange -> {
            byte[] resp = "{\"message\":\"unauthorized\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(401, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();

        try {
            String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/v3/smtp/email";
            BrevoEmailProvider provider = new BrevoEmailProvider(
                    props("sender@example.com"),
                    objectMapper,
                    "bad-key",
                    endpoint
            );

            assertThatThrownBy(() -> provider.sendReportEmail(
                    List.of("one@example.com"),
                    "Subject",
                    "<p>Body</p>",
                    "report.csv",
                    "text/csv",
                    new ByteArrayInputStream("a,b".getBytes(StandardCharsets.UTF_8))
            ))
                    .isInstanceOf(DeliveryException.class)
                    .hasMessageContaining("HTTP 401");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void validatesRecipientsApiKeyAndSender() {
        BrevoEmailProvider noKey = new BrevoEmailProvider(props("sender@example.com"), objectMapper, "   ", "");
        BrevoEmailProvider noSender = new BrevoEmailProvider(props(" "), objectMapper, "key", "");

        assertThatThrownBy(() -> noKey.sendReportEmail(
                List.of(),
                "Subj",
                "<p>x</p>",
                "r.csv",
                "text/csv",
                new ByteArrayInputStream(new byte[0])
        )).isInstanceOf(DeliveryException.class).hasMessageContaining("recipients");

        assertThatThrownBy(() -> noKey.sendReportEmail(
                List.of("a@example.com"),
                "Subj",
                "<p>x</p>",
                "r.csv",
                "text/csv",
                new ByteArrayInputStream(new byte[0])
        )).isInstanceOf(DeliveryException.class).hasMessageContaining("BREVO_API_KEY");

        assertThatThrownBy(() -> noSender.sendReportEmail(
                List.of("a@example.com"),
                "Subj",
                "<p>x</p>",
                "r.csv",
                "text/csv",
                new ByteArrayInputStream(new byte[0])
        )).isInstanceOf(DeliveryException.class).hasMessageContaining("MAIL_FROM");
    }
}
