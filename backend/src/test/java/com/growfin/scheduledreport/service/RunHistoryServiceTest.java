package com.growfin.scheduledreport.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growfin.scheduledreport.entity.DeliveryType;
import com.growfin.scheduledreport.entity.ReportRun;
import com.growfin.scheduledreport.entity.ReportType;
import com.growfin.scheduledreport.entity.RunStatus;
import com.growfin.scheduledreport.entity.RunTrigger;
import com.growfin.scheduledreport.exception.ConflictException;
import com.growfin.scheduledreport.exception.ResourceNotFoundException;
import com.growfin.scheduledreport.integration.ReportStorageProvider;
import com.growfin.scheduledreport.repository.ReportRunRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RunHistoryServiceTest {

    @Mock ReportRunRepository runRepository;
    @Mock ReportStorageProvider storageProvider;

    private RunHistoryService service;

    @BeforeEach
    void setUp() {
        ScheduleCalculator calc = new ScheduleCalculator();
        ReportMapper mapper = new ReportMapper(new ObjectMapper(), calc, new ReportValidationService(calc));
        service = new RunHistoryService(runRepository, mapper, storageProvider);
    }

    @Test
    void opensDownloadForDoneRunAndRejectsQueuedOrMissing() {
        ReportRun done = new ReportRun();
        done.setId(5L);
        done.setReportId(1L);
        done.setReportNameSnapshot("Weekly Sales!");
        done.setReportTypeSnapshot(ReportType.SALES_BY_REGION);
        done.setTrigger(RunTrigger.MANUAL);
        done.setStatus(RunStatus.DONE);
        done.setFileKey("reports/1/run-5.csv");
        done.setDeliverySnapshot(DeliveryType.STORE);
        done.setTimezoneSnapshot("UTC");

        when(runRepository.findById(5L)).thenReturn(Optional.of(done));
        when(storageProvider.exists("reports/1/run-5.csv")).thenReturn(true);
        when(storageProvider.load("reports/1/run-5.csv"))
                .thenReturn(new ByteArrayInputStream("region,order_count,total_amount\n".getBytes(StandardCharsets.UTF_8)));

        var artifact = service.openDownload(5L);
        assertThat(artifact.filename()).isEqualTo("weekly-sales-run-5.csv");

        ReportRun queued = new ReportRun();
        queued.setId(6L);
        queued.setStatus(RunStatus.QUEUED);
        when(runRepository.findById(6L)).thenReturn(Optional.of(queued));
        assertThatThrownBy(() -> service.openDownload(6L)).isInstanceOf(ConflictException.class);

        when(runRepository.findById(7L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.openDownload(7L)).isInstanceOf(ResourceNotFoundException.class);

        when(runRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(done)));
        assertThat(service.listRuns(1L, RunTrigger.MANUAL, RunStatus.DONE, null, null, 0, 20).content()).hasSize(1);
    }
}
