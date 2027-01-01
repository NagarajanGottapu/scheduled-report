package com.growfin.scheduledreport.repository;

import com.growfin.scheduledreport.entity.ReportRun;
import com.growfin.scheduledreport.entity.RunStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReportRunRepository extends JpaRepository<ReportRun, Long>, JpaSpecificationExecutor<ReportRun> {

    Optional<ReportRun> findFirstByReportIdOrderByCreatedAtDescIdDesc(Long reportId);

    @Query(value = """
            SELECT r.* FROM report_run r
            INNER JOIN (
                SELECT report_id, MAX(id) AS max_id
                FROM report_run
                WHERE report_id IN (:reportIds)
                GROUP BY report_id
            ) latest ON r.id = latest.max_id
            """, nativeQuery = true)
    List<ReportRun> findLatestRunsByReportIds(@Param("reportIds") Collection<Long> reportIds);

    Page<ReportRun> findByInDlqTrueOrderByCreatedAtDescIdDesc(Pageable pageable);

    Page<ReportRun> findByDeliverySnapshotAndEmailSentAtIsNotNullOrderByEmailSentAtDescIdDesc(
            com.growfin.scheduledreport.entity.DeliveryType deliverySnapshot,
            Pageable pageable
    );

    boolean existsByReportIdAndScheduledForAndTrigger(
            Long reportId,
            Instant scheduledFor,
            com.growfin.scheduledreport.entity.RunTrigger trigger
    );

    @Modifying
    @Query("""
            UPDATE ReportRun r
               SET r.status = :runningStatus,
                   r.startedAt = COALESCE(r.startedAt, :now),
                   r.updatedAt = :now
             WHERE r.id = :runId
               AND r.status = :queuedStatus
            """)
    int claimRun(
            @Param("runId") Long runId,
            @Param("queuedStatus") RunStatus queuedStatus,
            @Param("runningStatus") RunStatus runningStatus,
            @Param("now") Instant now
    );

    long countByStatus(RunStatus status);

    long countByInDlqTrue();
}
