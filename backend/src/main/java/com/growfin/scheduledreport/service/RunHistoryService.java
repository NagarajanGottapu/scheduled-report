package com.growfin.scheduledreport.service;

import com.growfin.scheduledreport.dto.PagedResponse;
import com.growfin.scheduledreport.dto.ReportRunResponse;
import com.growfin.scheduledreport.entity.ReportFormat;
import com.growfin.scheduledreport.entity.ReportRun;
import com.growfin.scheduledreport.entity.RunStatus;
import com.growfin.scheduledreport.entity.RunTrigger;
import com.growfin.scheduledreport.exception.ConflictException;
import com.growfin.scheduledreport.exception.ResourceNotFoundException;
import com.growfin.scheduledreport.integration.ReportStorageProvider;
import com.growfin.scheduledreport.repository.ReportRunRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class RunHistoryService {

    public record DownloadArtifact(String filename, String contentType, InputStream stream) {}

    private final ReportRunRepository runRepository;
    private final ReportMapper mapper;
    private final ReportStorageProvider storageProvider;

    public RunHistoryService(
            ReportRunRepository runRepository,
            ReportMapper mapper,
            ReportStorageProvider storageProvider
    ) {
        this.runRepository = runRepository;
        this.mapper = mapper;
        this.storageProvider = storageProvider;
    }

    @Transactional(readOnly = true)
    public PagedResponse<ReportRunResponse> listRuns(
            Long reportId,
            RunTrigger trigger,
            RunStatus status,
            Instant from,
            Instant to,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));

        Specification<ReportRun> spec = (root, query, cb) -> { //it uses a Spring Data JPA Specification<ReportRun> to build the WHERE clause dynamically:
            List<Predicate> predicates = new ArrayList<>();
            if (reportId != null) {
                predicates.add(cb.equal(root.get("reportId"), reportId));
            }
            if (trigger != null) {
                predicates.add(cb.equal(root.get("trigger"), trigger));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        PageRequest pageable = PageRequest.of(
                safePage,
                safeSize,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))
        );

        Page<ReportRun> result = runRepository.findAll(spec, pageable);
        List<ReportRunResponse> content = result.getContent().stream().map(mapper::toRunResponse).toList();

        return new PagedResponse<>(
                content,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                result.isFirst(),
                result.isLast()
        );
    }

    @Transactional(readOnly = true)
    public ReportRunResponse getRun(Long runId) {
        ReportRun run = runRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("Run not found with id: " + runId));
        return mapper.toRunResponse(run);
    }

    @Transactional(readOnly = true)
    public DownloadArtifact openDownload(Long runId) {
        ReportRun run = runRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("Run not found with id: " + runId));
        if (run.getStatus() != RunStatus.DONE || run.getFileKey() == null || run.getFileKey().isBlank()) {
            throw new ConflictException("Report output is not available for run " + runId + " (status: " + run.getStatus() + ")");
        }
        if (!storageProvider.exists(run.getFileKey())) {
            throw new ResourceNotFoundException("Stored file missing for run " + runId);
        }
        ReportFormat format = run.getFormatSnapshot() == null ? ReportFormat.CSV : run.getFormatSnapshot();
        String safeName = run.getReportNameSnapshot()
                .toLowerCase()
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(?:^-)|(?:-$)", "");
        if (safeName.isEmpty()) {
            safeName = "report";
        }
        String filename = safeName + "-run-" + run.getId() + format.getExtension();
        return new DownloadArtifact(filename, format.getContentType(), storageProvider.load(run.getFileKey()));
        //It calls load(...) to open a stream to the saved report file so the controller can send it back to the user's browser as a download.
    }
}
