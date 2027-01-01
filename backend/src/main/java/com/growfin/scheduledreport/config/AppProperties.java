package com.growfin.scheduledreport.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        Jwt jwt,
        Cors cors,
        Scheduler scheduler,
        Outbox outbox,
        Runs runs,
        Mail mail,
        Storage storage,
        Seed seed
) {
    public record Jwt(String secret, long expirationMinutes) {}

    public record Cors(List<String> allowedOrigins) {}

    public record Scheduler(boolean enabled, long pollIntervalMs, int batchSize) {}

    public record Outbox(boolean enabled, long pollIntervalMs, int batchSize) {}

    public record Runs(int maxAttempts, int csvFetchSize) {}

    public record Mail(String provider, String from) {}

    public record Storage(String provider, String localDir, Minio minio) {
        public record Minio(String endpoint, String accessKey, String secretKey, String bucket, long partSizeBytes) {}
    }

    public record Seed(boolean demoUsers, String adminPassword, String managerPassword, String viewerPassword) {}
}
