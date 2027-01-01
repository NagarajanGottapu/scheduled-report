package com.growfin.scheduledreport.repository;

import com.growfin.scheduledreport.entity.ReportDefinition;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface ReportDefinitionRepository extends JpaRepository<ReportDefinition, Long> {

    Page<ReportDefinition> findAllByOrderByCreatedAtDescIdDesc(Pageable pageable);

    /**
     * Multi-instance safe claim query using PostgreSQL row locking with SKIP LOCKED.
     * Two replicas polling at the same millisecond receive disjoint sets of due reports.
     */
    @Query(value = """
            SELECT * FROM report_definition
            WHERE active = TRUE AND next_run_at <= :now
            ORDER BY next_run_at ASC
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<ReportDefinition> lockDueReports(@Param("now") Instant now, @Param("batchSize") int batchSize);
}
