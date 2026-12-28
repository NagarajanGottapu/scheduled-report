package com.growfin.scheduledreport.integration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(name = "app.storage.provider", havingValue = "memory")
public class InMemoryReportStorageProvider implements ReportStorageProvider {

    private final Map<String, byte[]> files = new ConcurrentHashMap<>();

    @Override
    public String store(String fileKey, InputStream content, long sizeBytes, String contentType) {
        try {
            files.put(fileKey, content.readAllBytes());
            return fileKey;
        } catch (IOException ex) {
            throw new IllegalStateException("In-memory storage failed", ex);
        }
    }

    @Override
    public InputStream load(String fileKey) {
        byte[] data = files.get(fileKey);
        if (data == null) {
            throw new IllegalArgumentException("Missing key: " + fileKey);
        }
        return new ByteArrayInputStream(data);
    }

    @Override
    public boolean exists(String fileKey) {
        return files.containsKey(fileKey);
    }

    public byte[] getBytes(String fileKey) {
        return files.get(fileKey);
    }

    public void clear() {
        files.clear();
    }
}
