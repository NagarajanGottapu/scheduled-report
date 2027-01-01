package com.growfin.scheduledreport.integration;

import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.exception.DeliveryException;
import io.minio.*;
import io.minio.errors.ErrorResponseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.io.InputStream;

@Component
@Primary
@ConditionalOnProperty(name = "app.storage.provider", havingValue = "minio", matchIfMissing = true)
public class MinioReportStorageProvider implements ReportStorageProvider {

    private static final Logger log = LoggerFactory.getLogger(MinioReportStorageProvider.class);

    private final MinioClient minioClient;
    private final String bucket;
    private final long partSizeBytes;
    private volatile boolean bucketEnsured = false;

    public MinioReportStorageProvider(AppProperties appProperties) {
        AppProperties.Storage.Minio cfg = appProperties.storage().minio();
        this.minioClient = MinioClient.builder()
                .endpoint(cfg.endpoint())
                .credentials(cfg.accessKey(), cfg.secretKey())
                .build();
        this.bucket = cfg.bucket();
        this.partSizeBytes = Math.max(5L * 1024 * 1024, cfg.partSizeBytes());
    }

    private void ensureBucket() {
        if (bucketEnsured) {
            return;
        }
        synchronized (this) {
            if (bucketEnsured) {
                return;
            }
            try {
                boolean exists = minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
                if (!exists) {
                    minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
                    log.info("Created MinIO bucket '{}'", bucket);
                }
                bucketEnsured = true;
            } catch (Exception ex) {
                throw new DeliveryException("MinIO bucket initialization failed: " + ex.getMessage(), ex);
            }
        }
    }

    @Override
    public String store(String fileKey, InputStream content, long sizeBytes, String contentType) {
        ensureBucket();
        try {
            long objectSize = sizeBytes >= 0 ? sizeBytes : -1;
            long partSize = objectSize == -1 ? partSizeBytes : Math.max(-1, partSizeBytes);
            PutObjectArgs args = PutObjectArgs.builder()
                    .bucket(bucket)
                    .object(fileKey)
                    .stream(content, objectSize, objectSize >= 0 ? -1 : partSize)
                    .contentType(contentType)
                    .build();
            minioClient.putObject(args);
            log.info("Stored report artifact '{}' in MinIO bucket '{}'", fileKey, bucket);
            return fileKey;
        } catch (Exception ex) {
            throw new DeliveryException("MinIO upload failed: " + ex.getMessage(), ex);
        }
    }

    @Override
    public InputStream load(String fileKey) {
        ensureBucket();
        try {
            return minioClient.getObject(GetObjectArgs.builder().bucket(bucket).object(fileKey).build());
        } catch (Exception ex) {
            throw new DeliveryException("MinIO download failed for " + fileKey, ex);
        }
    }

    @Override
    public boolean exists(String fileKey) {
        ensureBucket();
        try {
            minioClient.statObject(StatObjectArgs.builder().bucket(bucket).object(fileKey).build());
            return true;
        } catch (ErrorResponseException ex) {
            if ("NoSuchKey".equalsIgnoreCase(ex.errorResponse().code())) {
                return false;
            }
            throw new DeliveryException("MinIO stat failed: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            throw new DeliveryException("MinIO stat failed: " + ex.getMessage(), ex);
        }
    }
}
