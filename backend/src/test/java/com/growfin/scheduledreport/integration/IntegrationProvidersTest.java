package com.growfin.scheduledreport.integration;

import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.exception.DeliveryException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class IntegrationProvidersTest {

    private AppProperties props(Path localDir) {
        return new AppProperties(
                new AppProperties.Jwt("test-secret-key-must-be-at-least-32-chars", 30),
                new AppProperties.Cors(List.of("*")),
                new AppProperties.Scheduler(false, 10000, 10),
                new AppProperties.Outbox(false, 1000, 10),
                new AppProperties.Runs(3, 1000),
                new AppProperties.Mail("smtp", "reports@example.com"),
                new AppProperties.Storage("local", localDir.toString(),
                        new AppProperties.Storage.Minio("http://localhost:9000", "key", "secret", "bucket", 5242880)),
                new AppProperties.Seed(false, "", "", "")
        );
    }

    @Test
    void mockEmailProviderRecordsListsFindsAndClears(@TempDir Path tmp) {
        MockEmailProvider provider = new MockEmailProvider();
        provider.sendReportEmail(
                List.of("a@example.com"),
                "Subject 1",
                "<h1>Hi</h1>",
                "r1.csv",
                new ByteArrayInputStream("col\nval\n".getBytes(StandardCharsets.UTF_8))
        );
        provider.sendReportEmail(
                List.of("b@example.com"),
                "Subject 2",
                "<h1>Hi 2</h1>",
                "r2.svg",
                "image/svg+xml; charset=UTF-8",
                new ByteArrayInputStream("<svg/>".getBytes(StandardCharsets.UTF_8))
        );
        provider.sendReportEmail(
                List.of("c@example.com"),
                "Subject 3",
                "<p>Null ct</p>",
                "r3.csv",
                null,
                new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8))
        );

        assertThat(provider.getSentEmails()).hasSize(3);
        var list = provider.listNewestFirst();
        assertThat(list).hasSize(3);
        assertThat(list.getFirst().subject()).isEqualTo("Subject 3");
        assertThat(provider.findById(list.getFirst().id())).isPresent();
        assertThat(provider.findById(999L)).isEmpty();

        InputStream failingStream = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("boom");
            }
        };
        assertThatThrownBy(() -> provider.sendReportEmail(
                List.of("x@example.com"), "s", "b", "f", "text/plain", failingStream))
                .isInstanceOf(IllegalStateException.class);

        provider.clear();
        assertThat(provider.getSentEmails()).isEmpty();
    }

    @Test
    void mailpitEmailProviderSendsAndHandlesErrors(@TempDir Path tmp) {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        MailpitEmailProvider provider = new MailpitEmailProvider(mailSender, props(tmp));

        assertThatThrownBy(() -> provider.sendReportEmail(List.of(), "s", "b", "f", "text/csv",
                new ByteArrayInputStream(new byte[0])))
                .isInstanceOf(DeliveryException.class);
        assertThatThrownBy(() -> provider.sendReportEmail(null, "s", "b", "f", "text/csv",
                new ByteArrayInputStream(new byte[0])))
                .isInstanceOf(DeliveryException.class);

        MimeMessage mime = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mime);
        provider.sendReportEmail(
                List.of("lead@example.com"),
                "Weekly",
                "<p>Summary</p>",
                "report.csv",
                "text/csv; charset=UTF-8",
                new ByteArrayInputStream("a,b\n1,2\n".getBytes(StandardCharsets.UTF_8))
        );
        verify(mailSender).send(mime);

        provider.sendReportEmail(
                List.of("lead@example.com"),
                "DefaultMime",
                "<p>Summary</p>",
                "report.bin",
                null,
                new ByteArrayInputStream(new byte[]{1, 2})
        );
        verify(mailSender, times(2)).send(any(MimeMessage.class));

        doThrow(new MailSendException("SMTP down")).when(mailSender).send(any(MimeMessage.class));
        assertThatThrownBy(() -> provider.sendReportEmail(
                List.of("lead@example.com"), "s", "<p>b</p>", "f.csv", "text/csv",
                new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(DeliveryException.class)
                .hasMessageContaining("SMTP delivery failed");
    }

    @Test
    void localDiskStorageStoresLoadsExistsAndBlocksTraversal(@TempDir Path tmp) throws Exception {
        LocalDiskReportStorageProvider storage = new LocalDiskReportStorageProvider(props(tmp));
        String key = "reports/1/run-1.csv";

        assertThat(storage.exists(key)).isFalse();
        storage.store(key, new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)), 5, "text/csv");
        assertThat(storage.exists(key)).isTrue();
        try (InputStream in = storage.load(key)) {
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("hello");
        }

        assertThatThrownBy(() -> storage.exists("../escape.csv"))
                .isInstanceOf(DeliveryException.class);
        assertThatThrownBy(() -> storage.load("reports/1/missing.csv"))
                .isInstanceOf(DeliveryException.class);
    }

    @Test
    void inMemoryStorageStoresLoadsExistsGetsAndClears() throws Exception {
        InMemoryReportStorageProvider storage = new InMemoryReportStorageProvider();
        assertThat(storage.exists("k1")).isFalse();
        storage.store("k1", new ByteArrayInputStream("data".getBytes(StandardCharsets.UTF_8)), 4, "text/csv");
        assertThat(storage.exists("k1")).isTrue();
        assertThat(new String(storage.getBytes("k1"), StandardCharsets.UTF_8)).isEqualTo("data");
        try (InputStream in = storage.load("k1")) {
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("data");
        }
        assertThatThrownBy(() -> storage.load("missing"))
                .isInstanceOf(IllegalArgumentException.class);

        InputStream failing = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("read fail");
            }
        };
        assertThatThrownBy(() -> storage.store("k2", failing, -1, "text/csv"))
                .isInstanceOf(IllegalStateException.class);

        storage.clear();
        assertThat(storage.exists("k1")).isFalse();
    }
}
