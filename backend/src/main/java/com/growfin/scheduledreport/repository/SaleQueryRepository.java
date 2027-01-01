package com.growfin.scheduledreport.repository;

import com.growfin.scheduledreport.dto.ReportParamsDto;
import com.growfin.scheduledreport.entity.ReportType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

@Repository
public class SaleQueryRepository {

    public record ReportRow(String dimension, long orderCount, BigDecimal totalAmount) {}

    private final JdbcTemplate jdbcTemplate;

    public SaleQueryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Streams aggregated report rows with bounded JDBC fetch size so memory stays flat
     * even over large datasets (200k+ sales).
     */
    public long streamReportRows(
            ReportType type,
            ReportParamsDto params,
            Instant referenceTime,
            int fetchSize,
            Consumer<ReportRow> rowConsumer
    ) {
        Instant since = referenceTime.minus(params.effectiveLastDays(), ChronoUnit.DAYS);
        String regionFilter = (params.region() == null || params.region().isBlank()) ? null : params.region().trim();

        QuerySpec spec = buildQuery(type, since, regionFilter, params.effectiveLimit());
        final long[] count = {0};

        jdbcTemplate.query(con -> {
            PreparedStatement ps = con.prepareStatement(
                    spec.sql(),
                    ResultSet.TYPE_FORWARD_ONLY,
                    ResultSet.CONCUR_READ_ONLY
            );
            ps.setFetchSize(Math.max(100, fetchSize));
            for (int i = 0; i < spec.args().size(); i++) {
                Object arg = spec.args().get(i);
                if (arg instanceof Instant inst) {
                    ps.setTimestamp(i + 1, Timestamp.from(inst));
                } else {
                    ps.setObject(i + 1, arg);
                }
            }
            return ps;
        }, rs -> {
            rowConsumer.accept(mapRow(rs));
            count[0]++;
        });

        return count[0];
    }

    private QuerySpec buildQuery(ReportType type, Instant since, String region, int limit) {
        List<Object> args = new ArrayList<>();
        args.add(since);

        String whereRegion = "";
        if (region != null) {
            whereRegion = " AND region = ? ";
            args.add(region);
        }

        return switch (type) {
            case SALES_BY_REGION -> new QuerySpec("""
                    SELECT region AS dimension, COUNT(*) AS order_count, COALESCE(SUM(amount), 0) AS total_amount
                    FROM sale
                    WHERE sold_at >= ? %s
                    GROUP BY region
                    ORDER BY total_amount DESC
                    """.formatted(whereRegion), args);
            case SALES_BY_PRODUCT -> new QuerySpec("""
                    SELECT product AS dimension, COUNT(*) AS order_count, COALESCE(SUM(amount), 0) AS total_amount
                    FROM sale
                    WHERE sold_at >= ? %s
                    GROUP BY product
                    ORDER BY total_amount DESC
                    """.formatted(whereRegion), args);
            case TOP_CUSTOMERS -> {
                args.add(Math.max(1, Math.min(limit, 1000)));
                yield new QuerySpec("""
                        SELECT customer AS dimension, COUNT(*) AS order_count, COALESCE(SUM(amount), 0) AS total_amount
                        FROM sale
                        WHERE sold_at >= ? %s
                        GROUP BY customer
                        ORDER BY total_amount DESC
                        LIMIT ?
                        """.formatted(whereRegion), args);
            }
        };
    }

    private ReportRow mapRow(ResultSet rs) throws SQLException {
        return new ReportRow(
                rs.getString("dimension"),
                rs.getLong("order_count"),
                rs.getBigDecimal("total_amount")
        );
    }

    private record QuerySpec(String sql, List<Object> args) {}
}
