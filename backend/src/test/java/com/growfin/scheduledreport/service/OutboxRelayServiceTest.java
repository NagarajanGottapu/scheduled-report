package com.growfin.scheduledreport.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.config.RabbitConfig;
import com.growfin.scheduledreport.entity.OutboxEvent;
import com.growfin.scheduledreport.entity.OutboxStatus;
import com.growfin.scheduledreport.messaging.ReportRunMessage;
import com.growfin.scheduledreport.repository.OutboxEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OutboxRelayServiceTest {

    @Mock OutboxEventRepository outboxEventRepository;
    @Mock RabbitTemplate rabbitTemplate;

    private OutboxRelayService relayService;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties(
                new AppProperties.Jwt("secret-key-at-least-32-characters-long", 60),
                new AppProperties.Cors(List.of("*")),
                new AppProperties.Scheduler(true, 10000, 25),
                new AppProperties.Outbox(true, 1000, 50),
                new AppProperties.Runs(3, 1000),
                new AppProperties.Mail("mock", "from@example.com"),
                new AppProperties.Storage("memory", "./tmp", new AppProperties.Storage.Minio("http://x", "a", "b", "c", 5242880)),
                new AppProperties.Seed(false, "", "", "")
        );
        relayService = new OutboxRelayService(outboxEventRepository, rabbitTemplate, new ObjectMapper(), props);
    }

    @Test
    void publishesPendingEventAndMarksPublished() {
        OutboxEvent event = new OutboxEvent();
        event.setId(1L);
        event.setPayload("{\"runId\":42,\"reportId\":7,\"attempt\":0}");
        event.setStatus(OutboxStatus.PENDING);

        when(outboxEventRepository.lockPendingEvents(50)).thenReturn(List.of(event));

        int count = relayService.relayPendingEvents();

        assertThat(count).isEqualTo(1);
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(event.getPublishedAt()).isNotNull();
        verify(rabbitTemplate).convertAndSend(
                RabbitConfig.MAIN_EXCHANGE,
                RabbitConfig.MAIN_ROUTING_KEY,
                new ReportRunMessage(42L, 7L, 0)
        );
    }

    @Test
    void marksFailedAfterMaxAttempts() {
        OutboxEvent event = new OutboxEvent();
        event.setId(2L);
        event.setPayload("{\"runId\":42,\"reportId\":7,\"attempt\":0}");
        event.setStatus(OutboxStatus.PENDING);
        event.setAttempts(9);

        when(outboxEventRepository.lockPendingEvents(50)).thenReturn(List.of(event));
        doThrow(new RuntimeException("Broker down")).when(rabbitTemplate)
                .convertAndSend(anyString(), anyString(), any(Object.class));

        int count = relayService.relayPendingEvents();

        assertThat(count).isZero();
        assertThat(event.getAttempts()).isEqualTo(10);
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(event.getLastError()).contains("Broker down");
    }
}
