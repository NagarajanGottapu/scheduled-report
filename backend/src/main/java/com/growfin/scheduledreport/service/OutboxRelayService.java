package com.growfin.scheduledreport.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.config.RabbitConfig;
import com.growfin.scheduledreport.entity.OutboxEvent;
import com.growfin.scheduledreport.entity.OutboxStatus;
import com.growfin.scheduledreport.messaging.ReportRunMessage;
import com.growfin.scheduledreport.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
@org.springframework.boot.autoconfigure.condition.ConditionalOnExpression("'${app.queue.mode:rabbit}' == 'rabbit' and ${app.outbox.enabled:true}")
public class OutboxRelayService {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayService.class);
    private static final int MAX_OUTBOX_ATTEMPTS = 10;

    private final OutboxEventRepository outboxEventRepository;
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;
    private final AppProperties appProperties;

    public OutboxRelayService(
            OutboxEventRepository outboxEventRepository,
            RabbitTemplate rabbitTemplate,
            ObjectMapper objectMapper,
            AppProperties appProperties
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
        this.appProperties = appProperties;
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:1000}")
    @Transactional
    public void scheduledRelay() {
        relayPendingEvents();
    }

    @Transactional
    public int relayPendingEvents() {
        List<OutboxEvent> events = outboxEventRepository.lockPendingEvents(appProperties.outbox().batchSize());
        int published = 0;

        for (OutboxEvent event : events) {
            try {
                ReportRunMessage message = objectMapper.readValue(event.getPayload(), ReportRunMessage.class);
                rabbitTemplate.convertAndSend(RabbitConfig.MAIN_EXCHANGE, RabbitConfig.MAIN_ROUTING_KEY, message);
                event.setStatus(OutboxStatus.PUBLISHED);
                event.setPublishedAt(Instant.now());
                event.setLastError(null);
                published++;
            } catch (Exception ex) {
                int attempts = event.getAttempts() + 1;
                event.setAttempts(attempts);
                event.setLastError(ex.getMessage());
                if (attempts >= MAX_OUTBOX_ATTEMPTS) {
                    event.setStatus(OutboxStatus.FAILED);
                }
                log.warn("Outbox publish failed for event id={} (attempt {}): {}", event.getId(), attempts, ex.getMessage());
            }
            outboxEventRepository.save(event);
        }

        return published;
    }
}
