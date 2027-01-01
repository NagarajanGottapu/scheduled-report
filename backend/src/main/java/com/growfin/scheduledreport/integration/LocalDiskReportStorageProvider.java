package com.growfin.scheduledreport.integration;

import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.exception.DeliveryException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

@Component
@ConditionalOnProperty(name = "app.storage.provider", havingValue = "local")
public class LocalDiskReportStorageProvider implements ReportStorageProvider {

    private final Path baseDir;

    public LocalDiskReportStorageProvider(AppProperties appProperties) {
        this.baseDir = Path.of(appProperties.storage().localDir()).toAbsolutePath().normalize();
    }

    @Override
    public String store(String fileKey, InputStream content, long sizeBytes, String contentType) {
        try {
            Path target = resolveSafe(fileKey);
            Files.createDirectories(target.getParent());
            Files.copy(content, target, StandardCopyOption.REPLACE_EXISTING);
            return fileKey;
        } catch (IOException ex) {
            throw new DeliveryException("Local storage write failed: " + ex.getMessage(), ex);
        }
    }

    @Override
    public InputStream load(String fileKey) {
        try {
            return Files.newInputStream(resolveSafe(fileKey));
        } catch (IOException ex) {
            throw new DeliveryException("Local storage read failed for " + fileKey, ex);
        }
    }

    @Override
    public boolean exists(String fileKey) {
        return Files.exists(resolveSafe(fileKey));
    }

    private Path resolveSafe(String fileKey) {
        Path resolved = baseDir.resolve(fileKey).normalize();
        if (!resolved.startsWith(baseDir)) {
            throw new DeliveryException("Invalid storage key path");
        }
        return resolved;
    }
}
