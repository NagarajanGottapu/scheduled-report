package com.growfin.scheduledreport.integration;

import java.io.InputStream;

public interface ReportStorageProvider {
    /**
     * Streams a report artifact to durable storage using bounded memory (e.g. multipart upload).
     *
     * @param fileKey     Logical object key (e.g. reports/12/run-501.csv)
     * @param content     Input stream of bytes
     * @param sizeBytes   Total size if known, or -1 if unknown
     * @param contentType MIME content type
     * @return Canonical stored file key
     */
    String store(String fileKey, InputStream content, long sizeBytes, String contentType);

    InputStream load(String fileKey);

    boolean exists(String fileKey);
}
