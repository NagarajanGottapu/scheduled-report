package com.growfin.scheduledreport.service;

import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.dto.PagedResponse;
import com.growfin.scheduledreport.dto.ReportRunResponse;
import com.growfin.scheduledreport.entity.ReportRun;
import com.growfin.scheduledreport.entity.RunStatus;
import com.growfin.scheduledreport.exception.ConflictException;
import com.growfin.scheduledreport.exception.ResourceNotFoundException;
import com.growfin.scheduledreport.messaging.ReportJobPublisher;
import com.growfin.scheduledreport.messaging.ReportRunMessage;
import com.growfin.scheduledreport.repository.ReportRunRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class DlqService {

    private final ReportRunRepository runRepository;
    private final ReportMapper mapper;
    private final ReportJobPublisher jobPublisher;
    private final ReportMetrics metrics;
    private final AppProperties appProperties;

    public DlqService(
            ReportRunRepository runRepository,
            ReportMapper mapper,
            ReportJobPublisher jobPublisher,
            ReportMetrics metrics,
            AppProperties appProperties
    ) {
        this.runRepository = runRepository;
        this.mapper = mapper;
        this.jobPublisher = jobPublisher;
        this.metrics = metrics;
        this.appProperties = appProperties;
    }

    @Transactional(readOnly = true)
    public PagedResponse<ReportRunResponse> listDlqRuns(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        Page<ReportRun> result = runRepository.findByInDlqTrueOrderByCreatedAtDescIdDesc(PageRequest.of(safePage, safeSize));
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

    /**
     * Replays a failed/DLQ run by preserving the original failed record for audit,
     * clearing its in_dlq flag, and enqueueing a linked new run using the original immutable snapshot.
     */
    @Transactional
    public ReportRunResponse replay(Long failedRunId) {
        ReportRun original = runRepository.findById(failedRunId)
                .orElseThrow(() -> new ResourceNotFoundException("Run not found with id: " + failedRunId));

        if (!original.isInDlq() && original.getStatus() != RunStatus.FAILED) {
            throw new ConflictException("Only FAILED or DLQ runs can be replayed (run " + failedRunId + " is " + original.getStatus() + ")");
        }

        original.setInDlq(false);
        runRepository.save(original);

        ReportRun replayRun = new ReportRun();
        replayRun.setReportId(original.getReportId());
        replayRun.setTrigger(original.getTrigger());
        replayRun.setScheduledFor(null);
        replayRun.setStatus(RunStatus.QUEUED);
        replayRun.setAttemptCount(0);
        replayRun.setMaxAttempts(appProperties.runs().maxAttempts());
        replayRun.setParamsSnapshot(original.getParamsSnapshot());
        replayRun.setTemplateVersion(original.getTemplateVersion());
        replayRun.setReportTypeSnapshot(original.getReportTypeSnapshot());
        replayRun.setReportNameSnapshot(original.getReportNameSnapshot());
        replayRun.setDeliverySnapshot(original.getDeliverySnapshot());
        replayRun.setFormatSnapshot(original.getFormatSnapshot());
        replayRun.setRecipientsSnapshot(original.getRecipientsSnapshot());
        replayRun.setTimezoneSnapshot(original.getTimezoneSnapshot());
        replayRun.setInDlq(false);
        replayRun.setReplayedFromRunId(original.getId());

        ReportRun saved = runRepository.save(replayRun);
        jobPublisher.publish(new ReportRunMessage(saved.getId(), saved.getReportId(), 0));
        metrics.recordTriggered();
        return mapper.toRunResponse(saved);
    }
}
