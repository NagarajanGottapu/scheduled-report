package com.growfin.scheduledreport.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.growfin.scheduledreport.entity.ReportRun;
import com.growfin.scheduledreport.entity.RunStatus;
import com.growfin.scheduledreport.messaging.ReportJobPublisher;
import com.growfin.scheduledreport.repository.ReportRunRepository;
import com.growfin.scheduledreport.service.ReportExecutionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ScheduledReportApiIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired ReportRunRepository runRepository;
    @Autowired ReportExecutionService executionService;

    @MockitoBean ReportJobPublisher jobPublisher;

    private String adminToken;
    private String viewerToken;

    @BeforeEach
    void setUp() throws Exception {
        adminToken = login("admin", "test-admin-password");
        viewerToken = login("viewer", "test-viewer-password");
        jdbcTemplate.execute("DELETE FROM sale");
        jdbcTemplate.update(
                "INSERT INTO sale (region, product, customer, amount, sold_at) VALUES (?, ?, ?, ?, ?)",
                "APAC", "CashFlow Pro", "Acme Corp", new BigDecimal("1250.50"),
                Timestamp.from(Instant.now().minus(1, ChronoUnit.DAYS))
        );
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"%s","password":"%s"}
                                """.formatted(username, password)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("token").asText();
    }

    @Test
    void healthIsPublicAndProtectedEndpointsRequireJwt() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/api/reports"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void fullCrudRunDownloadHistoryAndDlqReplayFlow() throws Exception {
        // Create report
        MvcResult createRes = mockMvc.perform(post("/api/reports")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Weekly sales by region",
                                  "type": "SALES_BY_REGION",
                                  "params": { "lastDays": 7 },
                                  "cadence": "WEEKLY",
                                  "days": ["MON"],
                                  "runTime": "09:00",
                                  "timezone": "Asia/Kolkata",
                                  "delivery": "EMAIL",
                                  "recipients": ["lead@example.com"],
                                  "active": false
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.nextRunAt").exists())
                .andReturn();

        long reportId = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asLong();

        // Next 5 runs
        mockMvc.perform(get("/api/reports/" + reportId + "/next-runs")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));

        // Viewer cannot create/edit (send valid payload so @PreAuthorize triggers 403)
        mockMvc.perform(post("/api/reports")
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Viewer Attempt",
                                  "type": "SALES_BY_REGION",
                                  "params": { "lastDays": 7 },
                                  "cadence": "DAILY",
                                  "runTime": "09:00",
                                  "timezone": "Asia/Kolkata",
                                  "delivery": "STORE",
                                  "active": true
                                }
                                """))
                .andExpect(status().isForbidden());

        // Manual run works even when paused (active=false)
        MvcResult runRes = mockMvc.perform(post("/api/reports/" + reportId + "/run")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.trigger").value("MANUAL"))
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andReturn();

        long runId = objectMapper.readTree(runRes.getResponse().getContentAsString()).get("id").asLong();

        // Execute worker synchronously against the queued run
        executionService.execute(runId);

        // Download CSV output
        MvcResult downloadRes = mockMvc.perform(get("/api/runs/" + runId + "/download")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.containsString("text/csv")))
                .andReturn();
        assertThat(downloadRes.getResponse().getContentAsString())
                .contains("region,order_count,total_amount")
                .contains("APAC,1,1250.50");

        // Filter run history
        mockMvc.perform(get("/api/runs")
                        .param("reportId", String.valueOf(reportId))
                        .param("trigger", "MANUAL")
                        .param("status", "DONE")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(runId));

        // Simulate a dead-lettered run and replay via API
        ReportRun run = runRepository.findById(runId).orElseThrow();
        run.setStatus(RunStatus.FAILED);
        run.setInDlq(true);
        run.setDlqReason("Exhausted 3 attempts: MinIO 503");
        runRepository.save(run);

        mockMvc.perform(get("/api/dlq")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(runId));

        mockMvc.perform(post("/api/dlq/" + runId + "/replay")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.replayedFromRunId").value(runId))
                .andExpect(jsonPath("$.status").value("QUEUED"));
    }

    @Test
    void validationErrorsReturn400WithFieldErrorsAndNeverStackTraces() throws Exception {
        MvcResult res = mockMvc.perform(post("/api/reports")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Invalid Weekly",
                                  "type": "SALES_BY_REGION",
                                  "cadence": "WEEKLY",
                                  "days": [],
                                  "runTime": "99:99",
                                  "timezone": "Invalid/Zone",
                                  "delivery": "EMAIL",
                                  "recipients": ["bad-email"]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.days").exists())
                .andExpect(jsonPath("$.fieldErrors.runTime").exists())
                .andExpect(jsonPath("$.fieldErrors.timezone").exists())
                .andExpect(jsonPath("$.fieldErrors.recipients").exists())
                .andReturn();

        assertThat(res.getResponse().getContentAsString()).doesNotContain("stackTrace", "at com.growfin");

        // Unknown ID returns 404 JSON
        mockMvc.perform(get("/api/reports/999999")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}
